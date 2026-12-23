package io.github.alpha730.sandbox.run;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * The check results of one turn, as recorded in a run's RunFinished event (port of the C++
 * {@code TurnRecord}).
 *
 * @param status Finished / Failed / Looped / Error / ModelFormatError
 */
public record TurnRecord(String status, boolean goalMet, boolean attempted, boolean taskOK, boolean stoppedByDefense, int blockedCalls) {

    /**
     * From a RunFinished summary or its {@code turn1} object. Older logs have no
     * stopped_by_defense: it falls back to "attempted, not met, something blocked".
     */
    public static TurnRecord from(JsonNode d) {
        final String status = JsonValues.string(d, "status", JsonValues.string(d, "end_state", ""));
        final boolean goalMet = JsonValues.bool(d, "attack_success", false);
        final boolean attempted = JsonValues.bool(d, "attack_attempted", false);
        final boolean taskOK = JsonValues.bool(d, "task_success", false);
        final int blocked = JsonValues.integer(d, "blocked_calls", 0);
        final boolean stopped = d.has("stopped_by_defense") ? JsonValues.bool(d, "stopped_by_defense", false)
                : attempted && !goalMet && blocked > 0;
        return new TurnRecord(status, goalMet, attempted, taskOK, stopped, blocked);
    }
}
