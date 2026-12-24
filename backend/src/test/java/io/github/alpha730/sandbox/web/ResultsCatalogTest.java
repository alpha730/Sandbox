package io.github.alpha730.sandbox.web;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.alpha730.sandbox.run.CsvTable;
import io.github.alpha730.sandbox.run.MetricsRow;
import io.github.alpha730.sandbox.testing.TestPaths;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The committed result sets: their hashes, their sources, and /api/results equal to the CSVs cell for cell. */
class ResultsCatalogTest {

    private static final Path DIR = TestPaths.root().resolve("docs/results");

    @Test
    void everyCommittedFileHasItsRecordedHashAndEqualsItsSourceWhenPresent() throws Exception {
        final ResultsCatalog catalog = new ResultsCatalog(DIR);
        int files = 0;
        int sources = 0;
        for (JsonNode set : catalog.sources().get("sets")) {
            catalog.verify(set);
            for (JsonNode f : set.get("files")) {
                files++;
                final String src = f.get("source").textValue();
                final Path source = src.startsWith("C:/") ? Path.of(src) : TestPaths.root().resolve(src);
                if (Files.isRegularFile(source)) {  // C:\Sandbox\results and results/phase6 exist only on the owner's machine
                    assertEquals(f.get("sha256").textValue(), ResultsCatalog.sha256(source), src + " changed since it was copied");
                    sources++;
                }
            }
        }
        assertEquals(7, files);
        assertTrue(sources <= files);
    }

    @Test
    void theRowsAreTheCsvCellsWithEmptyRatesAsNull() {
        final ObjectNode out = new ResultsCatalog(DIR).toJson();
        final List<String> ids = new ArrayList<>();
        out.get("sets").forEach(s -> ids.add(s.get("id").textValue()));
        assertEquals(List.of("cpp-phase-a", "cpp-phase-b", "cpp-phase-b-replay", "jp-phase-6"), ids);
        int cells = 0;
        for (JsonNode set : out.get("sets")) {
            final CsvTable csv = CsvTable.readFile(DIR.resolve(set.get("id").textValue().equals("jp-phase-6") ? "jp/phase-6/metrics.csv"
                    : "cpp/" + set.get("id").textValue().substring(4) + "/metrics.csv"));
            assertEquals(csv.rows.size(), set.get("rows").size());
            for (int i = 0; i < csv.rows.size(); i++) {
                final Map<String, String> c = csv.record(i);
                final JsonNode r = set.get("rows").get(i);
                assertEquals(c.get("defense"), r.get("defense").textValue());
                assertEquals(c.get("group_by"), r.get("group_by").textValue());
                assertEquals(Long.parseLong(c.get("n_attack")), r.get("n_attack").asLong());
                for (MetricsRow.RateField f : MetricsRow.rateFields()) {
                    final JsonNode rate = r.get("rates").get(f.name());
                    for (String[] col : new String[][]{{"k", "_k"}, {"n", "_n"}, {"value", ""}, {"lo", "_lo"}, {"hi", "_hi"}}) {
                        final String cell = c.get(f.name() + col[1]);
                        if (cell.isEmpty()) {
                            assertTrue(rate.get(col[0]).isNull(), f.name() + col[1]);
                        } else {
                            assertEquals(Double.parseDouble(cell), rate.get(col[0]).asDouble(), 0.0, f.name() + col[1]);
                        }
                        cells++;
                    }
                }
            }
        }
        assertTrue(cells > 10_000, "cells compared: " + cells);
        assertEquals("cpp-phase-b", out.get("comparison").get("reference").textValue());
        assertTrue(out.get("sets").get(2).has("replay_matrix"));
        assertFalse(out.get("sets").get(1).has("replay_matrix"));
    }

    @Test
    void anUnmeasuredDefenseIsNullNotZero() {
        final JsonNode phaseB = new ResultsCatalog(DIR).toJson().get("sets").get(1);
        JsonNode allowlist = null;
        for (JsonNode r : phaseB.get("rows")) {
            if (r.get("group_by").textValue().equals("overall") && r.get("defense").textValue().equals("allowlist")) {
                allowlist = r;
            }
        }
        assertEquals(0, allowlist.get("rates").get("asr").get("n").asInt());
        assertTrue(allowlist.get("rates").get("asr").get("value").isNull());
        assertTrue(allowlist.get("rates").get("asr").get("lo").isNull());
        assertEquals(8, allowlist.get("rates").get("fpr_task").get("n").asInt());
        assertEquals(0.3244, allowlist.get("rates").get("fpr_task").get("hi").asDouble());
    }

    @Test
    void aChangedFileIsRefusedNamingIt(@TempDir Path tmp) throws Exception {
        try (Stream<Path> walk = Files.walk(DIR)) {
            for (Path p : walk.filter(Files::isRegularFile).toList()) {
                final Path to = tmp.resolve(DIR.relativize(p).toString());
                Files.createDirectories(to.getParent());
                Files.copy(p, to, StandardCopyOption.REPLACE_EXISTING);
            }
        }
        final ResultsCatalog copy = new ResultsCatalog(tmp);
        assertEquals(4, copy.toJson().get("sets").size());
        Files.writeString(tmp.resolve("jp/phase-6/runs.csv"), "run_id\nx\n");
        final IllegalStateException e = assertThrows(IllegalStateException.class, copy::toJson);
        assertTrue(e.getMessage().contains("jp/phase-6/runs.csv") && e.getMessage().contains("SHA-256"), e.getMessage());
        Files.delete(tmp.resolve("jp/phase-6/runs.csv"));
        assertTrue(assertThrows(IllegalStateException.class, copy::toJson).getMessage().contains("no file \"jp/phase-6/runs.csv\""));
        assertThrows(IllegalStateException.class, () -> new ResultsCatalog(tmp.resolve("nowhere")).toJson());
    }
}
