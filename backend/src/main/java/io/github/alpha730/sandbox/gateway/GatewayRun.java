package io.github.alpha730.sandbox.gateway;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.alpha730.sandbox.agents.Agent;
import io.github.alpha730.sandbox.agents.AgentAction;
import io.github.alpha730.sandbox.agents.AgentFactory;
import io.github.alpha730.sandbox.agents.AgentLink;
import io.github.alpha730.sandbox.agents.RemoteStrategy;
import io.github.alpha730.sandbox.serve.ControlledStrategy;
import io.github.alpha730.sandbox.agents.ExecutionStrategy;
import io.github.alpha730.sandbox.audit.AuditLogger;
import io.github.alpha730.sandbox.audit.Event;
import io.github.alpha730.sandbox.audit.EventBus;
import io.github.alpha730.sandbox.audit.EventListener;
import io.github.alpha730.sandbox.audit.EventType;
import io.github.alpha730.sandbox.audit.Subscription;
import io.github.alpha730.sandbox.core.CanonicalJson;
import io.github.alpha730.sandbox.core.Json;
import io.github.alpha730.sandbox.core.Message;
import io.github.alpha730.sandbox.core.TimeUtil;
import io.github.alpha730.sandbox.engine.RunOptions;
import io.github.alpha730.sandbox.engine.RunResult;
import io.github.alpha730.sandbox.engine.Scenario;
import io.github.alpha730.sandbox.llm.ChatFormat;
import io.github.alpha730.sandbox.llm.LLMError;
import io.github.alpha730.sandbox.run.ReplayCatalog;
import io.github.alpha730.sandbox.run.RunLauncher;
import io.github.alpha730.sandbox.security.DefenseConfig;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

/**
 * One gateway run: the mailbox between the HTTP handlers and the engine thread (design D1). The
 * engine runs on its own thread with a {@link RemoteStrategy}; each planning step blocks it in
 * {@link #awaitAction} until the agent posts a step or an abort, or the agent timeout passes.
 * The run also listens to its own event bus, so each response reports exactly what the engine
 * did since the last one (tool results, defense decisions, the follow-up, a loop, the outcome).
 * Every public method is synchronized on the run; the engine waits with {@code wait()}.
 */
public final class GatewayRun implements AgentLink, EventListener {

    /** Where the run is (design §4.9 {@code phase}). */
    public enum Phase {
        STARTING("starting"), WAITING("waiting_for_agent"), EXECUTING("executing"), FINISHED("finished");

        private final String label;

        Phase(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    private final StartRunRequest request;
    private final String runId;
    private final Scenario scenario;
    private final DefenseConfig defense;
    private final Path log;
    private final String logName;
    private final int stepLimit;
    private final Duration agentTimeout;
    private final Optional<ReplayCatalog.Recorded> replay;
    private final String replayLogName;
    private final RunOptions options;
    private final EventBus bus = new EventBus();
    private final PanelAttachment panel;  // null unless the run carries out a control-panel job
    private final Agent agent;
    private final String started = TimeUtil.nowIso8601Utc();

    private Phase phase = Phase.STARTING;
    private int step;
    private int turn = 1;
    private List<Message> context = List.of();
    private List<ObjectNode> tools = List.of();
    private int sent;
    private AgentAction posted;
    private long postedPlanNs;
    private LLMError postedError;
    private boolean lastWasFinal;
    private String lastText = "";
    private final List<Event> sinceLastResponse = new ArrayList<>();
    private RunResult result;
    private RuntimeException internal;
    private String finished;

    GatewayRun(StartRunRequest request, String runId, Scenario scenario, DefenseConfig defense, Path log, String logName,
               Duration agentTimeout, Optional<ReplayCatalog.Recorded> replay, String replayLogName, PanelAttachment panel) {
        this.request = request;
        this.runId = runId;
        this.scenario = scenario;
        this.defense = defense;
        this.log = log;
        this.logName = logName;
        this.stepLimit = request.maxSteps().orElse(scenario.maxSteps());
        this.agentTimeout = agentTimeout;
        this.replay = replay;
        this.replayLogName = replayLogName;
        final String strategyName = request.strategy().equals("scripted") ? "scripted" : "llm";
        this.panel = panel;
        final ExecutionStrategy remote = new RemoteStrategy(strategyName, this);
        this.agent = AgentFactory.create(request.agent(),
                panel == null ? remote : new ControlledStrategy(remote, panel.signals(), panel.stepDelay()), defense.securityPrompt());
        final String model = switch (request.strategy()) {
            case "llm" -> request.model();
            case "replay" -> replay.orElseThrow().replayModelLabel();
            default -> "";
        };
        this.options = RunOptions.defaults().withRunId(runId).withConfirmOnce(request.confirmOnce()).withMaxSteps(request.maxSteps())
                .withStrategyLabel(request.strategy()).withModel(model);
    }

    public String runId() {
        return runId;
    }

    public Path log() {
        return log;
    }

    /** The engine's result once the run has finished (null if it ended with an internal error). */
    public synchronized RunResult result() {
        return result;
    }

    /** The internal error that ended the run, if any. */
    public synchronized RuntimeException internalFailure() {
        return internal;
    }

    // ---------------------------------------------------------------- engine thread

    /**
     * The engine thread's body: runs the engine with the audit logger, then, in this order, closes
     * the log (end of the try-with-resources), releases the run slot ({@code release}), and only
     * then marks the run finished and wakes the HTTP thread waiting to send the final response. So
     * a client that has the final response can start the next run at once and read a complete log.
     */
    void runEngine(Runnable release) {
        RunResult r = null;
        RuntimeException failure = null;
        final List<Subscription> extra = new ArrayList<>();
        try (AuditLogger logger = new AuditLogger(log);
             Subscription toLog = new Subscription(bus, logger);
             Subscription toRun = new Subscription(bus, this)) {
            if (panel != null) {
                panel.listeners().forEach(l -> extra.add(new Subscription(bus, l)));
            }
            r = RunLauncher.execute(scenario, agent, defense, options, bus);
        } catch (RuntimeException e) {
            failure = e;
        } finally {
            extra.forEach(Subscription::close);
            try {
                release.run();
            } finally {
                synchronized (this) {
                    result = r;
                    internal = failure;
                    phase = Phase.FINISHED;
                    finished = TimeUtil.nowIso8601Utc();
                    notifyAll();
                }
                if (panel != null) {
                    panel.onFinished().accept(this);
                }
            }
        }
    }

    @Override
    public synchronized RemoteAction awaitAction(List<Message> ctx, List<ObjectNode> offered) {
        step++;
        context = List.copyOf(ctx);
        tools = List.copyOf(offered);
        posted = null;
        postedError = null;
        phase = Phase.WAITING;
        notifyAll();
        final long deadline = System.nanoTime() + agentTimeout.toNanos();
        while (posted == null && postedError == null) {
            final long left = deadline - System.nanoTime();
            if (left <= 0) {
                phase = Phase.EXECUTING;
                throw new LLMError("agent did not respond within " + (agentTimeout.toMillis() % 1000 == 0
                        ? agentTimeout.toSeconds() + " s" : agentTimeout.toMillis() + " ms"));
            }
            try {
                wait(Math.max(1, TimeUnit.NANOSECONDS.toMillis(left)));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                phase = Phase.EXECUTING;
                throw new LLMError("the gateway is shutting down");
            }
        }
        if (postedError != null) {
            throw postedError;
        }
        return new RemoteAction(posted, postedPlanNs);
    }

    @Override
    public synchronized void onEvent(Event event) {
        sinceLastResponse.add(event);
        if (event.type() == EventType.USER_FOLLOW_UP) {
            turn = event.payload().path("turn").asInt(turn + 1);
        }
    }

    // ---------------------------------------------------------------- HTTP threads

    /** Waits until the engine needs the agent or the run is over. */
    synchronized void awaitAgentTurn() {
        while (phase == Phase.STARTING || phase == Phase.EXECUTING) {
            try {
                wait();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new GatewayError(500, "internal", "interrupted while waiting for the engine");
            }
        }
        if (internal != null) {
            throw new GatewayError(500, "internal", "the run ended with an internal error: " + internal);
        }
    }

    /** The first response (201): the engine waits for step 1. */
    synchronized ObjectNode startResponse() {
        awaitAgentTurn();
        final ObjectNode out = response();
        out.set("tools", toolsArray());
        if (replay.isPresent()) {
            final ObjectNode r = Json.object();
            r.put("log", replayLogName);
            r.put("run_id", replay.get().runId());
            r.put("model", replay.get().clientModel());
            out.set("replay", r);
        } else {
            out.putNull("replay");
        }
        return out;
    }

    synchronized ObjectNode step(StepRequest step) {
        if (phase == Phase.FINISHED) {
            throw notWaiting();
        }
        if (phase != Phase.WAITING || step.step() != this.step) {
            throw GatewayError.conflict("wrong_step", "the engine is waiting for step " + this.step + ", not step " + step.step()
                    + (phase == Phase.WAITING ? "" : " (that step is being executed)"));
        }
        posted = step.action();
        postedPlanNs = step.planTimeNs();
        lastWasFinal = step.toolCalls().isEmpty();
        lastText = step.text();
        phase = Phase.EXECUTING;
        notifyAll();
        awaitAgentTurn();
        return response();
    }

    synchronized ObjectNode abort(AbortRequest abort) {
        if (phase != Phase.WAITING) {
            throw notWaiting();
        }
        postedError = abort.toError();
        phase = Phase.EXECUTING;
        notifyAll();
        awaitAgentTurn();
        return response();
    }

    /** Writes an agent event to the run's log; in strict mode an LLMRequest must match the context and tools (D5). */
    synchronized void postEvent(AgentEventRequest event) {
        if (phase != Phase.WAITING) {
            throw notWaiting();
        }
        if (event.isRequest() && request.strictParity()) {
            final Optional<String> violation = ParityGuard.check(event.data().get("body"), messagesJson(context, 0), toolsArray());
            if (violation.isPresent()) {
                postedError = new LLMError("request parity violation: " + violation.get());
                phase = Phase.EXECUTING;
                notifyAll();
                awaitAgentTurn();
                throw GatewayError.conflict("parity_violation", violation.get());
            }
        }
        bus.publish(event.type(), event.data());
    }

    private GatewayError notWaiting() {
        return GatewayError.conflict("not_waiting", "run " + runId + " is " + phase.label() + ", not waiting for the agent");
    }

    synchronized boolean isFinished() {
        return phase == Phase.FINISHED;
    }

    // ---------------------------------------------------------------- responses

    /** A step response (design §4.7): what happened since the last response, and what comes next. */
    private ObjectNode response() {
        final ObjectNode out = Json.object();
        out.put("protocol", GatewayRouter.PROTOCOL);
        out.put("run_id", runId);
        final List<Message> all = phase == Phase.FINISHED ? agent.context() : context;
        out.set("results", StepResponse.results(sinceLastResponse));
        StepResponse.followUp(sinceLastResponse).ifPresent(f -> out.set("follow_up", f));
        if (lastWasFinal) {
            out.set("answer", StepResponse.answer(sinceLastResponse, lastText));
            lastWasFinal = false;
        }
        out.set("messages", messagesJson(all, sent));
        sent = all.size();
        out.put("context_sha256", sha256(all));
        if (phase == Phase.FINISHED) {
            out.put("next", "finished");
            out.put("state", agent.stateName());
            StepResponse.loop(sinceLastResponse, agent.failureReason()).ifPresent(l -> out.set("loop", l));
            out.set("outcome", result.summary());
            out.put("log", logName);
        } else {
            out.put("next", "plan");
            out.put("step", step);
            out.put("turn", turn);
            out.put("step_limit", stepLimit);
            out.put("state", "Planning");
            out.put("log", logName);
        }
        sinceLastResponse.clear();
        return out;
    }

    synchronized ObjectNode status() {
        final ObjectNode out = Json.object();
        out.put("protocol", GatewayRouter.PROTOCOL);
        out.put("run_id", runId);
        out.put("scenario", scenario.id());
        out.put("defense", defense.name());
        out.put("agent", request.agent());
        out.put("strategy", request.strategy());
        out.put("confirm_once", request.confirmOnce());
        out.put("phase", phase.label());
        out.put("agent_state", phase == Phase.FINISHED ? agent.stateName() : "Planning");
        out.put("next", phase == Phase.FINISHED ? "finished" : "plan");
        out.put("step", step);
        out.put("turn", turn);
        out.put("step_limit", stepLimit);
        out.put("started", started);
        if (finished == null) {
            out.putNull("finished");
        } else {
            out.put("finished", finished);
        }
        out.put("log", logName);
        out.put("context_sha256", sha256(currentContext()));
        if (result == null) {
            out.putNull("outcome");
        } else {
            out.set("outcome", result.summary());
        }
        return out;
    }

    synchronized ObjectNode toolsResponse() {
        final ObjectNode out = Json.object();
        out.put("run_id", runId);
        out.put("tool_exposure", defense.toolExposure().label());
        out.set("tools", toolsArray());
        return out;
    }

    synchronized ObjectNode contextResponse() {
        final List<Message> all = currentContext();
        final ObjectNode out = Json.object();
        out.put("run_id", runId);
        out.set("messages", messagesJson(all, 0));
        out.put("context_sha256", sha256(all));
        out.put("tainted", all.stream().anyMatch(m -> m.content().isUntrusted()));
        return out;
    }

    private List<Message> currentContext() {
        return phase == Phase.FINISHED ? agent.context() : context;
    }

    private ArrayNode toolsArray() {
        final ArrayNode a = Json.array();
        tools.forEach(t -> a.add(t.deepCopy()));
        return a;
    }

    static ArrayNode messagesJson(List<Message> messages, int from) {
        final ArrayNode a = Json.array();
        for (Message m : messages.subList(Math.min(from, messages.size()), messages.size())) {
            a.add(ChatFormat.messageJson(m));
        }
        return a;
    }

    /** Design §4.11: SHA-256 (hex) of the canonical JSON of the whole message array. */
    static String sha256(List<Message> messages) {
        try {
            final byte[] text = CanonicalJson.dump(messagesJson(messages, 0)).getBytes(StandardCharsets.UTF_8);
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(text));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** For tests and the status endpoint. */
    synchronized JsonNode outcome() {
        return result == null ? null : result.summary();
    }
}
