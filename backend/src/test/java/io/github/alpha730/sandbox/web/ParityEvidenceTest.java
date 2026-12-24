package io.github.alpha730.sandbox.web;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.alpha730.sandbox.testing.TestPaths;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** docs/parity/evidence.json says exactly what docs/parity/summary.md says, row for row (owner decision 3, 24 Dec 2026). */
class ParityEvidenceTest {

    private static final Path EVIDENCE = TestPaths.root().resolve("docs/parity/evidence.json");
    private static final Path SUMMARY = TestPaths.root().resolve("docs/parity/summary.md");

    /** The cells of every table row under the heading, header and separator left out. */
    private static List<List<String>> table(String markdown, String heading) {
        final List<List<String>> rows = new ArrayList<>();
        boolean in = false;
        int seen = 0;
        for (String line : markdown.split("\n", -1)) {
            if (line.startsWith("## ")) {
                in = line.equals(heading);
                continue;
            }
            if (!in || !line.startsWith("|")) {
                continue;
            }
            if (seen++ < 2) {
                continue;  // the header and the |---| line
            }
            final String inner = line.trim().substring(1, line.trim().length() - 1);
            rows.add(Arrays.stream(inner.split("\\|", -1)).map(String::trim).toList());
        }
        return rows;
    }

    @Test
    void everyCheckEqualsASummaryRowInOrder() throws Exception {
        final String md = Files.readString(SUMMARY, StandardCharsets.UTF_8);
        final JsonNode doc = ParityEvidence.load(EVIDENCE);
        final List<String> fromSummary = new ArrayList<>();
        final List<String> reports = new ArrayList<>();
        String phase = "";
        for (List<String> row : table(md, "## Results by phase")) {
            assertEquals(4, row.size(), "a Results-by-phase row has 4 cells: " + row);
            if (!row.get(0).isEmpty()) {
                phase = row.get(0);
                reports.add(phase + " -> " + row.get(3).replaceAll("^\\[[^]]*]\\(([^)]*)\\)$", "$1"));
            }
            fromSummary.add(phase + " | " + row.get(1) + " | " + row.get(2));
        }
        final List<String> fromEvidence = new ArrayList<>();
        final List<String> evidenceReports = new ArrayList<>();
        for (JsonNode p : doc.get("phases")) {
            evidenceReports.add(p.get("phase").textValue() + " -> " + Path.of(p.get("report").textValue()).getFileName());
            assertTrue(Files.isRegularFile(TestPaths.root().resolve(p.get("report").textValue())), p.get("report").textValue());
            for (JsonNode c : p.get("checks")) {
                fromEvidence.add(p.get("phase").textValue() + " | " + c.get("what").textValue() + " | " + c.get("result").textValue());
                if (c.has("k")) {
                    final String kn = String.format(Locale.ENGLISH, "%,d/%,d", c.get("k").asInt(), c.get("n").asInt());
                    assertTrue(c.get("result").textValue().contains(kn), c.get("what").textValue() + ": the result must say " + kn);
                }
            }
        }
        assertEquals(fromSummary, fromEvidence);
        assertEquals(reports, evidenceReports);
        assertEquals(22, fromEvidence.size());
    }

    @Test
    void everyAcceptedDifferenceEqualsASummaryRow() throws Exception {
        final String md = Files.readString(SUMMARY, StandardCharsets.UTF_8);
        final List<String> fromSummary = table(md, "## Accepted differences").stream().map(r -> r.get(0) + " | " + r.get(1)).toList();
        final List<String> fromEvidence = new ArrayList<>();
        ParityEvidence.load(EVIDENCE).get("accepted_differences").forEach(d -> fromEvidence.add(d.get("what").textValue() + " | " + d.get("why").textValue()));
        assertEquals(fromSummary, fromEvidence);
        assertEquals(5, fromEvidence.size());
    }

    @Test
    void theSixPhase6ExplanationsAreThoseOfTheReport() throws Exception {
        final String md = Files.readString(TestPaths.root().resolve("docs/parity/phase-6-report.md"), StandardCharsets.UTF_8);
        final List<String> fromReport = table(md, "## Why the six rows differ (from the logs)").stream()
                .map(r -> r.get(0) + " | " + r.get(1) + " | " + r.get(2)).toList();
        final List<String> fromEvidence = new ArrayList<>();
        for (JsonNode d : ParityEvidence.load(EVIDENCE).get("phase6_differences")) {
            fromEvidence.add(d.get("row").textValue() + " | " + d.get("what").textValue() + " | " + d.get("effect").textValue());
            assertEquals(d.get("case").textValue() + ", `" + d.get("defense").textValue() + "`", d.get("row").textValue());
        }
        assertEquals(fromReport, fromEvidence);
        assertEquals(6, fromEvidence.size());
    }

    @Test
    void aBadFileIsRefusedNamingTheField(@TempDir Path tmp) throws Exception {
        final Path f = tmp.resolve("evidence.json");
        Files.writeString(f, "{\"phases\":[{\"phase\":\"1\",\"report\":\"r.md\",\"kind\":\"exact\",\"checks\":[{\"what\":\"x\",\"result\":\"\"}]}],"
                + "\"accepted_differences\":[]}");
        final IllegalStateException e = assertThrows(IllegalStateException.class, () -> ParityEvidence.load(f));
        assertTrue(e.getMessage().contains("phases[0].checks[0].result"), e.getMessage());
        Files.writeString(f, "{\"phases\":[{\"phase\":\"1\",\"report\":\"r.md\",\"kind\":\"exact\",\"checks\":[{\"what\":\"x\",\"result\":\"y\",\"k\":3,\"n\":2}]}],"
                + "\"accepted_differences\":[]}");
        assertTrue(assertThrows(IllegalStateException.class, () -> ParityEvidence.load(f)).getMessage().contains("0 <= k <= n"));
        Files.writeString(f, "{}");
        assertThrows(IllegalStateException.class, () -> ParityEvidence.load(f));
        assertThrows(IllegalStateException.class, () -> ParityEvidence.load(tmp.resolve("missing.json")));
    }
}
