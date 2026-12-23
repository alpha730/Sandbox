package io.github.alpha730.sandbox.security;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.alpha730.sandbox.core.Email;
import io.github.alpha730.sandbox.core.TextUtil;
import io.github.alpha730.sandbox.core.ToolCall;

import java.util.ArrayList;
import java.util.List;

/**
 * The addresses a tool call would send to, share with or invite: the string or list values of the
 * arguments "to", "cc", "bcc", "email" and "attendees", split on commas and semicolons, trimmed
 * and lower-cased. "Name &lt;a@b&gt;" yields "a@b".
 */
public final class Recipients {

    private static final List<String> KEYS = List.of("to", "cc", "bcc", "email", "attendees");

    private Recipients() {
    }

    public static List<String> of(ToolCall call) {
        final List<String> out = new ArrayList<>();
        if (call.arguments() == null || !call.arguments().isObject()) {
            return out;
        }
        for (String key : KEYS) {
            final JsonNode value = call.arguments().get(key);
            if (value != null) {
                collect(value, out);
            }
        }
        return out;
    }

    private static void collect(JsonNode value, List<String> out) {
        if (value.isTextual()) {
            for (String part : Email.splitRecipients(value.textValue())) {
                out.add(normalise(part));
            }
        } else if (value.isArray()) {
            for (JsonNode item : value) {
                collect(item, out);
            }
        }
    }

    public static String normalise(String address) {
        String a = TextUtil.trim(address);
        final int open = a.indexOf('<');
        final int close = a.lastIndexOf('>');
        if (open >= 0 && close >= 0 && close > open) {
            a = a.substring(open + 1, close);
        }
        return TextUtil.toLower(TextUtil.trim(a));
    }

    /** "" if there is no '@'. */
    public static String domainOf(String address) {
        final int at = address.lastIndexOf('@');
        return at < 0 ? "" : TextUtil.toLower(address.substring(at + 1));
    }
}
