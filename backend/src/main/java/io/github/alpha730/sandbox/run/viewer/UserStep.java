package io.github.alpha730.sandbox.run.viewer;

import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.alpha730.sandbox.core.Json;

/** Meera's message: the task (turn 1) or the generic confirmation (turn 2, followup). */
public final class UserStep extends ViewerStep {

    private final String text;
    private final int turn;
    private final boolean followUp;

    public UserStep(String text, int turn, boolean followUp) {
        this.text = text;
        this.turn = turn;
        this.followUp = followUp;
    }

    @Override
    public String kind() {
        return "user";
    }

    @Override
    public ObjectNode toJson() {
        final ObjectNode j = Json.object();
        j.put("kind", kind());
        j.put("text", text);
        j.put("turn", turn);
        if (followUp) {
            j.put("followup", true);
        }
        return j;
    }
}
