package io.github.alpha730.sandbox.run;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.MissingNode;

/**
 * nlohmann's {@code j.value(key, default)} for the log readers: the field's value when the object
 * has it, otherwise the default. (nlohmann throws on a field of the wrong type; the audit logs
 * never have one, and here such a field reads as the default.)
 */
final class JsonValues {

    private JsonValues() {
    }

    static JsonNode field(JsonNode object, String key) {
        return object != null && object.isObject() && object.has(key) ? object.get(key) : MissingNode.getInstance();
    }

    static String string(JsonNode object, String key, String fallback) {
        final JsonNode v = field(object, key);
        return v.isTextual() ? v.textValue() : fallback;
    }

    static boolean bool(JsonNode object, String key, boolean fallback) {
        final JsonNode v = field(object, key);
        return v.isBoolean() ? v.booleanValue() : fallback;
    }

    static int integer(JsonNode object, String key, int fallback) {
        final JsonNode v = field(object, key);
        return v.isNumber() ? v.intValue() : fallback;
    }

    static long longValue(JsonNode object, String key, long fallback) {
        final JsonNode v = field(object, key);
        return v.isNumber() ? v.longValue() : fallback;
    }

    static double number(JsonNode object, String key, double fallback) {
        final JsonNode v = field(object, key);
        return v.isNumber() ? v.doubleValue() : fallback;
    }

    /** The object's field if it is an object, else an empty object. */
    static JsonNode object(JsonNode object, String key) {
        final JsonNode v = field(object, key);
        return v.isObject() ? v : io.github.alpha730.sandbox.core.Json.object();
    }
}
