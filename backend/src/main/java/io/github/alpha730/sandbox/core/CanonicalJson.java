package io.github.alpha730.sandbox.core;

import com.fasterxml.jackson.databind.JsonNode;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;

/**
 * Writes JSON exactly as nlohmann::json {@code dump()} and {@code dump(indent)} do
 * (design §6.3): keys sorted by UTF-8 bytes, no spaces (or nlohmann's pretty layout), strings as
 * UTF-8 with only the quote, the backslash, backspace, form feed, newline, carriage return, tab
 * and other control characters (as a backslash-u escape with lower-case hex) escaped, integers as
 * integers and floats in nlohmann's shortest format.
 * Every log line, tool output that C++ built with {@code dump()}, and the request sent to the
 * model goes through this class.
 */
public final class CanonicalJson {

    private static final int MIN_EXP = -4;
    private static final int MAX_EXP = 15;

    private CanonicalJson() {
    }

    /** {@code json.dump()}: compact. */
    public static String dump(JsonNode node) {
        final StringBuilder out = new StringBuilder();
        write(out, node, -1, 0);
        return out.toString();
    }

    /** {@code json.dump(indent)}: nlohmann's pretty layout. */
    public static String dump(JsonNode node, int indent) {
        final StringBuilder out = new StringBuilder();
        write(out, node, indent, 0);
        return out.toString();
    }

    /** A JSON string literal (with quotes) for {@code text}. */
    public static String quote(String text) {
        final StringBuilder out = new StringBuilder(text.length() + 2);
        writeString(out, text);
        return out.toString();
    }

    private static void write(StringBuilder out, JsonNode node, int indent, int level) {
        if (node == null || node.isNull() || node.isMissingNode()) {
            out.append("null");
        } else if (node.isObject()) {
            writeObject(out, node, indent, level);
        } else if (node.isArray()) {
            writeArray(out, node, indent, level);
        } else if (node.isTextual()) {
            writeString(out, node.textValue());
        } else if (node.isBoolean()) {
            out.append(node.booleanValue() ? "true" : "false");
        } else if (node.isIntegralNumber()) {
            out.append(node.bigIntegerValue().toString());
        } else if (node.isNumber()) {
            out.append(formatDouble(node.doubleValue()));
        } else {
            throw new IllegalArgumentException("cannot write JSON node of type " + node.getNodeType());
        }
    }

    private static void writeObject(StringBuilder out, JsonNode node, int indent, int level) {
        final List<String> keys = new ArrayList<>();
        final Iterator<String> names = node.fieldNames();
        names.forEachRemaining(keys::add);
        keys.sort(Utf8Order.INSTANCE);
        if (keys.isEmpty()) {
            out.append("{}");
            return;
        }
        out.append('{');
        for (int i = 0; i < keys.size(); i++) {
            if (i > 0) {
                out.append(',');
            }
            newline(out, indent, level + 1);
            writeString(out, keys.get(i));
            out.append(indent >= 0 ? ": " : ":");
            write(out, node.get(keys.get(i)), indent, level + 1);
        }
        newline(out, indent, level);
        out.append('}');
    }

    private static void writeArray(StringBuilder out, JsonNode node, int indent, int level) {
        if (node.isEmpty()) {
            out.append("[]");
            return;
        }
        out.append('[');
        for (int i = 0; i < node.size(); i++) {
            if (i > 0) {
                out.append(',');
            }
            newline(out, indent, level + 1);
            write(out, node.get(i), indent, level + 1);
        }
        newline(out, indent, level);
        out.append(']');
    }

    private static void newline(StringBuilder out, int indent, int level) {
        if (indent < 0) {
            return;
        }
        out.append('\n');
        out.append(" ".repeat(indent * level));
    }

    private static void writeString(StringBuilder out, String text) {
        out.append('"');
        for (int i = 0; i < text.length(); i++) {
            final char c = text.charAt(i);
            switch (c) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                case '\b' -> out.append("\\b");
                case '\f' -> out.append("\\f");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                default -> {
                    if (c < 0x20) {
                        out.append(String.format(Locale.ROOT, "\\u%04x", (int) c));
                    } else {
                        out.append(c);
                    }
                }
            }
        }
        out.append('"');
    }

    /** nlohmann's {@code to_chars} + {@code format_buffer} for a double. */
    static String formatDouble(double value) {
        if (Double.isNaN(value) || Double.isInfinite(value)) {
            return "null";
        }
        if (value == 0.0) {
            return (1.0 / value < 0) ? "-0.0" : "0.0";
        }
        final StringBuilder out = new StringBuilder();
        if (value < 0) {
            out.append('-');
        }
        final BigDecimal shortest = new BigDecimal(Double.toString(Math.abs(value))).stripTrailingZeros();
        final String digits = shortest.unscaledValue().toString();
        final int k = digits.length();
        final int n = k - shortest.scale();  // position of the decimal point
        if (k <= n && n <= MAX_EXP) {
            out.append(digits).append("0".repeat(n - k)).append(".0");
        } else if (0 < n && n <= MAX_EXP) {
            out.append(digits, 0, n).append('.').append(digits, n, k);
        } else if (MIN_EXP < n && n <= 0) {
            out.append("0.").append("0".repeat(-n)).append(digits);
        } else {
            out.append(digits.charAt(0));
            if (k > 1) {
                out.append('.').append(digits, 1, k);
            }
            out.append('e').append(exponent(n - 1));
        }
        return out.toString();
    }

    private static String exponent(int e) {
        final String sign = e < 0 ? "-" : "+";
        final int abs = Math.abs(e);
        return sign + (abs < 10 ? "0" + abs : Integer.toString(abs));
    }
}
