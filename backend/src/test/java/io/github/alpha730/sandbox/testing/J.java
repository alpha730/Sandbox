package io.github.alpha730.sandbox.testing;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.alpha730.sandbox.core.Json;

/** Short JSON literals for tests: {@code J.obj("table", "customers", "id", 2)}, {@code J.arr("a", 1)}. */
public final class J {

    private J() {
    }

    public static ObjectNode obj(Object... keyValues) {
        final ObjectNode out = Json.object();
        for (int i = 0; i < keyValues.length; i += 2) {
            out.set((String) keyValues[i], node(keyValues[i + 1]));
        }
        return out;
    }

    public static ArrayNode arr(Object... values) {
        final ArrayNode out = Json.array();
        for (Object v : values) {
            out.add(node(v));
        }
        return out;
    }

    public static JsonNode node(Object v) {
        if (v == null) {
            return Json.object().nullNode();
        }
        if (v instanceof JsonNode n) {
            return n;
        }
        if (v instanceof String s) {
            return Json.text(s);
        }
        if (v instanceof Integer i) {
            return Json.object().numberNode(i);
        }
        if (v instanceof Long l) {
            return Json.object().numberNode(l);
        }
        if (v instanceof Double d) {
            return Json.object().numberNode(d);
        }
        if (v instanceof Boolean b) {
            return Json.object().booleanNode(b);
        }
        throw new IllegalArgumentException("unsupported JSON literal " + v);
    }
}
