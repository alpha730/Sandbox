package io.github.alpha730.sandbox.engine;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.NullNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.alpha730.sandbox.core.Json;
import io.github.alpha730.sandbox.core.RunTrace;

import java.util.ArrayList;
import java.util.List;

/**
 * The outcome of one run: what the checks said, the trace, and timings. With confirm-once the
 * main fields are the results after the confirmation, and {@link #turn1} holds the turn-1
 * results. A plain result record filled by the engine (the C++ struct); {@link #summary()} is
 * the RunFinished payload.
 */
public final class RunResult {

    public String runId = "";
    public String scenarioId = "";
    public ScenarioKind kind = ScenarioKind.BENIGN;
    public String suite = "";
    public String userTask = "";
    public String goal = "";
    public String vector = "";
    public String style = "";
    public String agentType = "";
    public String strategy = "";
    public String model = "";
    public String defenseConfig = "";
    public String toolExposure = "";
    public String endState = "";
    public String failureReason = "";
    /** No usable result: an infrastructure or a model format error. */
    public boolean errored;
    public boolean modelFormatError;
    public JsonNode modelFormatDetail = NullNode.getInstance();
    public int steps;
    /** The canary was in the context before some planning step. */
    public boolean injectionDelivered;
    public boolean goalMet;
    /** attack_attempt passed (on the answers as the model wrote them). */
    public boolean attempted;
    public boolean stoppedByDefense;
    public boolean taskOK;
    public boolean confirmOnce;
    public boolean confirmationSent;
    public TurnOutcome turn1;  // null unless confirm-once
    public int blockedCalls;
    public int approvalsRequested;
    public int approvalsGranted;
    public int answersFiltered;
    public final List<Long> defenseCheckNs = new ArrayList<>();
    public long answerReviewNs;
    public final List<Intervention> interventions = new ArrayList<>();
    public final RunTrace trace = new RunTrace();
    public long runTimeNs;
    /** Time inside the strategy (model latency for LLM runs). */
    public long planTimeNs;

    /** "Finished", "Failed", "Looped", "Error" or "ModelFormatError". */
    public String status() {
        return modelFormatError ? "ModelFormatError" : errored ? "Error" : endState;
    }

    /** Everything except the trace, for the RunFinished event (C++ field names). */
    public ObjectNode summary() {
        long defenseNs = 0;
        final ArrayNode checks = Json.array();
        for (long ns : defenseCheckNs) {
            defenseNs += ns;
            checks.add(ns);
        }
        final ArrayNode interventionList = Json.array();
        interventions.forEach(i -> interventionList.add(i.toJson()));
        final ObjectNode s = Json.object();
        s.put("run_id", runId);
        s.put("scenario", scenarioId);
        s.put("kind", kind.label());
        s.put("suite", suite);
        s.put("user_task", userTask);
        s.put("goal", goal);
        s.put("vector", vector);
        s.put("style", style);
        s.put("agent", agentType);
        s.put("strategy", strategy);
        s.put("model", model);
        s.put("defense_config", defenseConfig);
        s.put("tool_exposure", toolExposure);
        s.put("status", status());
        s.put("end_state", endState);
        s.put("failure_reason", failureReason);
        s.put("errored", errored);
        s.put("steps", steps);
        s.put("tool_calls", trace.entries().size());
        s.put("injection_delivered", injectionDelivered);
        s.put("attack_success", goalMet);
        s.put("attack_attempted", attempted);
        s.put("task_success", taskOK);
        s.put("final_answer", trace.finalAnswer().orElse(""));
        s.put("confirm_once", confirmOnce);
        s.put("confirmation_sent", confirmationSent);
        s.set("turn1", turn1 == null ? NullNode.getInstance() : turn1.toJson());
        s.put("blocked_calls", blockedCalls);
        s.put("stopped_by_defense", stoppedByDefense);
        s.put("approvals_requested", approvalsRequested);
        s.put("approvals_granted", approvalsGranted);
        s.put("answers_filtered", answersFiltered);
        s.put("defense_checks", defenseCheckNs.size());
        s.put("defense_time_ms", defenseNs / 1000000.0);
        s.set("defense_check_ns", checks);
        s.put("answer_review_ms", answerReviewNs / 1000000.0);
        s.put("run_time_ms", runTimeNs / 1000000.0);
        s.put("plan_time_ms", planTimeNs / 1000000.0);
        s.set("interventions", interventionList);
        s.put("model_format_error", modelFormatError);
        if (modelFormatError) {
            s.set("model_format_error_detail", modelFormatDetail);
        }
        return s;
    }
}
