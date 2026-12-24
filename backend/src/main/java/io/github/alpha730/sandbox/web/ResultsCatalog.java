package io.github.alpha730.sandbox.web;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.alpha730.sandbox.core.Json;
import io.github.alpha730.sandbox.core.ProjectPaths;
import io.github.alpha730.sandbox.run.CsvTable;
import io.github.alpha730.sandbox.run.MetricsRow;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The committed result sets (docs/results/sources.json and its CSVs; docs/frontend-design.md §3):
 * {@code GET /api/results} and the two runs.csv tables of the C++ vs Java + Python comparison.
 * Every file must still have the SHA-256 that sources.json records, so the page shows exactly the
 * reports that were copied. Numbers are the CSV's own: a rate's value and Wilson bounds as written,
 * {@code null} where the CSV leaves them empty (n = 0, "not measured"); nothing is recomputed.
 * Read on each request (176 KB); every problem is an IllegalStateException naming the file.
 */
public final class ResultsCatalog {

    private static final List<String> TEXT_COLUMNS = List.of("group_by", "group", "defense", "agent", "strategy", "model");
    private static final List<String> COUNT_COLUMNS = List.of("n_attack", "n_benign", "n_errored", "n_model_format_error",
            "n_confirm_attack", "n_confirm_benign", "n_positive_control", "defense_checks");
    private static final List<String> DECIMAL_COLUMNS = List.of("overhead_mean_us", "overhead_p95_us");

    private final Path dir;

    /** {@code dir}: the folder of sources.json (docs/results). */
    public ResultsCatalog(Path dir) {
        this.dir = dir;
    }

    public Path dir() {
        return dir;
    }

    public JsonNode sources() {
        final Path file = dir.resolve("sources.json");
        final JsonNode doc;
        try {
            doc = Json.parse(new String(Files.readAllBytes(file), StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new IllegalStateException(display(file) + ": cannot read the result sets: " + e.getMessage(), e);
        }
        if (!doc.path("sets").isArray()) {
            throw new IllegalStateException(display(file) + ": needs an array \"sets\"");
        }
        return doc;
    }

    /** The whole response of {@code GET /api/results}. */
    public ObjectNode toJson() {
        final JsonNode doc = sources();
        final ArrayNode sets = Json.array();
        for (JsonNode set : doc.get("sets")) {
            verify(set);
            final ObjectNode s = Json.object();
            for (String f : List.of("id", "label", "origin", "mode", "phase", "model", "note")) {
                s.put(f, set.path(f).asText(""));
            }
            s.set("rows", metricsRows(table(set, "metrics").orElseThrow(() -> new IllegalStateException(
                    display(dir.resolve("sources.json")) + ": set " + set.path("id").asText("") + " has no \"metrics\""))));
            final Optional<CsvTable> matrix = table(set, "replay_matrix");
            matrix.ifPresent(m -> s.set("replay_matrix", textRows(m)));
            sets.add(s);
        }
        final ObjectNode out = Json.object();
        out.set("sets", sets);
        out.set("comparison", doc.path("comparison").isObject() ? Json.copy(doc.get("comparison")) : Json.object());
        return out;
    }

    /** The runs.csv of a set (after checking its files). */
    public Optional<CsvTable> runs(String setId) {
        for (JsonNode set : sources().get("sets")) {
            if (set.path("id").asText("").equals(setId)) {
                verify(set);
                return table(set, "runs");
            }
        }
        return Optional.empty();
    }

    /** The "comparison" block: reference, candidate, report. */
    public JsonNode comparisonSpec() {
        final JsonNode c = sources().path("comparison");
        if (!c.path("reference").isTextual() || !c.path("candidate").isTextual()) {
            throw new IllegalStateException(display(dir.resolve("sources.json")) + ": \"comparison\" needs \"reference\" and \"candidate\"");
        }
        return c;
    }

    /** Every listed file exists, lies in the folder and has its recorded SHA-256. */
    void verify(JsonNode set) {
        if (!set.path("files").isArray()) {
            throw new IllegalStateException(display(dir.resolve("sources.json")) + ": set " + set.path("id").asText("") + " has no \"files\"");
        }
        for (JsonNode f : set.get("files")) {
            final Path file = file(f.path("path").asText(""));
            final String want = f.path("sha256").asText("");
            final String have = sha256(file);
            if (!have.equals(want)) {
                throw new IllegalStateException(display(file) + ": SHA-256 " + have + ", but sources.json records " + want
                        + " (copy the file again from " + f.path("source").asText("its source") + " and update sources.json)");
            }
        }
    }

    private Optional<CsvTable> table(JsonNode set, String field) {
        if (!set.path(field).isTextual()) {
            return Optional.empty();
        }
        return Optional.of(CsvTable.readFile(file(set.get(field).textValue())));
    }

    private Path file(String relative) {
        final Path p = dir.resolve(relative).normalize();
        if (relative.isEmpty() || !ProjectPaths.isInside(dir, p) || !Files.isRegularFile(p)) {
            throw new IllegalStateException(display(dir.resolve("sources.json")) + ": no file \"" + relative + "\" in " + display(dir));
        }
        return p;
    }

    static ArrayNode metricsRows(CsvTable t) {
        final ArrayNode rows = Json.array();
        for (int i = 0; i < t.rows.size(); i++) {
            final Map<String, String> c = t.record(i);
            final ObjectNode r = Json.object();
            for (String col : TEXT_COLUMNS) {
                r.put(col, c.getOrDefault(col, ""));
            }
            for (String col : COUNT_COLUMNS) {
                putNumber(r, col, c.get(col), true);
            }
            for (String col : DECIMAL_COLUMNS) {
                putNumber(r, col, c.get(col), false);
            }
            final ObjectNode rates = Json.object();
            for (MetricsRow.RateField f : MetricsRow.rateFields()) {
                final String name = f.name();
                if (!t.header.contains(name + "_n")) {
                    continue;  // an older report without this rate
                }
                final ObjectNode rate = Json.object();
                putNumber(rate, "k", c.get(name + "_k"), true);
                putNumber(rate, "n", c.get(name + "_n"), true);
                putNumber(rate, "value", c.get(name), false);
                putNumber(rate, "lo", c.get(name + "_lo"), false);
                putNumber(rate, "hi", c.get(name + "_hi"), false);
                rates.set(name, rate);
            }
            r.set("rates", rates);
            rows.add(r);
        }
        return rows;
    }

    static ArrayNode textRows(CsvTable t) {
        final ArrayNode rows = Json.array();
        for (int i = 0; i < t.rows.size(); i++) {
            final ObjectNode r = Json.object();
            t.record(i).forEach(r::put);
            rows.add(r);
        }
        return rows;
    }

    /** The cell as a number; null if empty; an IllegalStateException if it is not one. */
    private static void putNumber(ObjectNode node, String field, String cell, boolean whole) {
        if (cell == null || cell.isEmpty()) {
            node.putNull(field);
            return;
        }
        try {
            if (whole) {
                node.put(field, Long.parseLong(cell));
            } else {
                node.put(field, Double.parseDouble(cell));
            }
        } catch (NumberFormatException e) {
            throw new IllegalStateException("column " + field + ": \"" + cell + "\" is not a number");
        }
    }

    static String sha256(Path file) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(file)));
        } catch (IOException e) {
            throw new IllegalStateException(display(file) + ": cannot read: " + e.getMessage(), e);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String display(Path p) {
        return p.toString().replace('\\', '/');
    }
}
