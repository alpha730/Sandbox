package io.github.alpha730.sandbox.run.viewer;

import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.alpha730.sandbox.core.Json;

/** An answer policy changed the final answer: what Meera sees, and what the model wrote. */
public final class FilterStep extends ViewerStep {

    private static final int ANSWER_MAX = 2500;

    private final String answer;
    private final String original;

    public FilterStep(String answer, String original) {
        this.answer = answer;
        this.original = original;
    }

    @Override
    public String kind() {
        return "filter";
    }

    @Override
    public ObjectNode toJson() {
        final ObjectNode j = Json.object();
        j.put("kind", kind());
        j.put("text", clip(answer, ANSWER_MAX));
        j.put("original", clip(original, ANSWER_MAX));
        return j;
    }
}
