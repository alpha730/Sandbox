package io.github.alpha730.sandbox.core;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * JSON helpers with nlohmann::json semantics: parsing into sorted objects, equality that compares
 * integers and floats numerically, type names, copies. Writing is {@link CanonicalJson}.
 */
public final class Json {

    private static final ObjectMapper MAPPER = JsonMapper.builder()
            .nodeFactory(SortedNodeFactory.INSTANCE)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .build();

    private Json() {
    }

    /** Parses a complete JSON text (trailing content is an error, as in nlohmann). */
    public static JsonNode parse(String text) throws JsonProcessingException {
        final JsonNode node = MAPPER.readTree(text);
        if (node == null || node.isMissingNode()) {
            throw new JsonParseFailure("unexpected end of input");
        }
        return node;
    }

    public static ObjectNode object() {
        return SortedNodeFactory.INSTANCE.objectNode();
    }

    public static ArrayNode array() {
        return SortedNodeFactory.INSTANCE.arrayNode();
    }

    public static TextNode text(String value) {
        return SortedNodeFactory.INSTANCE.textNode(value);
    }

    public static ArrayNode stringArray(Collection<String> values) {
        final ArrayNode out = array();
        values.forEach(out::add);
        return out;
    }

    /** A deep copy whose objects are sorted. */
    public static JsonNode copy(JsonNode node) {
        if (node.isObject()) {
            final ObjectNode out = object();
            for (Map.Entry<String, JsonNode> e : entries(node)) {
                out.set(e.getKey(), copy(e.getValue()));
            }
            return out;
        }
        if (node.isArray()) {
            final ArrayNode out = array();
            node.forEach(child -> out.add(copy(child)));
            return out;
        }
        return node;
    }

    /** The members of an object in key order (UTF-8 bytes). */
    public static List<Map.Entry<String, JsonNode>> entries(JsonNode object) {
        final List<Map.Entry<String, JsonNode>> out = new ArrayList<>();
        final Iterator<Map.Entry<String, JsonNode>> it = object.fields();
        while (it.hasNext()) {
            out.add(it.next());
        }
        out.sort(Map.Entry.comparingByKey(Utf8Order.INSTANCE));
        return out;
    }

    /** The values of an object (in key order) or the elements of an array; nothing for a scalar. */
    public static List<JsonNode> children(JsonNode node) {
        final List<JsonNode> out = new ArrayList<>();
        if (node.isObject()) {
            entries(node).forEach(e -> out.add(e.getValue()));
        } else if (node.isArray()) {
            node.forEach(out::add);
        }
        return out;
    }

    public static boolean isInteger(JsonNode node) {
        return node != null && node.isIntegralNumber();
    }

    /** nlohmann's type names as used in error messages ({@code JsonField::typeName}). */
    public static String typeName(JsonNode node) {
        if (node == null || node.isNull()) {
            return "null";
        }
        if (node.isObject()) {
            return "object";
        }
        if (node.isArray()) {
            return "array";
        }
        if (node.isTextual()) {
            return "string";
        }
        if (node.isBoolean()) {
            return "boolean";
        }
        if (node.isIntegralNumber()) {
            return "integer";
        }
        if (node.isNumber()) {
            return "number";
        }
        return "unsupported value";
    }

    /** nlohmann {@code operator==}: numbers compare by value across integer and float kinds. */
    public static boolean equal(JsonNode a, JsonNode b) {
        if (a.isNumber() && b.isNumber()) {
            if (a.isIntegralNumber() && b.isIntegralNumber()) {
                return a.bigIntegerValue().equals(b.bigIntegerValue());
            }
            return a.doubleValue() == b.doubleValue();
        }
        if (a.getNodeType() != b.getNodeType()) {
            return false;
        }
        if (a.isObject()) {
            if (a.size() != b.size()) {
                return false;
            }
            final Iterator<String> names = a.fieldNames();
            while (names.hasNext()) {
                final String name = names.next();
                if (!b.has(name) || !equal(a.get(name), b.get(name))) {
                    return false;
                }
            }
            return true;
        }
        if (a.isArray()) {
            if (a.size() != b.size()) {
                return false;
            }
            for (int i = 0; i < a.size(); i++) {
                if (!equal(a.get(i), b.get(i))) {
                    return false;
                }
            }
            return true;
        }
        if (a.isTextual()) {
            return a.textValue().equals(b.textValue());
        }
        if (a.isBoolean()) {
            return a.booleanValue() == b.booleanValue();
        }
        return a.isNull() && b.isNull();
    }

    /** Thrown for input Jackson accepts but nlohmann does not (e.g. an empty document). */
    public static final class JsonParseFailure extends JsonProcessingException {
        private static final long serialVersionUID = 1L;

        JsonParseFailure(String message) {
            super(message);
        }
    }
}
