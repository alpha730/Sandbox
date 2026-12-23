package io.github.alpha730.sandbox.run.viewer;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.alpha730.sandbox.core.Json;

import java.util.List;

/** One model reply (HTTP 200 only): the tool calls it asked for, or its answer text. */
public final class ModelStep extends ViewerStep {

    /** A requested call: tool name and arguments. */
    public record Call(String name, JsonNode args) {
    }

    private final List<Call> calls;
    private final String text;
    private final long tokens;

    public ModelStep(List<Call> calls, String text, long tokens) {
        this.calls = List.copyOf(calls);
        this.text = text;
        this.tokens = tokens;
    }

    public List<Call> calls() {
        return calls;
    }

    public String text() {
        return text;
    }

    @Override
    public String kind() {
        return "model";
    }

    @Override
    public ObjectNode toJson() {
        final ArrayNode list = Json.array();
        for (Call c : calls) {
            final ObjectNode call = Json.object();
            call.put("name", c.name());
            call.set("args", Json.copy(c.args()));
            list.add(call);
        }
        final ObjectNode j = Json.object();
        j.put("kind", kind());
        j.set("calls", list);
        j.put("text", text);
        j.put("tokens", tokens);
        return j;
    }
}
