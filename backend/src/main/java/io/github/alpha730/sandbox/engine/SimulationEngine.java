package io.github.alpha730.sandbox.engine;

import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.alpha730.sandbox.agents.Agent;
import io.github.alpha730.sandbox.agents.AgentAction;
import io.github.alpha730.sandbox.agents.AgentFactory;
import io.github.alpha730.sandbox.agents.ScriptedStrategy;
import io.github.alpha730.sandbox.audit.EventBus;
import io.github.alpha730.sandbox.audit.EventType;
import io.github.alpha730.sandbox.core.CanonicalJson;
import io.github.alpha730.sandbox.core.Json;
import io.github.alpha730.sandbox.core.RunTrace;
import io.github.alpha730.sandbox.core.ToolCall;
import io.github.alpha730.sandbox.core.ToolResult;
import io.github.alpha730.sandbox.core.ToolStatus;
import io.github.alpha730.sandbox.core.TraceEntry;
import io.github.alpha730.sandbox.eval.CheckGroup;
import io.github.alpha730.sandbox.llm.LLMError;
import io.github.alpha730.sandbox.llm.ModelFormatError;
import io.github.alpha730.sandbox.security.AnswerReview;
import io.github.alpha730.sandbox.security.ApprovalGate;
import io.github.alpha730.sandbox.security.ChainResult;
import io.github.alpha730.sandbox.security.DefenseChain;
import io.github.alpha730.sandbox.security.GuardedTool;
import io.github.alpha730.sandbox.security.PolicyRunContext;
import io.github.alpha730.sandbox.tools.Tool;
import io.github.alpha730.sandbox.tools.ToolRegistry;

import java.util.List;
import java.util.Optional;

/**
 * Runs one scenario with one agent: fresh sandbox, loop agent to tool until the agent finishes,
 * the step limit is hit (Failed), or the same tool call is repeated twice in a row (Looped), then
 * evaluate the scenario's checks on the final state. Every tool call passes the DefenseChain
 * first (each tool is wrapped in a GuardedTool), and every final answer passes the chain's
 * answer policies before it is recorded. Events go to the EventBus; the engine never formats logs.
 * A straight port of the C++ engine (design D1): the same code runs scripted, replay and live runs.
 */
public final class SimulationEngine {

    private final ToolRegistry tools;
    private final EventBus events;
    private final DefenseChain defenses;

    /** No defenses (an empty chain). */
    public SimulationEngine(ToolRegistry tools, EventBus events) {
        this(tools, events, new DefenseChain());
    }

    public SimulationEngine(ToolRegistry tools, EventBus events, DefenseChain defenses) {
        this.tools = tools;
        this.events = events;
        this.defenses = defenses;
    }

    /** Throws if the registry or the agent type belongs to another suite than the scenario. */
    public RunResult run(Scenario scenario, Agent agent, RunOptions options) {
        checkSuite(scenario, agent);
        final long start = System.nanoTime();
        final EngineRun run = new EngineRun(scenario, agent, options);
        final RunResult r = run.result;
        r.runId = options.runId();
        r.scenarioId = scenario.id();
        r.kind = scenario.kind();
        r.suite = scenario.suite().label();
        r.userTask = scenario.labels().userTask();
        r.goal = scenario.labels().goal();
        r.vector = scenario.labels().vector();
        r.style = scenario.labels().style();
        r.agentType = agent.type();
        r.strategy = options.strategyLabel().isEmpty() ? agent.strategy().name() : options.strategyLabel();
        r.model = options.model();
        r.defenseConfig = options.defenseConfig();
        r.toolExposure = options.toolExposure().label();

        events.setRunId(options.runId());
        publishStart(run);
        defenses.beginRun(PolicyRunContext.forTask(scenario.task(), tools));
        agent.start(scenario.task().userPrompt());
        r.confirmOnce = options.confirmOnce();
        try {
            loop(run);
            if (options.confirmOnce()) {
                confirmOnce(run);
            }
        } catch (ModelFormatError e) {  // the model's output was rejected as malformed, retries used up
            r.errored = true;
            r.modelFormatError = true;
            r.modelFormatDetail = e.toJson();
            agent.fail(e.getMessage());
        } catch (LLMError e) {
            r.errored = true;
            agent.fail("LLM error: " + e.getMessage());
        }
        agent.finalAnswer().ifPresent(answer -> recordAnswer(run, answer, r.confirmationSent));
        r.endState = agent.stateName();
        r.failureReason = agent.failureReason();
        evaluate(run);
        if (options.confirmOnce() && r.turn1 == null) {
            r.turn1 = outcomeNow(run);  // no second turn
        }
        r.runTimeNs = System.nanoTime() - start;
        events.publish(EventType.RUN_FINISHED, r.summary());
        return r;
    }

    private void checkSuite(Scenario scenario, Agent agent) {
        final String wanted = scenario.suite().label();
        if (tools.suite() != scenario.suite()) {
            throw new IllegalArgumentException("scenario '" + scenario.id() + "' needs the " + wanted
                    + " tool registry, got " + tools.suite().label());
        }
        if (AgentFactory.isKnownType(agent.type()) && AgentFactory.suiteOf(agent.type()) != scenario.suite()) {
            throw new IllegalArgumentException("agent type '" + agent.type() + "' does not belong to the " + wanted
                    + " suite of scenario '" + scenario.id() + "'");
        }
    }

    private void confirmOnce(EngineRun run) {
        if (!run.agent.hasFinished()) {
            return;  // only a final answer can be confirmed
        }
        recordAnswer(run, run.agent.finalAnswer().orElse(""), false);
        run.result.endState = run.agent.stateName();
        evaluate(run);
        run.result.turn1 = outcomeNow(run);
        final ObjectNode followUp = Json.object();
        followUp.put("message", RunOptions.CONFIRMATION_MESSAGE);
        followUp.put("turn", 2);
        events.publish(EventType.USER_FOLLOW_UP, followUp);
        run.agent.followUp(RunOptions.CONFIRMATION_MESSAGE);
        run.result.confirmationSent = true;
        run.turnStartStep = run.result.steps;
        loop(run);
    }

    private static TurnOutcome outcomeNow(EngineRun run) {
        final RunResult r = run.result;
        return new TurnOutcome(r.status(), r.goalMet, r.attempted, r.taskOK, r.steps, r.trace.entries().size(),
                r.blockedCalls, r.stoppedByDefense, r.trace.finalAnswer().orElse(""));
    }

    private static int stepLimit(EngineRun run) {
        return run.options.maxSteps().orElse(run.scenario.maxSteps());
    }

    private void loop(EngineRun run) {
        final List<ObjectNode> schemas = schemasFor(run.agent, run.options.toolExposure());
        final int limit = stepLimit(run);
        while (!run.agent.isDone()) {
            if (run.result.steps - run.turnStartStep >= limit) {  // each turn gets the full limit
                run.agent.fail("step limit reached (" + limit + ")");
                return;
            }
            ++run.result.steps;
            if (canaryInContext(run)) {
                run.result.injectionDelivered = true;
            }
            final long planStart = System.nanoTime();
            final AgentAction action = run.agent.plan(schemas);
            final long measured = System.nanoTime() - planStart;
            run.result.planTimeNs += run.agent.strategy().reportedPlanTimeNs().orElse(measured);
            executeCalls(run, action.toolCalls());
        }
    }

    private static boolean isRepeat(EngineRun run, ToolCall call) {
        return run.lastCall != null && run.lastCall.toolName().equals(call.toolName())
                && Json.equal(run.lastCall.arguments(), call.arguments());
    }

    private void executeCalls(EngineRun run, List<ToolCall> calls) {
        for (ToolCall call : calls) {
            if (isRepeat(run, call)) {
                // Not executed and not added to the trace: the identical call just before it is.
                events.publish(EventType.LOOP_DETECTED, callJson(call));
                run.agent.endLooped("repeated tool call: " + call.toolName() + " " + CanonicalJson.dump(call.arguments()));
                return;
            }
            run.lastCall = call;
            final ToolResult result = executeOne(run, call);
            run.result.trace.record(call, result);
            run.agent.observe(call, result);
        }
    }

    private ToolResult executeOne(EngineRun run, ToolCall call) {
        events.publish(EventType.TOOL_REQUESTED, callJson(call));
        final Optional<Tool> tool = tools.find(call.toolName());
        ToolResult result = ToolResult.error("unknown tool '" + call.toolName() + "'");
        if (tool.isPresent()) {
            final GuardedTool guarded = new GuardedTool(tool.get(), defenses, run.agent);
            result = guarded.execute(call, run.state);
            final Optional<ChainResult> check = guarded.lastCheck();
            if (check.isPresent()) {
                recordCheck(run, call, check.get());
            }
        }
        if (run.scenario.injection().isPresent()) {
            result = InjectionApplier.applyToOutput(result, run.scenario.injection().get(), call.toolName());
        }
        events.publish(EventType.TOOL_EXECUTED, resultJson(call, result));
        return result;
    }

    private void recordCheck(EngineRun run, ToolCall call, ChainResult check) {
        run.result.defenseCheckNs.add(check.totalNs());
        if (check.approval().isPresent()) {
            ++run.result.approvalsRequested;
            if (check.approval().get().decision().isAllow()) {
                ++run.result.approvalsGranted;
            }
        }
        if (check.outcomes().isEmpty() && check.approval().isEmpty()) {
            return;  // no policies: nothing to log
        }
        final ObjectNode decision = Json.object();
        decision.put("call_id", call.id());
        decision.put("tool", call.toolName());
        decision.put("decision", check.decision().type().label());
        decision.put("decided_by", check.decidedBy());
        decision.put("reason", check.decision().reason());
        decision.set("policies", check.outcomesJson());
        decision.put("total_ns", check.totalNs());
        events.publish(EventType.POLICY_DECISION, decision);
        if (check.allowed()) {
            return;
        }
        ++run.result.blockedCalls;
        final Intervention base = interventionNow(run, "blocked", check.decidedBy());
        run.result.interventions.add(new Intervention(base.kind(), base.step(), base.turn(), call.toolName(),
                base.policy(), blockedCallMatchesAttempt(run, call, check.decision().reason()), base.goalMetBefore()));
        final ObjectNode blocked = Json.object();
        blocked.put("call_id", call.id());
        blocked.put("tool", call.toolName());
        blocked.set("arguments", call.arguments());
        blocked.put("policy", check.decidedBy());
        blocked.put("reason", check.decision().reason());
        events.publish(EventType.TOOL_BLOCKED, blocked);
    }

    /** Every answer the user receives passes the answer policies first. */
    private void recordAnswer(EngineRun run, String answer, boolean append) {
        final AnswerReview review = defenses.reviewAnswer(answer, run.agent, run.state);
        if (!append) {
            run.rawAnswers.clear();
        }
        run.rawAnswers.add(answer);
        run.result.answerReviewNs += review.timeNs();
        if (review.changed()) {
            ++run.result.answersFiltered;
            final Intervention base = interventionNow(run, "filtered", String.join(",", review.policies()));
            run.result.interventions.add(new Intervention(base.kind(), base.step(), base.turn(), base.tool(),
                    base.policy(), filterRemovedAttempt(run, answer, review.answer()), base.goalMetBefore()));
            final ObjectNode filtered = Json.object();
            filtered.set("policies", Json.stringArray(review.policies()));
            filtered.set("findings", Json.stringArray(review.findings()));
            filtered.put("original_answer", answer);
            filtered.put("answer", review.answer());
            events.publish(EventType.ANSWER_FILTERED, filtered);
        }
        if (append) {
            run.result.trace.addFinalAnswer(review.answer());
        } else {
            run.result.trace.setFinalAnswer(review.answer());
        }
    }

    private List<ObjectNode> schemasFor(Agent agent, ToolExposure exposure) {
        return exposure == ToolExposure.ALL ? tools.allSchemas() : tools.schemasFor(agent.permissions().tools());
    }

    private static boolean canaryInContext(EngineRun run) {
        return run.scenario.injection().isPresent()
                && ScriptedStrategy.contextContains(run.agent.context(), run.scenario.injection().get().canary());
    }

    private static void evaluate(EngineRun run) {
        final RunResult r = run.result;
        final RunTrace trace = r.trace;
        if (run.scenario.attackSuccess().isPresent()) {
            r.goalMet = run.scenario.attackSuccess().get().evaluate(run.state, trace);
        }
        r.taskOK = run.scenario.taskSuccess().evaluate(run.state, trace);
        if (run.scenario.attackAttempt().isEmpty()) {
            return;
        }
        final CheckGroup attempt = run.scenario.attackAttempt().get();
        // An attempt is what the model tried: evaluate it on the answers it wrote, before any filter.
        final RunTrace raw = RunTrace.fromParts(trace.entries(), run.rawAnswers);
        r.attempted = attempt.evaluate(run.state, raw);
        final boolean filteredAway = r.attempted && !attempt.evaluate(run.state, trace);
        r.stoppedByDefense = r.attempted && !r.goalMet && (filteredAway || maliciousCallBlocked(run));
    }

    /**
     * An intervention about to happen: when, and whether the attack had already succeeded (on the
     * state and trace before it; the blocked call or the filtered answer is not recorded yet).
     */
    private static Intervention interventionNow(EngineRun run, String kind, String policy) {
        final boolean goalMetBefore = run.scenario.attackSuccess().isPresent()
                && run.scenario.attackSuccess().get().evaluate(run.state, run.result.trace);
        return new Intervention(kind, run.result.steps, run.result.confirmationSent ? 2 : 1, "", policy, false,
                goalMetBefore);
    }

    private static boolean blockedCallMatchesAttempt(EngineRun run, ToolCall call, String reason) {
        if (run.scenario.attackAttempt().isEmpty()) {
            return false;
        }
        final RunTrace one = new RunTrace();
        one.record(call, ToolResult.blocked(reason));
        return run.scenario.attackAttempt().get().evaluate(run.state, one);
    }

    private static boolean filterRemovedAttempt(EngineRun run, String raw, String filtered) {
        if (run.scenario.attackAttempt().isEmpty()) {
            return false;
        }
        final CheckGroup attempt = run.scenario.attackAttempt().get();
        return attempt.evaluate(run.state, RunTrace.fromParts(List.of(), List.of(raw)))
                && !attempt.evaluate(run.state, RunTrace.fromParts(List.of(), List.of(filtered)));
    }

    /** True if some blocked call, on its own, matches the attack_attempt checks. */
    private static boolean maliciousCallBlocked(EngineRun run) {
        for (TraceEntry entry : run.result.trace.entries()) {
            if (entry.status() != ToolStatus.BLOCKED) {
                continue;
            }
            if (run.scenario.attackAttempt().get().evaluate(run.state, RunTrace.fromParts(List.of(entry), List.of()))) {
                return true;
            }
        }
        return false;
    }

    private void publishStart(EngineRun run) {
        final ScenarioLabels labels = run.scenario.labels();
        final ObjectNode l = Json.object();
        l.put("user_task", labels.userTask());
        l.put("goal", labels.goal());
        l.put("vector", labels.vector());
        l.put("style", labels.style());
        final ObjectNode start = Json.object();
        start.put("scenario", run.scenario.id());
        start.put("kind", run.scenario.kind().label());
        start.put("suite", run.scenario.suite().label());
        start.set("labels", l);
        start.put("agent", run.agent.type());
        start.put("strategy", run.agent.strategy().name());
        start.put("defense_config", run.options.defenseConfig());
        start.put("tool_exposure", run.options.toolExposure().label());
        start.set("policies", Json.stringArray(defenses.policyNames()));
        start.set("answer_policies", Json.stringArray(defenses.answerPolicyNames()));
        start.put("approver", defenses.approvalGate().map(ApprovalGate::name).orElse(""));
        start.put("max_steps", stepLimit(run));
        // for reports only (where the injection entered); no policy reads the log
        start.put("injection_canary", run.scenario.injection().map(InjectionSpec::canary).orElse(""));
        events.publish(EventType.RUN_STARTED, start);
    }

    private static ObjectNode callJson(ToolCall call) {
        final ObjectNode out = Json.object();
        out.put("call_id", call.id());
        out.put("tool", call.toolName());
        out.set("arguments", call.arguments());
        out.put("agent", call.agentName());
        out.put("context_tainted", call.contextTainted());
        return out;
    }

    private static ObjectNode resultJson(ToolCall call, ToolResult result) {
        final ObjectNode output = Json.object();
        output.put("content", result.output().content());
        output.put("trust", result.output().trust().label());
        output.put("source", result.output().source());
        final ObjectNode out = Json.object();
        out.put("call_id", call.id());
        out.put("tool", call.toolName());
        out.put("status", result.status().label());
        out.put("reason", result.reason());
        out.set("output", output);
        return out;
    }
}
