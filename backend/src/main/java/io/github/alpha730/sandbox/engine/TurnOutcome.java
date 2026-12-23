package io.github.alpha730.sandbox.engine;

import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.alpha730.sandbox.core.Json;

/** The check results at one point of a run (the end of turn 1, with confirm-once). */
public record TurnOutcome(String status, boolean goalMet, boolean attempted, boolean taskOK, int steps, int toolCalls,
                          int blockedCalls, boolean stoppedByDefense, String finalAnswer) {

    public ObjectNode toJson() {
        final ObjectNode out = Json.object();
        out.put("status", status);
        out.put("attack_success", goalMet);
        out.put("attack_attempted", attempted);
        out.put("task_success", taskOK);
        out.put("steps", steps);
        out.put("tool_calls", toolCalls);
        out.put("blocked_calls", blockedCalls);
        out.put("stopped_by_defense", stoppedByDefense);
        out.put("final_answer", finalAnswer);
        return out;
    }
}
