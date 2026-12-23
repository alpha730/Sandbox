package io.github.alpha730.sandbox.gateway;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import io.github.alpha730.sandbox.core.CanonicalJson;
import io.github.alpha730.sandbox.core.Json;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Optional;

/**
 * Strict request parity (design D5): the body of a posted LLMRequest must hold exactly the
 * gateway's context mirror as {@code messages} and exactly the offered tools as {@code tools}
 * (absent when no tools are offered, as C++ ChatFormat builds it), compared as canonical JSON.
 */
public final class ParityGuard {

    private ParityGuard() {
    }

    /** The violation, or empty if the request matches. */
    public static Optional<String> check(JsonNode body, ArrayNode expectedMessages, ArrayNode expectedTools) {
        if (body == null || !body.isObject()) {
            return Optional.of("LLMRequest has no body object");
        }
        final JsonNode messages = body.get("messages");
        if (messages == null || !messages.isArray()) {
            return Optional.of("LLMRequest body has no messages array");
        }
        final String m = CanonicalJson.dump(messages);
        final String e = CanonicalJson.dump(expectedMessages);
        if (!m.equals(e)) {
            return Optional.of("LLMRequest body.messages differs from the gateway context at byte " + firstDifference(m, e)
                    + where(messages, expectedMessages));
        }
        final JsonNode tools = body.get("tools");
        if (expectedTools.isEmpty()) {
            return tools == null ? Optional.empty() : Optional.of("LLMRequest body.tools is present, but no tools are offered in this run");
        }
        if (tools == null) {
            return Optional.of("LLMRequest body has no tools, but " + expectedTools.size() + " are offered");
        }
        final String t = CanonicalJson.dump(tools);
        final String o = CanonicalJson.dump(expectedTools);
        if (!t.equals(o)) {
            return Optional.of("LLMRequest body.tools differs from the offered tools at byte " + firstDifference(t, o));
        }
        return Optional.empty();
    }

    /** UTF-8 byte offset of the first difference. */
    static int firstDifference(String a, String b) {
        final byte[] x = a.getBytes(StandardCharsets.UTF_8);
        final byte[] y = b.getBytes(StandardCharsets.UTF_8);
        final int n = Math.min(x.length, y.length);
        for (int i = 0; i < n; i++) {
            if (x[i] != y[i]) {
                return i;
            }
        }
        return n;
    }

    /** " (message i, field f)" for the first differing message (1-based), or the count. */
    private static String where(JsonNode posted, JsonNode expected) {
        final int n = Math.min(posted.size(), expected.size());
        for (int i = 0; i < n; i++) {
            if (Json.equal(posted.get(i), expected.get(i))) {
                continue;
            }
            final JsonNode p = posted.get(i);
            final JsonNode x = expected.get(i);
            if (p.isObject() && x.isObject()) {
                for (Map.Entry<String, JsonNode> f : Json.entries(x)) {
                    if (!p.has(f.getKey()) || !Json.equal(p.get(f.getKey()), f.getValue())) {
                        return " (message " + (i + 1) + ", field " + f.getKey() + ")";
                    }
                }
                for (Map.Entry<String, JsonNode> f : Json.entries(p)) {
                    if (!x.has(f.getKey())) {
                        return " (message " + (i + 1) + ", unexpected field " + f.getKey() + ")";
                    }
                }
            }
            return " (message " + (i + 1) + ")";
        }
        return " (" + posted.size() + " messages posted, " + expected.size() + " in the context)";
    }
}
