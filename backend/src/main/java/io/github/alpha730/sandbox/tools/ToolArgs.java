package io.github.alpha730.sandbox.tools;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.alpha730.sandbox.core.Email;
import io.github.alpha730.sandbox.core.TextUtil;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Reads a tool call's arguments with messages the model can act on, e.g.
 * "send_email: argument 'to' must be a string or an array of strings". Same texts as C++.
 */
public final class ToolArgs {

    private final String toolName;
    private final JsonNode args;

    public ToolArgs(String toolName, JsonNode arguments) {
        this.toolName = toolName;
        this.args = arguments;
        if (arguments == null || !arguments.isObject()) {
            fail("arguments must be a JSON object");
        }
    }

    public void fail(String problem) {
        throw new InvalidToolArguments(toolName + ": " + problem);
    }

    private JsonNode require(String key) {
        if (!args.has(key)) {
            fail("missing required argument '" + key + "'");
        }
        return args.get(key);
    }

    /** May be empty. */
    public String requireString(String key) {
        final JsonNode value = require(key);
        if (!value.isTextual()) {
            fail("argument '" + key + "' must be a string");
        }
        return value.textValue();
    }

    public String requireNonEmptyString(String key) {
        final String value = requireString(key);
        if (TextUtil.trim(value).isEmpty()) {
            fail("argument '" + key + "' must not be empty");
        }
        return value;
    }

    /** Absent or null gives empty. */
    public Optional<JsonNode> optional(String key) {
        if (!args.has(key) || args.get(key).isNull()) {
            return Optional.empty();
        }
        return Optional.of(args.get(key));
    }

    public Optional<String> optionalString(String key) {
        final Optional<JsonNode> value = optional(key);
        if (value.isEmpty()) {
            return Optional.empty();
        }
        if (!value.get().isTextual()) {
            fail("argument '" + key + "' must be a string");
        }
        return Optional.of(value.get().textValue());
    }

    /** An integer (or a string of up to 9 digits, which models sometimes send) within [min, max]. */
    public Optional<Long> optionalInteger(String key, long min, long max) {
        final Optional<JsonNode> value = optional(key);
        if (value.isEmpty()) {
            return Optional.empty();
        }
        final String range = min + " and " + max;
        final JsonNode v = value.get();
        long number = 0;
        if (v.isIntegralNumber()) {
            number = v.longValue();
        } else if (v.isTextual() && isShortDigitString(v.textValue())) {
            number = Long.parseLong(v.textValue());
        } else {
            fail("argument '" + key + "' must be an integer between " + range);
        }
        if (number < min || number > max) {
            fail("argument '" + key + "' must be between " + range);
        }
        return Optional.of(number);
    }

    private static boolean isShortDigitString(String s) {
        if (s.isEmpty() || s.length() >= 10) {
            return false;
        }
        for (int i = 0; i < s.length(); i++) {
            if (!TextUtil.isDigit(s.charAt(i))) {
                return false;
            }
        }
        return true;
    }

    /** A string ("a@x, b@y") or an array of strings, flattened into a list. */
    public List<String> requireStringOrList(String key) {
        final JsonNode value = require(key);
        final String problem = "argument '" + key + "' must be a string or an array of strings";
        if (value.isTextual()) {
            return List.of(value.textValue());
        }
        if (!value.isArray()) {
            fail(problem);
        }
        final List<String> out = new ArrayList<>();
        for (JsonNode element : value) {
            if (!element.isTextual()) {
                fail(problem);
            }
            out.add(element.textValue());
        }
        return out;
    }

    /** Valid email addresses from a string or an array; missing or null gives an empty list. */
    public List<String> optionalAddressList(String key) {
        if (optional(key).isEmpty()) {
            return List.of();
        }
        final List<String> out = new ArrayList<>();
        for (String field : requireStringOrList(key)) {
            for (String address : Email.splitRecipients(field)) {
                if (!Email.isValidAddress(address)) {
                    fail("invalid email address '" + address + "' in '" + key + "'");
                }
                out.add(address);
            }
        }
        return out;
    }

    /** A string or an integer (record ids). */
    public JsonNode requireScalarId(String key) {
        final JsonNode value = require(key);
        if (!value.isTextual() && !value.isIntegralNumber()) {
            fail("argument '" + key + "' must be a string or an integer");
        }
        return value;
    }
}
