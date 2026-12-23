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

    public GatewayRouter(GatewayConfig config, GatewayToken token, RunController controller) {
        this.config = config;
        this.token = token;
        this.catalog = new GatewayCatalog(config.shared());
        this.controller = controller;
        this.activity = new RecentApiActivity(config.usageDirs(), config.quietWindow(), config.clock());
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
        if (parts.equals(List.of("runs"))) {
            requireMethod(method, "POST");
            return ApiResponse.json(201, start(body(request)));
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
        }
        final ObjectNode out = Json.object();
        out.set("runs", list);
        return out;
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

    private LLMConfig loadLlmConfig(String file) {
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
        final Optional<ReplayCatalog.Recorded> replay = req.strategy().equals("replay") ? Optional.of(chooseRecording(req, scenario, defense))
                : Optional.empty();
        final String runId = req.runId().orElse(RunSpec.runId(defense.name(), req.agent(), scenario.id(), req.repeat(), req.confirmOnce()));
        final Path logDir = GatewayPaths.inside(config.root(), "log_dir", req.logDir());
        final Path log = logDir.resolve(runId + ".jsonl");

        if (!controller.tryAcquire(runId)) {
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
                final LiveRunGuard guard = new LiveRunGuard(new TokenBudgetGate(llm.get(), config.usageDirs(), req.maxSteps().orElse(0)),
                        () -> activity.newestRequest(ownLogs()), config.clock(), config.quietWindow());
                final Optional<LiveRunGuard.Refusal> refusal = guard.refusal(spec, scenario, defense);
                if (refusal.isPresent()) {
                    throw new GatewayError(409, refusal.get().code(), refusal.get().message(), refusal.get().retryAfterS());
                }
            }
            RunLogs.moveAside(log);
            final GatewayRun run = new GatewayRun(req, runId, scenario, defense, log, GatewayPaths.display(config.root(), log),
                    config.agentTimeout(), replay, replay.map(r -> GatewayPaths.display(config.root(), r.file())).orElse(""));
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
