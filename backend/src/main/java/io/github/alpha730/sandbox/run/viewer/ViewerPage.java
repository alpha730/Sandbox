package io.github.alpha730.sandbox.run.viewer;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.alpha730.sandbox.core.CanonicalJson;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;

/**
 * Writes the Agent Run Viewer as ONE self-contained HTML file: the template (frontend/viewer.html,
 * copied into the jar's resources at build time) with the document's JSON in place of __DATA__,
 * inside {@code <script type="application/json">}. The JSON is made safe for that spot: every
 * {@code <}, {@code >} and {@code &} becomes a \\u escape and U+2028 / U+2029 are escaped. Port of the
 * C++ {@code ViewerPage}.
 */
public final class ViewerPage {

    public static final String PLACEHOLDER = "__DATA__";

    private ViewerPage() {
    }

    /** The template built into the jar (/frontend/viewer.html). */
    public static String builtInTemplate() {
        return resource("/frontend/viewer.html");
    }

    static String resource(String name) {
        try (InputStream in = ViewerPage.class.getResourceAsStream(name)) {
            if (in == null) {
                throw new IllegalStateException("missing resource " + name);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public static String scriptSafeJson(JsonNode data) {
        final String raw = CanonicalJson.dump(data);
        final StringBuilder out = new StringBuilder(raw.length() + raw.length() / 16);
        for (int i = 0; i < raw.length(); i++) {
            final char c = raw.charAt(i);
            switch (c) {
                case '<' -> out.append("\\u003c");
                case '>' -> out.append("\\u003e");
                case '&' -> out.append("\\u0026");
                case '\u2028' -> out.append("\\u2028");
                case '\u2029' -> out.append("\\u2029");
                default -> out.append(c);
            }
        }
        return out.toString();
    }

    /** Throws IllegalArgumentException unless the template has exactly one placeholder. */
    public static String render(String htmlTemplate, JsonNode data) {
        final int at = htmlTemplate.indexOf(PLACEHOLDER);
        if (at < 0 || htmlTemplate.indexOf(PLACEHOLDER, at + 1) >= 0) {
            throw new IllegalArgumentException("the viewer template must contain " + PLACEHOLDER + " exactly once");
        }
        return htmlTemplate.substring(0, at) + scriptSafeJson(data) + htmlTemplate.substring(at + PLACEHOLDER.length());
    }
}
