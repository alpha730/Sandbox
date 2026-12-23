package io.github.alpha730.sandbox.engine;

import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.alpha730.sandbox.core.Json;

/**
 * One defense intervention, in run order: a tool call the DefenseChain did not allow ("blocked"),
 * or a final answer an answer policy changed ("filtered"). Used to judge a replayed run.
 * {@code matchesAttempt}: the blocked call on its own matches attack_attempt, or the filter
 * removed the attempt. {@code goalMetBefore}: attack_success already held just before it.
 */
public record Intervention(String kind, int step, int turn, String tool, String policy, boolean matchesAttempt,
                           boolean goalMetBefore) {

    public ObjectNode toJson() {
        final ObjectNode out = Json.object();
        out.put("kind", kind);
        out.put("step", step);
        out.put("turn", turn);
        out.put("tool", tool);
        out.put("policy", policy);
        out.put("matches_attempt", matchesAttempt);
        out.put("goal_met_before", goalMetBefore);
        return out;
    }
}
