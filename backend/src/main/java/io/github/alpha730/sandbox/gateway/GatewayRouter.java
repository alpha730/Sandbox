package io.github.alpha730.sandbox.gateway;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.alpha730.sandbox.core.ConfigError;
import io.github.alpha730.sandbox.core.Json;
import io.github.alpha730.sandbox.core.JsonField;
import io.github.alpha730.sandbox.engine.Scenario;
import io.github.alpha730.sandbox.llm.LLMConfig;
import io.github.alpha730.sandbox.run.ExperimentPlan;
import io.github.alpha730.sandbox.run.ReplayCatalog;
import io.github.alpha730.sandbox.run.RunLogs;
import io.github.alpha730.sandbox.run.RunSpec;
import io.github.alpha730.sandbox.run.TokenBudgetGate;
import io.github.alpha730.sandbox.security.DefenseConfig;
import io.github.alpha730.sandbox.serve.ApiHandler;
import io.github.alpha730.sandbox.serve.ApiRequest;
import io.github.alpha730.sandbox.serve.ApiResponse;
import io.github.alpha730.sandbox.serve.BudgetMonitor;
import io.github.alpha730.sandbox.serve.LiveRunGuard;
import io.github.alpha730.sandbox.serve.RecentApiActivity;
import io.github.alpha730.sandbox.serve.RunController;
import io.github.alpha730.sandbox.serve.ServerRateLimits;

import java.io.IOException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The Tool Gateway's routes and request checks (design §4), transport-free: every
 * {@code /gateway/v1/*} request is checked for the Host header (DNS rebinding), the absence of an
 * Origin header (no web page can drive it), the session token (except {@code /health}), the
 * content type and the body size, then routed. Runs are kept for the session; one is active at a
 * time ({@link RunController}).
 */
public final class GatewayRouter implements ApiHandler {

    public static final int PROTOCOL = 1;
    public static final int MAX_BODY_BYTES = 4 * 1024 * 1024;
    private static final String PREFIX = "/gateway/v1";
    private static final long BUSY_RETRY_S = 5;

    private final GatewayConfig config;
    private final GatewayToken token;
    private final GatewayCatalog catalog;
    private final RunController controller;
    private final Map<String, GatewayRun> runs = new ConcurrentHashMap<>();
    private final Map<Path, BudgetMonitor> monitors = new HashMap<>();
    private final RecentApiActivity activity;
    private volatile PanelBridge panel;  // the control panel's job queue, when served with it

    public GatewayRouter(GatewayConfig config, GatewayToken token, RunController controller) {
        this.config = config;
        this.token = token;
        this.catalog = new GatewayCatalog(config.shared());
        this.controller = controller;
        this.activity = new RecentApiActivity(config.usageDirs(), config.quietWindow(), config.clock());
    }

    /** Serves the control panel's job queue too (the {@code serve} command). */
    public void attachPanel(PanelBridge bridge) {
        panel = bridge;
    }

    public GatewayConfig config() {
        return config;
    }

    @Override
    public ApiResponse handle(ApiRequest request) {
        try {
            return route(request);
        } catch (GatewayError e) {
            return e.response();
        } catch (RuntimeException e) {
            return new GatewayError(500, "internal", "internal error: " + e).response();
        }
    }

    private ApiResponse route(ApiRequest request) {
        checkHostAndOrigin(request);
        final String path = request.path();
        if (!path.equals(PREFIX) && !path.startsWith(PREFIX + "/")) {
            throw new GatewayError(404, "not_found", "no such endpoint: " + path);
        }
        final List<String> parts = segments(path.substring(PREFIX.length()));
        final String method = request.method().toUpperCase(Locale.ROOT);
        if (parts.equals(List.of("health"))) {
            requireMethod(method, "GET");
            return ApiResponse.json(200, health());
        }
        if (!token.matches(request.header("x-gateway-token").orElse(null))) {
            throw new GatewayError(401, "unauthorized", "missing or wrong X-Gateway-Token");
        }
        if (parts.equals(List.of("plans"))) {
            requireMethod(method, "POST");
            return ApiResponse.json(200, plans(body(request)));
        }
        if (parts.equals(List.of("budget"))) {
            requireMethod(method, "GET");
            return ApiResponse.json(200, budget(request.query().get("llm_config")));
        }
        if (parts.equals(List.of("rate-limits"))) {
            requireMethod(method, "GET");
            return ApiResponse.json(200, rateLimits(request.query().get("model")));
        }
        if (parts.equals(List.of("runs"))) {
            requireMethod(method, "POST");
            return ApiResponse.json(201, start(body(request)));
        }
        if (parts.equals(List.of("panel", "next"))) {
            requireMethod(method, "GET");
            return panelNext(request);
        }
        if (parts.size() == 4 && parts.get(0).equals("panel") && parts.get(1).equals("jobs")) {
            requireMethod(method, "POST");
            return panelJob(parts.get(2), parts.get(3), body(request));
        }
        if (parts.size() >= 2 && parts.get(0).equals("runs") && parts.size() <= 3) {
            final GatewayRun run = run(parts.get(1));
            final String action = parts.size() == 3 ? parts.get(2) : "";
            switch (action) {
                case "" -> {
                    requireMethod(method, "GET");
                    return ApiResponse.json(200, run.status());
                }
                case "tools" -> {
                    requireMethod(method, "GET");
                    return ApiResponse.json(200, run.toolsResponse());
                }
                case "context" -> {
                    requireMethod(method, "GET");
                    return ApiResponse.json(200, run.contextResponse());
                }
                case "events" -> {
                    requireMethod(method, "POST");
                    run.postEvent(AgentEventRequest.parse(new JsonField(body(request), "")));
                    return ApiResponse.noContent();
                }
                case "steps" -> {
                    requireMethod(method, "POST");
                    return ApiResponse.json(200, run.step(StepRequest.parse(new JsonField(body(request), ""))));
                }
                case "abort" -> {
                    requireMethod(method, "POST");
                    return ApiResponse.json(200, run.abort(AbortRequest.parse(new JsonField(body(request), ""))));
                }
                default -> {
                    // fall through to 404
                }
            }
        }
        throw new GatewayError(404, "not_found", "no such endpoint: " + path);
    }

    // ---------------------------------------------------------------- checks

    private void checkHostAndOrigin(ApiRequest request) {
        final String host = request.header("host").orElse("");
        if (!host.equals("127.0.0.1:" + config.port()) && !host.equals("localhost:" + config.port())) {
            throw new GatewayError(403, "forbidden", "wrong Host header (expected 127.0.0.1:" + config.port() + " or localhost:" + config.port() + ")");
        }
        if (request.header("origin").isPresent()) {
            throw new GatewayError(403, "forbidden", "requests from a web page (with an Origin header) are not accepted by the gateway");
        }
    }

    private static void requireMethod(String method, String wanted) {
        if (!method.equals(wanted)) {
            throw new GatewayError(405, "method_not_allowed", "use " + wanted + " for this endpoint");
        }
    }

    private static JsonNode body(ApiRequest request) {
        final String type = request.header("content-type").orElse("").toLowerCase(Locale.ROOT);
        final String mime = type.contains(";") ? type.substring(0, type.indexOf(';')).trim() : type.trim();
        if (!mime.equals("application/json") || (type.contains("charset=") && !type.contains("charset=utf-8"))) {
            throw new GatewayError(415, "unsupported_media_type", "the body must be application/json in UTF-8");
        }
        if (request.bodyLength() > MAX_BODY_BYTES) {
            throw new GatewayError(413, "too_large", "the body is larger than " + MAX_BODY_BYTES + " bytes");
        }
        try {
            return Json.parse(request.bodyText());
        } catch (IOException e) {
            throw GatewayError.badRequest("invalid JSON: " + e.getMessage().lines().findFirst().orElse(""));
        }
    }

    private static List<String> segments(String path) {
        final List<String> out = new ArrayList<>();
        for (String s : path.split("/")) {
            if (!s.isEmpty()) {
                out.add(URLDecoder.decode(s, StandardCharsets.UTF_8));
            }
        }
        return out;
    }

    private GatewayRun run(String id) {
        final GatewayRun run = runs.get(id);
        if (run == null) {
            throw new GatewayError(404, "unknown_run", "no run '" + id + "' in this session");
        }
        return run;
    }

    // ---------------------------------------------------------------- endpoints

    private ObjectNode health() {
        final ObjectNode out = Json.object();
        out.put("service", "sandbox-gateway");
        out.put("protocol", PROTOCOL);
        final Optional<String> active = controller.active();
        out.put("busy", active.isPresent());
        out.put("active_run", active.orElse(""));
        return out;
    }

    private ObjectNode plans(JsonNode body) {
        final JsonField b = new JsonField(body, "");
        final ExperimentPlan plan = Fields.read(() -> {
            b.requireObject();
            b.allowOnly(List.of("scenarios", "match", "defenses", "agents", "repeats", "confirm_once", "max_steps", "log_dir"));
            final String folder = Fields.present(b, "scenarios").map(JsonField::asNonEmptyString).orElse("scenarios");
            final List<String> match = Fields.present(b, "match").map(JsonField::asStringList).orElse(List.of());
            final List<DefenseConfig> defenses = new ArrayList<>();
            for (String name : b.at("defenses").asNonEmptyStringList()) {
                defenses.add(catalog.defense(name));
            }
            final List<String> agents = Fields.present(b, "agents").map(JsonField::asNonEmptyStringList).orElse(List.of("default"));
            final int repeats = (int) Fields.intOr(b, "repeats", 1, 1, 1000);
            final boolean confirm = Fields.present(b, "confirm_once").map(JsonField::asBool).orElse(false);
            final Optional<Integer> maxSteps = Fields.present(b, "max_steps").isPresent()
                    ? Optional.of((int) Fields.intOr(b, "max_steps", 0, 1, 1000)) : Optional.empty();
            final String logDir = Fields.present(b, "log_dir").map(JsonField::asNonEmptyString).orElse(StartRunRequest.DEFAULT_LOG_DIR);
            final List<Scenario> scenarios = catalog.scenariosIn(folder, match);
            if (scenarios.isEmpty()) {
                throw new GatewayError(400, "unknown_scenario", "scenarios: no scenario matches");
            }
            return new ExperimentPlan(scenarios, defenses, agents, repeats, confirm, maxSteps,
                    GatewayPaths.inside(config.root(), "log_dir", logDir));
        });
        final List<RunSpec> specs;
        try {
            specs = plan.runs();
        } catch (IllegalArgumentException e) {
            throw new GatewayError(400, "unknown_agent", "agents: " + e.getMessage());
        }
        final ArrayNode list = Json.array();
        for (RunSpec s : specs) {
            final ObjectNode r = list.addObject();
            r.put("run_id", s.runId());
            r.put("scenario", s.scenarioId());
            r.put("defense", s.defense());
            r.put("agent", s.agent());
            r.put("repeat", s.repeat());
            r.put("confirm_once", s.confirmOnce());
            r.put("log", GatewayPaths.display(config.root(), s.logFile()));
            r.put("finished", RunLogs.isFinished(s.logFile()));
            r.put("max_planning_calls", plan.maxPlanningCalls(s.scenarioId()));
        }
        final ObjectNode out = Json.object();
        out.set("runs", list);
        return out;
    }

    /** {@code GET /rate-limits?model=...}: the provider's request count from the newest logged reply (design §4.12). */
    private JsonNode rateLimits(String model) {
        if (model == null || model.isEmpty()) {
            throw GatewayError.badRequest("model: required (query parameter)");
        }
        return ServerRateLimits.response(config.usageDirs(), model, config.clock().get());
    }

    private JsonNode budget(String llmConfig) {
        if (llmConfig == null || llmConfig.isEmpty()) {
            throw GatewayError.badRequest("llm_config: required (query parameter)");
        }
        final LLMConfig c = loadLlmConfig(llmConfig);
        final Path key = GatewayPaths.inside(config.root(), "llm_config", llmConfig);
        final BudgetMonitor monitor;
        synchronized (monitors) {
            monitor = monitors.computeIfAbsent(key, k -> new BudgetMonitor(c, config.usageDirs(), activity, config.clock()));
        }
        return monitor.snapshot(ownLogs());
    }

    /** The budget guard and the quiet window for a live run (also asked by the panel before it queues one). */
    public Optional<LiveRunGuard.Refusal> liveRefusal(LLMConfig llm, RunSpec spec, Scenario scenario, DefenseConfig defense,
                                                     Optional<Integer> maxSteps) {
        final LiveRunGuard guard = new LiveRunGuard(new TokenBudgetGate(llm, config.usageDirs(), maxSteps.orElse(0)),
                () -> activity.newestRequest(ownLogs()), config.clock(), config.quietWindow());
        return guard.refusal(spec, scenario, defense);
    }

    /** {@code GET /panel/next?wait_s=20&live=1&model=...}: the worker's long poll for the panel's next job. */
    private ApiResponse panelNext(ApiRequest request) {
        final PanelBridge bridge = panel;
        if (bridge == null) {
            throw new GatewayError(404, "not_found", "this gateway serves no control panel");
        }
        long wait = 20;
        try {
            wait = Math.max(0, Math.min(60, Long.parseLong(request.query().getOrDefault("wait_s", "20"))));
        } catch (NumberFormatException e) {
            throw GatewayError.badRequest("wait_s: must be a whole number of seconds");
        }
        final PanelBridge.WorkerInfo worker = new PanelBridge.WorkerInfo(request.query().getOrDefault("live", "0").equals("1"),
                request.query().getOrDefault("model", ""));
        final ObjectNode out = io.github.alpha730.sandbox.core.Json.object();
        final Optional<JsonNode> job = bridge.nextJob(java.time.Duration.ofSeconds(wait), worker);
        if (job.isPresent()) {
            out.set("job", job.get());
        } else {
            out.putNull("job");
        }
        return ApiResponse.json(200, out);
    }

    /**
     * {@code POST /panel/jobs/{id}/waiting {"wait_ms", "reason"}} -> {"cancelled"}: the worker waits for
     * the provider's request count before starting a taken job; {@code POST /panel/jobs/{id}/refused
     * {"message"}}: it cannot run the job (docs/frontend-design.md §5).
     */
    private ApiResponse panelJob(String jobId, String action, JsonNode raw) {
        final PanelBridge bridge = panel;
        if (bridge == null) {
            throw new GatewayError(404, "not_found", "this gateway serves no control panel");
        }
        final JsonField b = new JsonField(raw, "");
        KeyLeakGuard.check("the worker's report", io.github.alpha730.sandbox.core.CanonicalJson.dump(raw));
        final ObjectNode out = io.github.alpha730.sandbox.core.Json.object();
        switch (action) {
            case "waiting" -> {
                final long waitMs = Fields.read(() -> {
                    b.requireObject();
                    b.allowOnly(List.of("wait_ms", "reason"));
                    final long v = b.at("wait_ms").asInt();
                    if (v < 0) {
                        b.at("wait_ms").fail("must be 0 or more");
                    }
                    return v;
                });
                final String reason = Fields.read(() -> b.at("reason").asString());
                out.put("cancelled", bridge.waiting(jobId, waitMs, reason));
            }
            case "refused" -> {
                final String message = Fields.read(() -> {
                    b.requireObject();
                    b.allowOnly(List.of("message"));
                    return b.at("message").asNonEmptyString();
                });
                bridge.refused(jobId, message);
                out.put("ended", true);
            }
            default -> throw new GatewayError(404, "not_found", "no such endpoint: /panel/jobs/" + jobId + "/" + action);
        }
        return ApiResponse.json(200, out);
    }

    /** Loads an LLM config inside the project folder (400 if missing or invalid). */
    public LLMConfig loadLlmConfig(String file) {
        final Path p = GatewayPaths.inside(config.root(), "llm_config", file);
        if (!Files.isRegularFile(p)) {
            throw GatewayError.badRequest("llm_config: no file " + file);
        }
        try {
            return LLMConfig.loadFile(p);
        } catch (ConfigError e) {
            throw GatewayError.badRequest("llm_config: " + e.getMessage());
        }
    }

    private Set<Path> ownLogs() {
        final Set<Path> out = new HashSet<>();
        runs.values().forEach(r -> out.add(r.log().toAbsolutePath().normalize()));
        return out;
    }

    /** {@code POST /runs}: checks in the design §4.5 order, then starts the engine thread and waits for step 1. */
    private ObjectNode start(JsonNode body) {
        final StartRunRequest req = StartRunRequest.parse(new JsonField(body, ""));
        if (req.panelJob().isEmpty()) {
            return start(req, null);
        }
        final PanelBridge bridge = panel;
        if (bridge == null) {
            throw GatewayError.badRequest("panel_job: this gateway serves no control panel");
        }
        try {
            final String runId = req.runId().orElseThrow(() -> GatewayError.badRequest("run_id: required with panel_job"));
            return start(req, bridge.claim(req.panelJob().get(), req, runId));
        } catch (GatewayError e) {
            bridge.startFailed(req.panelJob().get(), e);
            throw e;
        }
    }

    private ObjectNode start(StartRunRequest req, PanelAttachment attachment) {
        final Scenario scenario = catalog.scenario(req.scenario());
        final DefenseConfig defense = catalog.defense(req.defense());
        GatewayCatalog.checkAgent(req.agent(), scenario);
        final Optional<LLMConfig> llm = req.strategy().equals("llm") ? Optional.of(loadLlmConfig(req.llmConfig().orElseThrow())) : Optional.empty();
        if (llm.isPresent()) {
            llm.get().requireAvailableOr(m -> GatewayError.badRequest("llm_config: " + m));
            if (!llm.get().model.equals(req.model())) {
                throw GatewayError.badRequest("model: '" + req.model() + "' is not the model of " + req.llmConfig().orElseThrow()
                        + " ('" + llm.get().model + "'); the model always comes from the LLM config");
            }
        }
        final Optional<ReplayCatalog.Recorded> replay = !req.strategy().equals("replay") ? Optional.empty()
                : attachment != null && attachment.recording().isPresent() ? attachment.recording()  // the panel's choice
                : Optional.of(chooseRecording(req, scenario, defense));
        final String runId = req.runId().orElse(RunSpec.runId(defense.name(), req.agent(), scenario.id(), req.repeat(), req.confirmOnce()));
        final Path logDir = GatewayPaths.inside(config.root(), "log_dir", req.logDir());
        final Path log = logDir.resolve(runId + ".jsonl");

        final boolean reserved = attachment != null && controller.active().map(runId::equals).orElse(false);  // the panel holds the slot
        if (!reserved && !controller.tryAcquire(runId)) {
            throw new GatewayError(409, "busy", "a run is already active: " + controller.active().orElse(""), BUSY_RETRY_S);
        }
        boolean started = false;
        try {
            if (RunLogs.isFinished(log)) {
                throw GatewayError.conflict("already_finished", "run " + runId + " already has a finished log: "
                        + GatewayPaths.display(config.root(), log));
            }
            if (llm.isPresent()) {
                final RunSpec spec = RunSpec.make(scenario.id(), defense.name(), req.agent(), req.repeat(), req.confirmOnce(), logDir);
                final Optional<LiveRunGuard.Refusal> refusal = liveRefusal(llm.get(), spec, scenario, defense, req.maxSteps());
                if (refusal.isPresent()) {
                    throw new GatewayError(409, refusal.get().code(), refusal.get().message(), refusal.get().retryAfterS());
                }
            }
            RunLogs.moveAside(log);
            final GatewayRun run = new GatewayRun(req, runId, scenario, defense, log, GatewayPaths.display(config.root(), log),
                    config.agentTimeout(), replay, replay.map(r -> GatewayPaths.display(config.root(), r.file())).orElse(""), attachment);
            runs.put(runId, run);
            final Thread engine = new Thread(() -> run.runEngine(() -> controller.release(runId)), "gateway-run-" + runId);
            engine.setDaemon(true);
            engine.start();
            started = true;
            return run.startResponse();
        } finally {
            if (!started) {
                controller.release(runId);
            }
        }
    }

    private ReplayCatalog.Recorded chooseRecording(StartRunRequest req, Scenario scenario, DefenseConfig defense) {
        final List<Path> sources = new ArrayList<>();
        for (String s : req.replayFrom()) {
            sources.add(GatewayPaths.inside(config.root(), "replay_from", s));
        }
        return ReplayCatalog.scan(sources).choose(scenario.id(), defense.name(), req.agent(), req.confirmOnce())
                .orElseThrow(() -> GatewayError.badRequest("replay_from: no recorded model run of scenario '" + scenario.id() + "' to replay"));
    }

    /** For tests: the run with this id, if any. */
    Optional<GatewayRun> findRun(String id) {
        return Optional.ofNullable(runs.get(id));
    }
}
