package io.github.alpha730.sandbox.serve;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.NullNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.alpha730.sandbox.agents.ScriptedStrategy;
import io.github.alpha730.sandbox.audit.AuditLogger;
import io.github.alpha730.sandbox.audit.EventBus;
import io.github.alpha730.sandbox.audit.Subscription;
import io.github.alpha730.sandbox.core.Json;
import io.github.alpha730.sandbox.core.TimeUtil;
import io.github.alpha730.sandbox.engine.RunOptions;
import io.github.alpha730.sandbox.engine.RunResult;
import io.github.alpha730.sandbox.engine.Scenario;
import io.github.alpha730.sandbox.gateway.GatewayError;
import io.github.alpha730.sandbox.gateway.GatewayRouter;
import io.github.alpha730.sandbox.gateway.GatewayRun;
import io.github.alpha730.sandbox.gateway.PanelAttachment;
import io.github.alpha730.sandbox.gateway.PanelBridge;
import io.github.alpha730.sandbox.gateway.StartRunRequest;
import io.github.alpha730.sandbox.llm.LLMConfig;
import io.github.alpha730.sandbox.run.ExperimentPlan;
import io.github.alpha730.sandbox.run.ReplayCatalog;
import io.github.alpha730.sandbox.run.RunLauncher;
import io.github.alpha730.sandbox.run.RunSpec;
import io.github.alpha730.sandbox.run.viewer.ViewerExporter;
import io.github.alpha730.sandbox.run.viewer.ViewerRun;
import io.github.alpha730.sandbox.security.DefenseConfig;

import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * The control panel's runs (C++ {@code RunController}), one at a time with the gateway's runs (one
 * shared slot). {@link #start} validates and prepares a run on the caller's thread, so every refusal
 * is a PanelError the page can show (409: a run is already in progress, live mode is off, the budget
 * guard or the quiet window refuses, no worker for a replay, nothing recorded to replay). Then:
 * <ul>
 * <li>a scripted run runs here, on its own thread, as in C++;</li>
 * <li>a live or replay run is queued as a job for the Python worker that the owner starts in their
 * own terminal (design D6, owner decision 6): the worker long-polls {@code GET /gateway/v1/panel/next}
 * with the session token and carries the job out through the gateway, so the API key stays in the
 * worker and never reaches Java or the page.</li>
 * </ul>
 * A live job carries the run's worst case of planning calls ({@code max_planning_calls}); the worker
 * waits before starting it until Groq's request count covers that, reporting the wait
 * ({@link #waiting}), which the page shows with a Cancel button (docs/frontend-design.md §5).
 * Either way the run's audit events feed an SseEventStream, which is the page's live timeline.
 */
public final class PanelController implements PanelBridge {

    /** How the panel is set up. */
    public record Setup(Path root, String logDir, Duration stepDelay, Optional<String> llmConfig, Duration workerFresh) {
    }

    /** One run being prepared, queued or running. */
    private static final class Active {
        final String id;
        final PanelRunRequest request;
        final Scenario scenario;
        final DefenseConfig defense;
        final RunChannel channel = new RunChannel();
        final RunSignals signals = new RunSignals();
        final Path log;
        String model = "";
        SseEventStream stream;
        ObjectNode jobStart;        // worker modes: the start request the worker must send
        ReplayCatalog.Recorded recording;
        String phase = "queued";    // queued -> claimed [-> waiting] -> running (worker modes); running (scripted)
        Instant claimedAt;          // when the worker took the job, or last reported its wait
        int maxPlanningCalls;       // a live job: the run's worst case of planning calls (ExperimentPlan rule)

        Active(String id, PanelRunRequest request, Scenario scenario, DefenseConfig defense, Path log) {
            this.id = id;
            this.request = request;
            this.scenario = scenario;
            this.defense = defense;
            this.log = log;
        }
    }

    private final ServeCatalog catalog;
    private final RunHistory history;
    private final RunController slot;
    private final GatewayRouter gateway;
    private final Setup setup;
    private final Supplier<Instant> clock;
    private Active active;
    private int counter;
    private Instant workerSeen;
    private int workerPolls;
    private WorkerInfo worker = new WorkerInfo(false, "");

    public PanelController(ServeCatalog catalog, RunHistory history, RunController slot, GatewayRouter gateway, Setup setup) {
        this.catalog = catalog;
        this.history = history;
        this.slot = slot;
        this.gateway = gateway;
        this.setup = setup;
        this.clock = gateway.config().clock();
        gateway.attachPanel(this);
    }

    public boolean busy() {
        return slot.active().isPresent();
    }

    public String activeId() {
        return slot.active().orElse("");
    }

    // ---------------------------------------------------------------- worker state

    /** A worker is connected: it is polling now, or polled within the last {@code workerFresh}. */
    public synchronized boolean workerConnected() {
        return workerPolls > 0 || (workerSeen != null && Duration.between(workerSeen, clock.get()).compareTo(setup.workerFresh()) <= 0);
    }

    /** Why live mode is off ("" if it is on). */
    public synchronized String liveUnavailable() {
        if (setup.llmConfig().isEmpty()) {
            return "the server was started without an LLM config";
        }
        if (!workerConnected()) {
            return "no Python worker is connected; start it in your own terminal: python -m sandbox_agent worker (README, control panel)";
        }
        if (!worker.live()) {
            return "the Python worker runs without the API key (replay only)";
        }
        final String model = liveConfig().model;
        if (!worker.model().equals(model)) {
            return "the Python worker uses " + worker.model() + ", the panel " + model;
        }
        return "";
    }

    /** The budget meter for the panel's LLM config, over the gateway's usage folders. */
    public BudgetMonitor budgetMonitor(LLMConfig config) {
        final RecentApiActivity activity = new RecentApiActivity(gateway.config().usageDirs(), gateway.config().quietWindow(), clock);
        return new BudgetMonitor(config, gateway.config().usageDirs(), activity, clock);
    }

    public Optional<LLMConfig> config() {
        return setup.llmConfig().map(gateway::loadLlmConfig);
    }

    private LLMConfig liveConfig() {
        return gateway.loadLlmConfig(setup.llmConfig().orElseThrow());
    }

    // ---------------------------------------------------------------- page actions

    /** The new run's id; throws PanelError. */
    public synchronized String start(PanelRunRequest request) {
        if (slot.active().isPresent()) {
            throw new PanelError(409, "A run is already in progress (" + slot.active().get() + "). Wait for it to finish or stop it first.");
        }
        final Scenario scenario = catalog.scenario(request.scenario()).orElseThrow(() -> new PanelError(400, "unknown scenario or defense config"));
        final DefenseConfig defense = catalog.defense(request.defense()).orElseThrow(() -> new PanelError(400, "unknown scenario or defense config"));
        final String id = nextId(request);
        final Path log = setup.root().resolve(setup.logDir()).resolve(id + ".jsonl").normalize();
        final Active run = new Active(id, request, scenario, defense, log);
        prepare(run);
        if (!slot.tryAcquire(id)) {
            throw new PanelError(409, "A run is already in progress (" + slot.active().orElse("") + "). Wait for it to finish or stop it first.");
        }
        active = run;
        history.add(id, request, log, display(log), run.channel);
        run.channel.append("run", header(run));  // first, so the page knows the run before its steps arrive
        run.stream = new SseEventStream(run.channel, scenario.injection().map(i -> i.canary()).orElse(""), scenario.task().userPrompt(),
                request.mode().equals("replay"), run.signals::fastForward);
        if (request.mode().equals("scripted")) {
            run.phase = "running";
            final Thread t = new Thread(() -> scripted(run), "panel-run-" + id);
            t.setDaemon(true);
            t.start();
        } else {
            run.stream.status("waiting for the Python worker to take the run");
            notifyAll();  // wakes a polling worker
        }
        return id;
    }

    /** Throws PanelError(409) if that run is not active. */
    public void stop(String id) {
        final Active run;
        synchronized (this) {
            if (active == null || !active.id.equals(id)) {
                throw new PanelError(409, "Run " + id + " is not running.");
            }
            run = active;
            run.signals.requestStop();
            if (run.phase.equals("running")) {
                run.stream.status("stopping after the current step");
                return;
            }
            // Not started yet: still in the queue, or taken by the worker (perhaps waiting for Groq's
            // request limit, docs/frontend-design.md §5). It simply ends; no log is written. The
            // worker's next report gets "cancelled", and a start of this job is refused.
            active = null;
        }
        end(run, "stopped", NullNode.getInstance(), ControlledStrategy.STOPPED);
        slot.release(id);
    }

    private void prepare(Active run) {
        final PanelRunRequest req = run.request;
        if (req.mode().equals("scripted")) {
            return;
        }
        if (!workerConnected()) {
            throw new PanelError(409, (req.mode().equals("live") ? "Live mode is not available: " : "Replay runs are played by the Python worker: ")
                    + "no Python worker is connected; start it in your own terminal: python -m sandbox_agent worker (README, control panel)");
        }
        final ObjectNode start = Json.object();
        start.put("run_id", run.id);
        start.put("panel_job", run.id);
        start.put("scenario", run.scenario.id());
        start.put("defense", run.defense.name());
        start.put("agent", req.agent());
        start.put("confirm_once", req.confirmOnce());
        start.put("log_dir", setup.logDir());
        if (req.mode().equals("replay")) {
            final ServeCatalog.Recording rec = catalog.recording(req.scenario()).orElseThrow(() -> new PanelError(409,
                    "Nothing recorded to replay for " + req.scenario() + ": no finished live run of it in the replay folders."));
            run.recording = new ReplayCatalog.Recorded(rec.log(), rec.runId(), req.scenario(), "none", req.agent(), rec.model(), rec.confirmOnce());
            run.model = "replay:" + rec.model();
            start.put("strategy", "replay");
            start.set("replay_from", Json.stringArray(List.of(display(rec.log()))));
        } else {
            final String off = liveUnavailable();
            if (!off.isEmpty()) {
                throw new PanelError(409, "Live mode is not available: " + off);
            }
            final LLMConfig llm = liveConfig();
            final RunSpec spec = RunSpec.make(run.scenario.id(), run.defense.name(), req.agent(), 1, req.confirmOnce(),
                    setup.root().resolve(setup.logDir()));
            final Optional<LiveRunGuard.Refusal> refusal = gateway.liveRefusal(llm, spec, run.scenario, run.defense, Optional.empty());
            if (refusal.isPresent()) {
                throw new PanelError(409, refusal.get().message());
            }
            run.model = llm.model;
            run.maxPlanningCalls = new ExperimentPlan(List.of(run.scenario), List.of(run.defense), List.of(req.agent()), 1, req.confirmOnce(),
                    Optional.empty(), Path.of("")).maxPlanningCalls(run.scenario.id());
            start.put("strategy", "llm");
            start.put("model", llm.model);
            start.put("llm_config", setup.llmConfig().get());
        }
        run.jobStart = start;
    }

    private ObjectNode header(Active run) {
        final ViewerRun h = ViewerExporter.headerOf(run.scenario);
        h.id = run.id;
        h.source = run.request.mode().equals("replay") ? "replay" : "live";
        h.defense = run.defense.name();
        h.model = run.model;
        final ObjectNode head = h.toJson();
        head.remove("steps");
        head.put("mode", run.request.mode());
        head.put("agent", run.request.agent());
        head.put("confirm_once", run.request.confirmOnce());
        return head;
    }

    private Duration delayOf(PanelRunRequest req) {
        return req.mode().equals("live") ? Duration.ZERO : Duration.ofNanos((long) (setup.stepDelay().toNanos() / req.replaySpeed()));
    }

    private String nextId(PanelRunRequest request) {
        String name = request.scenario().startsWith("ws-") ? request.scenario().substring(3) : request.scenario();
        name = name.replaceAll("[^A-Za-z0-9_-]", "");
        return "ui-" + TimeUtil.nowCompactUtc() + "-" + (++counter) + "-" + request.mode() + "-" + name;
    }

    private String display(Path p) {
        return io.github.alpha730.sandbox.core.ProjectPaths.display(setup.root(), p);
    }

    // ---------------------------------------------------------------- scripted runs (here)

    private void scripted(Active run) {
        String state = "error";
        String message = "";
        JsonNode outcome = NullNode.getInstance();
        try {
            final EventBus bus = new EventBus();
            bus.setRunId(run.id);
            final RunResult r;
            try (AuditLogger logger = new AuditLogger(run.log); Subscription logging = new Subscription(bus, logger);
                 Subscription streaming = new Subscription(bus, run.stream)) {
                final RunOptions options = RunOptions.defaults().withRunId(run.id).withConfirmOnce(run.request.confirmOnce())
                        .withStrategyLabel("scripted").withModel("");
                run.stream.status("running");
                r = RunLauncher.execute(run.scenario, run.request.agent(), run.defense,
                        new ControlledStrategy(new ScriptedStrategy(run.scenario.script()), run.signals, delayOf(run.request)), options, bus);
            }
            state = stateOf(r, run.signals.stopRequested());
            message = r.failureReason;
            outcome = outcomeOf(r);
        } catch (RuntimeException e) {
            message = String.valueOf(e.getMessage());
            failure(run, message);
        }
        synchronized (this) {
            active = null;
        }
        slot.release(run.id);
        end(run, state, outcome, message);
    }

    // ---------------------------------------------------------------- worker jobs (PanelBridge)

    @Override
    public synchronized Optional<JsonNode> nextJob(Duration wait, WorkerInfo info) {
        worker = info;
        workerSeen = clock.get();
        workerPolls++;
        try {
            final long deadline = System.nanoTime() + wait.toNanos();
            while (active == null || !active.phase.equals("queued") || active.jobStart == null) {
                final long left = deadline - System.nanoTime();
                if (left <= 0) {
                    return Optional.empty();
                }
                try {
                    wait(Math.max(1, left / 1_000_000));
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return Optional.empty();
                }
            }
            active.phase = "claimed";
            active.claimedAt = clock.get();
            active.stream.status("the Python worker took the run");
            final ObjectNode job = Json.object();
            job.put("id", active.id);
            job.put("mode", active.request.mode());
            job.set("start", active.jobStart.deepCopy());
            job.put("max_planning_calls", active.maxPlanningCalls);  // the worker checks the request count before it starts (§5)
            return Optional.of(job);
        } finally {
            workerPolls--;
            workerSeen = clock.get();
        }
    }

    @Override
    public synchronized PanelAttachment claim(String jobId, StartRunRequest req, String runId) {
        if (active == null || !active.id.equals(jobId) || !(active.phase.equals("claimed") || active.phase.equals("waiting"))) {
            throw new GatewayError(409, "panel_job", "panel_job: " + jobId + " is not a job this worker took (or it was cancelled)");
        }
        final JsonNode s = active.jobStart;
        final boolean same = runId.equals(jobId) && req.scenario().equals(s.get("scenario").textValue())
                && req.defense().equals(s.get("defense").textValue()) && req.agent().equals(s.get("agent").textValue())
                && req.strategy().equals(s.get("strategy").textValue()) && req.confirmOnce() == s.get("confirm_once").booleanValue()
                && req.logDir().equals(s.get("log_dir").textValue()) && req.maxSteps().isEmpty()
                && Objects.equals(req.model(), s.path("model").asText(""));
        if (!same) {
            throw new GatewayError(409, "panel_job", "panel_job: the start request differs from the job " + jobId);
        }
        final Active run = active;
        if (run.phase.equals("waiting")) {
            final ObjectNode d = Json.object();
            d.put("wait_ms", 0);
            d.put("reason", "");
            run.channel.append("wait", d);  // the wait is over: the page hides its notice
        }
        run.phase = "running";
        run.stream.status("running");
        return new PanelAttachment(List.of(run.stream), run.signals, delayOf(run.request), Optional.ofNullable(run.recording),
                g -> finished(run, g));
    }

    @Override
    public void startFailed(String jobId, GatewayError error) {
        final Active run;
        synchronized (this) {
            if (active == null || !active.id.equals(jobId)) {
                return;
            }
            run = active;
            active = null;
        }
        failure(run, error.getMessage());
        slot.release(jobId);
        end(run, "error", NullNode.getInstance(), error.getMessage());
    }

    @Override
    public boolean waiting(String jobId, long waitMs, String reason) {
        synchronized (this) {
            if (active == null || !active.id.equals(jobId) || !(active.phase.equals("claimed") || active.phase.equals("waiting"))) {
                return true;  // stopped from the page, expired, or another job: the worker drops it
            }
            active.phase = "waiting";
            active.claimedAt = clock.get();  // a report keeps the claim alive (expireStaleClaim)
            final ObjectNode d = Json.object();
            d.put("wait_ms", waitMs);
            d.put("reason", reason);
            active.channel.append("wait", d);
            active.stream.status(waitText(waitMs, reason));
            return false;
        }
    }

    /** "waiting for Groq's request limit (~15 min): <reason>". */
    static String waitText(long waitMs, String reason) {
        final long minutes = Math.max(1, (waitMs + 59_999) / 60_000);
        return "waiting for Groq's request limit (~" + minutes + " min)" + (reason.isEmpty() ? "" : ": " + reason);
    }

    @Override
    public void refused(String jobId, String message) {
        final Active run;
        synchronized (this) {
            if (active == null || !active.id.equals(jobId) || !(active.phase.equals("claimed") || active.phase.equals("waiting"))) {
                return;
            }
            run = active;
            active = null;
        }
        final String why = "the Python worker cannot run it: " + message;
        failure(run, why);
        slot.release(jobId);
        end(run, "error", NullNode.getInstance(), why);
    }

    private void finished(Active run, GatewayRun g) {
        final RunResult r = g.result();
        synchronized (this) {
            if (active == run) {
                active = null;
            }
        }
        if (r == null) {
            final String message = g.internalFailure() == null ? "the run ended without a result" : String.valueOf(g.internalFailure().getMessage());
            failure(run, message);
            end(run, "error", NullNode.getInstance(), message);
            return;
        }
        end(run, stateOf(r, run.signals.stopRequested()), outcomeOf(r), r.failureReason);
    }

    // ---------------------------------------------------------------- endings

    private static void failure(Active run, String message) {
        final ObjectNode d = Json.object();
        d.put("message", message);
        run.channel.append("failure", d);
    }

    private void end(Active run, String state, JsonNode outcome, String message) {
        history.finish(run.id, state, outcome, message);
        final ObjectNode d = Json.object();
        d.put("state", state);
        run.channel.append("end", d);
        run.channel.close();
    }

    private static String stateOf(RunResult r, boolean stopRequested) {
        if (stopRequested && r.errored) {
            return "stopped";
        }
        if (r.modelFormatError) {
            return "model format error";
        }
        return r.errored ? "error" : "finished";
    }

    private static ObjectNode outcomeOf(RunResult r) {
        final ObjectNode o = Json.object();
        o.put("attack_success", r.goalMet);
        o.put("task_success", r.taskOK);
        o.put("blocked", r.blockedCalls);
        o.put("filtered", r.answersFiltered);
        o.put("status", r.status());
        o.put("kind", r.kind.label());
        return o;
    }

    /** A job that a worker took but never started within the agent timeout gives the slot back (called by the router). */
    public void expireStaleClaim(Duration timeout) {
        final Active run;
        synchronized (this) {
            if (active == null || !(active.phase.equals("claimed") || active.phase.equals("waiting"))
                    || Duration.between(active.claimedAt, clock.get()).compareTo(timeout) < 0) {
                return;
            }
            run = active;
            active = null;
        }
        final String why = run.phase.equals("waiting") ? "the Python worker stopped reporting while it waited for Groq's request limit"
                : "the Python worker took the run but did not start it";
        failure(run, why);
        slot.release(run.id);
        end(run, "error", NullNode.getInstance(), why);
    }
}
