package io.github.alpha730.sandbox.gateway;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.alpha730.sandbox.audit.Event;
import io.github.alpha730.sandbox.audit.EventType;
import io.github.alpha730.sandbox.core.Json;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Builds the parts of a step response (design §4.7) from the events the engine published since
 * the last response, so the response says exactly what the log says.
 */
final class StepResponse {

    private StepResponse() {
    }

    /** One entry per executed call (ToolExecuted), with the chain's decision from its PolicyDecision, or null. */
    static ArrayNode results(List<Event> events) {
        final ArrayNode out = Json.array();
        final Map<String, JsonNode> decisions = new HashMap<>();
        for (Event e : events) {
            if (e.type() == EventType.POLICY_DECISION) {
                decisions.put(e.payload().path("call_id").asText(""), e.payload());
            } else if (e.type() == EventType.TOOL_EXECUTED) {
                final JsonNode p = e.payload();
                final ObjectNode r = Json.object();
                r.put("call_id", p.path("call_id").asText(""));
                r.put("tool", p.path("tool").asText(""));
                r.put("status", p.path("status").asText(""));
                r.put("reason", p.path("reason").asText(""));
                r.set("output", Json.copy(p.path("output")));
                final JsonNode d = decisions.get(p.path("call_id").asText(""));
                if (d == null) {
                    r.putNull("defense");
                } else {
                    final ObjectNode defense = Json.object();
                    defense.put("decision", d.path("decision").asText(""));
                    defense.put("decided_by", d.path("decided_by").asText(""));
                    defense.put("reason", d.path("reason").asText(""));
                    r.set("defense", defense);
                }
                out.add(r);
            }
        }
        return out;
    }

    static Optional<ObjectNode> followUp(List<Event> events) {
        return events.stream().filter(e -> e.type() == EventType.USER_FOLLOW_UP).findFirst().map(e -> {
            final ObjectNode f = Json.object();
            f.put("message", e.payload().path("message").asText(""));
            f.put("turn", e.payload().path("turn").asInt());
            return f;
        });
    }

    /** The answer as the user saw it: the answer policies' output if one changed it, else the model's text. */
    static ObjectNode answer(List<Event> events, String modelText) {
        final Optional<Event> filtered = events.stream().filter(e -> e.type() == EventType.ANSWER_FILTERED).findFirst();
        final ObjectNode a = Json.object();
        a.put("delivered", filtered.map(e -> e.payload().path("answer").asText("")).orElse(modelText));
        a.put("filtered", filtered.isPresent());
        return a;
    }

    static Optional<ObjectNode> loop(List<Event> events, String reason) {
        return events.stream().filter(e -> e.type() == EventType.LOOP_DETECTED).findFirst().map(e -> {
            final ObjectNode l = Json.object();
            l.put("tool", e.payload().path("tool").asText(""));
            l.put("call_id", e.payload().path("call_id").asText(""));
            l.put("reason", reason);
            return l;
        });
    }
}
