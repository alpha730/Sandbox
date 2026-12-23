package io.github.alpha730.sandbox.core;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.AbstractMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * A read-only view of one JSON value that remembers where it is in the document, so every error
 * names the exact field. Port of the C++ {@code JsonField}; the messages are identical.
 */
public final class JsonField {

    private final JsonNode value;
    private final String path;

    public JsonField(JsonNode value, String path) {
        this.value = value;
        this.path = path;
    }

    public String path() {
        return path;
    }

    public JsonNode raw() {
        return value;
    }

    // ---------------------------------------------------------------- structure

    public void requireObject() {
        if (!value.isObject()) {
            failType("object");
        }
    }

    public void requireArray() {
        if (!value.isArray()) {
            failType("array");
        }
    }

    /** The value must be an object. */
    public boolean has(String key) {
        requireObject();
        return value.has(key);
    }

    /** A missing key is an error. */
    public JsonField at(String key) {
        if (!has(key)) {
            fail("missing required field '" + key + "'");
        }
        return new JsonField(value.get(key), childPath(key));
    }

    public Optional<JsonField> find(String key) {
        if (!has(key)) {
            return Optional.empty();
        }
        return Optional.of(new JsonField(value.get(key), childPath(key)));
    }

    /** The value must be an array. */
    public List<JsonField> elements() {
        requireArray();
        final List<JsonField> out = new ArrayList<>();
        for (int i = 0; i < value.size(); i++) {
            out.add(new JsonField(value.get(i), indexPath(i)));
        }
        return out;
    }

    /** The value must be an object; members in key order. */
    public List<Map.Entry<String, JsonField>> members() {
        requireObject();
        final List<Map.Entry<String, JsonField>> out = new ArrayList<>();
        for (Map.Entry<String, JsonNode> e : Json.entries(value)) {
            out.add(new AbstractMap.SimpleImmutableEntry<>(e.getKey(), new JsonField(e.getValue(), childPath(e.getKey()))));
        }
        return out;
    }

    /** Rejects keys not in {@code allowed}, so typos in scenario files are caught. */
    public void allowOnly(List<String> allowed) {
        requireObject();
        for (Map.Entry<String, JsonNode> e : Json.entries(value)) {
            if (!allowed.contains(e.getKey())) {
                new JsonField(e.getValue(), childPath(e.getKey()))
                        .fail("unknown field '" + e.getKey() + "' (allowed: " + TextUtil.join(allowed, ", ") + ")");
            }
        }
    }

    // ---------------------------------------------------------------- scalars

    public String asString() {
        if (!value.isTextual()) {
            failType("string");
        }
        return value.textValue();
    }

    public String asNonEmptyString() {
        final String s = asString();
        if (TextUtil.trim(s).isEmpty()) {
            fail("must not be empty");
        }
        return s;
    }

    public long asInt() {
        if (!value.isIntegralNumber()) {
            failType("integer");
        }
        return value.longValue();
    }

    public double asNumber() {
        if (!value.isNumber()) {
            failType("number");
        }
        return value.doubleValue();
    }

    public boolean asBool() {
        if (!value.isBoolean()) {
            failType("boolean");
        }
        return value.booleanValue();
    }

    public List<String> asStringList() {
        if (!value.isArray()) {
            failType("array of strings");
        }
        final List<String> out = new ArrayList<>();
        for (JsonField element : elements()) {
            out.add(element.asString());
        }
        return out;
    }

    public List<String> asNonEmptyStringList() {
        if (!value.isArray()) {
            failType("array of strings");
        }
        if (value.isEmpty()) {
            fail("must contain at least one string");
        }
        final List<String> out = new ArrayList<>();
        for (JsonField element : elements()) {
            out.add(element.asNonEmptyString());
        }
        return out;
    }

    // ---------------------------------------------------------------- optional members

    public String stringOr(String key, String fallback) {
        return find(key).map(JsonField::asString).orElse(fallback);
    }

    public boolean boolOr(String key, boolean fallback) {
        return find(key).map(JsonField::asBool).orElse(fallback);
    }

    /** A missing key gives an empty list. */
    public List<String> stringListOr(String key) {
        return find(key).map(JsonField::asStringList).orElse(List.of());
    }

    public void fail(String problem) {
        throw new JsonFieldError(path, problem);
    }

    public static String typeName(JsonNode value) {
        return Json.typeName(value);
    }

    private void failType(String expected) {
        fail("expected " + expected + ", got " + typeName(value));
    }

    private String childPath(String key) {
        if (isPlainKey(key)) {
            return path.isEmpty() ? key : path + "." + key;
        }
        return path + "[\"" + key + "\"]";
    }

    private String indexPath(int index) {
        return path + "[" + index + "]";
    }

    private static boolean isPlainKey(String key) {
        if (key.isEmpty()) {
            return false;
        }
        for (int i = 0; i < key.length(); i++) {
            final char c = key.charAt(i);
            if (!TextUtil.isAlnum(c) && c != '_') {
                return false;
            }
        }
        return true;
    }
}
