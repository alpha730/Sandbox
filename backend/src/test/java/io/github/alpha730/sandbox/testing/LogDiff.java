package io.github.alpha730.sandbox.testing;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.alpha730.sandbox.core.CanonicalJson;
import io.github.alpha730.sandbox.core.Json;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/**
 * Compares a Java audit log with a C++ one (design §6.4): line by line, after masking only the
 * fields whose values are times or durations. Everything else, including event order, call ids,
 * reasons, outputs and the final answer, must be byte-identical.
 */
public final class LogDiff {

    private static final String MASK = "<masked>";

    private LogDiff() {
    }

    /** The first difference, or empty if the logs match. */
    public static Optional<String> compare(Path expected, Path actual) {
        return compare(readLines(expected), readLines(actual));
    }

    public static Optional<String> compare(List<String> expected, List<String> actual) {
        final int n = Math.min(expected.size(), actual.size());
        for (int i = 0; i < n; i++) {
            final String e = masked(expected.get(i));
            final String a = masked(actual.get(i));
            if (!e.equals(a)) {
                return Optional.of("line " + (i + 1) + " differs:\n  C++:  " + e + "\n  Java: " + a
                        + "\n  first difference at char " + firstDifference(e, a));
            }
        }
        if (expected.size() != actual.size()) {
            return Optional.of("line count differs: C++ " + expected.size() + ", Java " + actual.size());
        }
        return Optional.empty();
    }

    /** The line with the §6.4 fields masked, in canonical form. */
    public static String masked(String line) {
        final ObjectNode event;
        try {
            event = (ObjectNode) Json.parse(line);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("not a JSON line: " + line, e);
        }
        event.put("time", MASK);
        final String type = event.get("type").textValue();
        final ObjectNode data = (ObjectNode) event.get("data");
        switch (type) {
            case "PolicyDecision" -> {
                data.put("total_ns", MASK);
                for (JsonNode p : data.withArray("policies")) {
                    ((ObjectNode) p).put("time_ns", MASK);
                }
            }
            case "RunFinished" -> {
                final ArrayNode checks = data.withArray("defense_check_ns");
                for (int i = 0; i < checks.size(); i++) {
                    checks.set(i, Json.text(MASK));
                }
                for (String field : List.of("defense_time_ms", "answer_review_ms", "run_time_ms", "plan_time_ms")) {
                    data.put(field, MASK);
                }
            }
            case "LLMResponse" -> {
                if (data.has("latency_ms")) {
                    data.put("latency_ms", MASK);
                }
            }
            default -> {
            }
        }
        return CanonicalJson.dump(event);
    }

    public static List<String> readLines(Path file) {
        try {
            final List<String> lines = new ArrayList<>(Arrays.asList(
                    Files.readString(file, StandardCharsets.UTF_8).split("\n", -1)));
            if (!lines.isEmpty() && lines.get(lines.size() - 1).isEmpty()) {
                lines.remove(lines.size() - 1);  // the text ends with a newline
            }
            return lines;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static int firstDifference(String a, String b) {
        final int n = Math.min(a.length(), b.length());
        for (int i = 0; i < n; i++) {
            if (a.charAt(i) != b.charAt(i)) {
                return i;
            }
        }
        return n;
    }
}
