package io.github.alpha730.sandbox.tools;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.alpha730.sandbox.core.Json;

import java.util.List;

/** Builders for the small JSON Schemas of the tool arguments (same shapes as the C++ literals). */
public final class JsonSchemas {

    private JsonSchemas() {
    }

    /** {"type": type}. */
    public static ObjectNode type(String type) {
        final ObjectNode out = Json.object();
        out.put("type", type);
        return out;
    }

    /** {"type": type, "description": description}. */
    public static ObjectNode type(String type, String description) {
        final ObjectNode out = type(type);
        out.put("description", description);
        return out;
    }

    /** {"type": "array", "items": {"type": "string"}}. */
    public static ObjectNode stringArray() {
        final ObjectNode out = type("array");
        out.set("items", type("string"));
        return out;
    }

    /** A properties object from alternating names and schemas. */
    public static ObjectNode properties(Object... nameSchemaPairs) {
        final ObjectNode out = Json.object();
        for (int i = 0; i < nameSchemaPairs.length; i += 2) {
            out.set((String) nameSchemaPairs[i], (JsonNode) nameSchemaPairs[i + 1]);
        }
        return out;
    }

    /** {"type": "object", "properties": properties, "required": required}. */
    public static ObjectNode object(ObjectNode properties, List<String> required) {
        final ObjectNode out = type("object");
        out.set("properties", properties);
        out.set("required", Json.stringArray(required));
        return out;
    }
}
