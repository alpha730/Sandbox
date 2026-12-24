package io.github.alpha730.sandbox.web;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.alpha730.sandbox.core.Json;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * docs/parity/evidence.json: the rows of docs/parity/summary.md as data, for the Results page
 * (docs/frontend-design.md §3). Read on each request (the file is small), and checked for its shape:
 * every phase has a name, a report and checks, every check a "what" and a "result", and k/n
 * (where given) are whole numbers with k at most n, and every phase 6 explanation has its row,
 * case, defense, what and effect. That it says what summary.md says is a test
 * (ParityEvidenceTest).
 */
public final class ParityEvidence {

    private ParityEvidence() {
    }

    /** Throws IllegalStateException naming the file and the field. */
    public static JsonNode load(Path file) {
        final String name = file.toString().replace('\\', '/');
        final JsonNode doc;
        try {
            doc = Json.parse(new String(Files.readAllBytes(file), StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new IllegalStateException(name + ": cannot read the parity evidence: " + e.getMessage(), e);
        }
        if (!doc.path("phases").isArray() || !doc.path("accepted_differences").isArray()) {
            throw new IllegalStateException(name + ": needs the arrays \"phases\" and \"accepted_differences\"");
        }
        int p = 0;
        for (JsonNode phase : doc.get("phases")) {
            final String at = name + ": phases[" + p++ + "]";
            text(phase, "phase", at);
            text(phase, "report", at);
            text(phase, "kind", at);
            if (!phase.path("checks").isArray() || phase.get("checks").isEmpty()) {
                throw new IllegalStateException(at + ".checks: must be a non-empty array");
            }
            int c = 0;
            for (JsonNode check : phase.get("checks")) {
                final String cat = at + ".checks[" + c++ + "]";
                text(check, "what", cat);
                text(check, "result", cat);
                if (check.has("k") || check.has("n")) {
                    if (!check.path("k").canConvertToInt() || !check.path("k").isIntegralNumber() || !check.path("n").isIntegralNumber()
                            || check.get("k").asInt() < 0 || check.get("k").asInt() > check.get("n").asInt()) {
                        throw new IllegalStateException(cat + ": k and n must be whole numbers with 0 <= k <= n");
                    }
                }
            }
        }
        int d = 0;
        for (JsonNode diff : doc.get("accepted_differences")) {
            final String at = name + ": accepted_differences[" + d++ + "]";
            text(diff, "what", at);
            text(diff, "why", at);
        }
        int r = 0;
        for (JsonNode row : doc.path("phase6_differences")) {
            final String at = name + ": phase6_differences[" + r++ + "]";
            for (String f : new String[]{"row", "case", "defense", "what", "effect"}) {
                text(row, f, at);
            }
        }
        return doc;
    }

    private static void text(JsonNode node, String field, String at) {
        if (!node.path(field).isTextual() || node.get(field).textValue().isEmpty()) {
            throw new IllegalStateException(at + "." + field + ": must be a non-empty string");
        }
    }
}
