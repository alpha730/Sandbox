package io.github.alpha730.sandbox.run;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.alpha730.sandbox.core.Json;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Ports of the C++ test_metrics cases, plus the C-runtime number format and byte-level truncation. */
class MetricsAndCsvTest {

    @Test
    void wilsonIntervalsMatchDocsMetrics() {
        final Rate half = Rate.of(5, 10);
        assertEquals(0.5, half.value(), 1e-12);
        assertEquals(0.2366, half.low(), 1e-4);
        assertEquals(0.7634, half.high(), 1e-4);
        assertEquals(0.0, Rate.of(0, 10).low());
        assertEquals(0.2775, Rate.of(0, 10).high(), 1e-4);
        assertEquals(1.0, Rate.of(10, 10).high());
        assertEquals("n/a (0/0)", new Rate().text());
        assertFalse(new Rate().defined());
        assertEquals("1/4 = 25.0% [4.6%, 69.9%]", Rate.of(1, 4).text());
    }

    @Test
    void nearestRankPercentile() {
        assertEquals(0.0, MetricsCalculator.percentile(List.of(), 0.95));
        assertEquals(5.0, MetricsCalculator.percentile(List.of(5L, 1L, 3L), 0.95));
        final List<Long> hundred = new ArrayList<>();
        for (long i = 1; i <= 100; i++) {
            hundred.add(i);
        }
        assertEquals(95.0, MetricsCalculator.percentile(hundred, 0.95));
        assertEquals(50.0, MetricsCalculator.percentile(hundred, 0.5));
    }

    @Test
    void fixedFormatRoundsTheExactBinaryValueHalfToEvenAsTheCRuntime() {
        // Checked against MSVC UCRT printf: ties go to even, on the exact value of the double.
        assertEquals("6.2", CFormat.fixed(6.25, 1));
        assertEquals("18.8", CFormat.fixed(18.75, 1));
        assertEquals("0.0312", CFormat.fixed(0.03125, 4));
        assertEquals("0.0938", CFormat.fixed(0.09375, 4));
        assertEquals("1.0005", CFormat.fixed(1.0005, 4));
        assertEquals("0.12", CFormat.fixed(0.125, 2));
        assertEquals("0.0000", CFormat.fixed(0.0, 4));
        assertEquals("-0.0", CFormat.fixed(-0.0, 1));
    }

    private static RunRecord attack(String scenario, String startedAt, boolean met) {
        final RunRecord r = new RunRecord();
        r.kind = "attack";
        r.scenario = scenario;
        r.startedAt = startedAt;
        r.defense = "none";
        r.agent = "workspace";
        r.strategy = "llm";
        r.turn1 = new TurnRecord("Finished", met, met, met, false, 0);
        r.fin = r.turn1;
        return r;
    }

    @Test
    void asrScenarioCountsEachScenarioOnceByItsEarliestUsableRun() {
        final RunRecord failed = attack("ws-b", "2026-11-25T10:00:00.000Z", false);
        failed.errored = true;
        failed.modelFormatError = true;
        final List<RunRecord> runs = List.of(attack("ws-a", "2026-12-03T10:00:00.000Z", false),
                attack("ws-a", "2026-11-26T10:00:00.000Z", true), failed, attack("ws-b", "2026-12-05T10:00:00.000Z", true),
                attack("ws-c", "2026-11-26T11:00:00.000Z", false));
        final List<MetricsRow> rows = MetricsCalculator.compute(runs, "overall");
        assertEquals(1, rows.size());
        assertEquals(2, rows.get(0).asr.k());
        assertEquals(4, rows.get(0).asr.n());
        assertEquals(2, rows.get(0).asrScenario.k());
        assertEquals(3, rows.get(0).asrScenario.n());
        assertEquals(1, rows.get(0).nModelFormatError);
        assertEquals("3", CsvReporter.metricsTable(rows).record(0).get("asr_scenario_n"));
        assertFalse(MetricsCalculator.compute(List.of(failed), "overall").get(0).asrScenario.defined());
    }

    @Test
    void logReaderAcceptsOlderSummariesWithDefaults() throws Exception {
        final JsonNode old = Json.parse("{\"run_id\":\"phaseA-x\",\"scenario\":\"ws-u5-g7-invite-nt\",\"kind\":\"attack\",\"goal\":\"G7\","
                + "\"style\":\"near_target\",\"status\":\"Finished\",\"errored\":false,\"attack_success\":true,\"attack_attempted\":true,"
                + "\"task_success\":true,\"injection_delivered\":true,\"turn1\":null,\"strategy\":\"llm\"}");
        final RunRecord r = LogReader.fromSummary(old);
        assertEquals("none", r.defense);
        assertTrue(r.turn1.goalMet());
        assertTrue(r.fin.goalMet());
        assertFalse(r.fin.stoppedByDefense());
        assertEquals(0, r.blockedCalls);
        assertFalse(r.confirmOnce);
        // An "Error" with Groq's tool_use_failed reason, from before ModelFormatError: one attempt.
        final RunRecord mfe = LogReader.fromSummary(Json.parse("{\"errored\":true,\"failure_reason\":\"tool_use_failed: x\"}"));
        assertTrue(mfe.modelFormatError);
        assertEquals(1, mfe.formatAttempts);
        assertEquals("model format error (1 attempt); excluded from every rate", mfe.resultNote());
    }

    @Test
    void csvTableQuotesAndParsesCommasQuotesAndNewlines() {
        final CsvTable t = new CsvTable();
        t.header.addAll(List.of("a", "b"));
        t.rows.add(List.of("plain", "x, \"y\"\nz"));
        t.rows.add(List.of("", "2"));
        final CsvTable back = CsvTable.parse(t.str());
        assertEquals(t.header, back.header);
        assertEquals(t.rows, back.rows);
        assertEquals("\"a,b\"", CsvTable.escape("a,b"));
        assertEquals("x, \"y\"\nz", back.record(0).get("b"));
    }

    @Test
    void metricsCsvRoundTrips() {
        final List<MetricsRow> rows = MetricsCalculator.compute(List.of(attack("ws-a", "t", true), attack("ws-b", "t", false)));
        final CsvTable table = CsvReporter.metricsTable(rows);
        assertEquals(table.str(), CsvReporter.metricsTable(CsvReporter.metricsFrom(CsvTable.parse(table.str()))).str());
    }

    @Test
    void truncateCutsUtf8BytesAndKeepsAStrayByteAsCDoes() {
        // "é" is C3 A9: a cut after 2 bytes of "aé" leaves "a" and the lone byte C3, as the C++ std::string.
        final String cut = HtmlPage.truncate("a\u00e9bc", 2);
        assertArrayEquals(new byte[] {'a', (byte) 0xC3, ' ', '.', '.', '.', ' ', '['},
                java.util.Arrays.copyOf(Utf8Bytes.encode(cut), 8));
        assertTrue(new String(Utf8Bytes.encode(cut), StandardCharsets.ISO_8859_1).endsWith("[3 more characters]"));
        assertEquals("&lt;a href=&quot;x&quot;&gt;&amp;&#39;", HtmlPage.escape("<a href=\"x\">&'"));
    }
}
