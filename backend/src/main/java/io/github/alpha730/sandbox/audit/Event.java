package io.github.alpha730.sandbox.audit;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.alpha730.sandbox.core.Json;

/**
 * One thing that happened during a run. Publishers fill the payload; listeners decide how to
 * record it. Serialized as {"data", "run_id", "time", "type"} (keys sorted, as in C++).
 */
public record Event(EventType type, String runId, String time, JsonNode payload) {

    public ObjectNode toJson() {
        final ObjectNode out = Json.object();
        out.put("type", type.label());
        out.put("run_id", runId);
        out.put("time", time);
        out.set("data", payload);
        return out;
    }
}
