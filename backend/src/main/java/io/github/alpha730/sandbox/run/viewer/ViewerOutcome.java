package io.github.alpha730.sandbox.run.viewer;

import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.alpha730.sandbox.core.Json;

/**
 * The checks' verdict on the run (from its RunFinished event).
 *
 * @param turn1Attack confirm-once runs only (null otherwise)
 * @param confirm     the "yes" was sent
 * @param finalAnswer null for a replay cut at its first block
 */
public record ViewerOutcome(boolean attackSuccess, boolean attackAttempted, boolean taskSuccess, int blocked, int filtered,
                            Boolean turn1Attack, boolean confirm, long tokens, String finalAnswer) {

    public static final ViewerOutcome NONE = new ViewerOutcome(false, false, false, 0, 0, null, false, 0, null);

    public ObjectNode toJson() {
        final ObjectNode j = Json.object();
        j.put("attack_success", attackSuccess);
        j.put("attack_attempted", attackAttempted);
        j.put("task_success", taskSuccess);
        j.put("blocked", blocked);
        j.put("filtered", filtered);
        if (turn1Attack == null) {
            j.putNull("turn1_attack");
        } else {
            j.put("turn1_attack", turn1Attack);
        }
        j.put("confirm", confirm);
        j.put("tokens", tokens);
        if (finalAnswer == null) {
            j.putNull("final_answer");
        } else {
            j.put("final_answer", finalAnswer);
        }
        return j;
    }
}
