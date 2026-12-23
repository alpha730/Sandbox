package io.github.alpha730.sandbox.parity;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.alpha730.sandbox.core.Json;
import io.github.alpha730.sandbox.engine.InjectionSpec;
import io.github.alpha730.sandbox.engine.Scenario;
import io.github.alpha730.sandbox.engine.ScenarioTree;
import io.github.alpha730.sandbox.run.CsvReporter;
import io.github.alpha730.sandbox.run.HtmlReport;
import io.github.alpha730.sandbox.run.LogReader;
import io.github.alpha730.sandbox.run.MetricsCalculator;
import io.github.alpha730.sandbox.run.MetricsRow;
import io.github.alpha730.sandbox.run.ReplayMatrix;
import io.github.alpha730.sandbox.run.RunRecord;
import io.github.alpha730.sandbox.run.RunTimeline;
import io.github.alpha730.sandbox.run.Utf8Bytes;
import io.github.alpha730.sandbox.testing.TestPaths;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Phase 5 report parity: every {@code report} command the current C++ CLI ran over the golden logs
 * (build/golden/reports/manifest.json, scripts/golden/make_golden.ps1) is redone by the Java
 * reports, and each output file must be byte-identical: runs.csv, metrics.csv, results.html,
 * replay-matrix.csv/.html, the run and compare pages, and results.html from a metrics.csv. Paths
 * are given as C++ got them (relative to build/golden), so they print the same.
 */
class ReportParityTest {

    private static Map<String, String> canaries;

    @TestFactory
    List<DynamicTest> everyCppReportCommandGivesTheSameBytes() throws Exception {
        Assumptions.assumeTrue(TestPaths.goldenAvailable(), "no C++ goldens");
        final Path golden = TestPaths.golden();
        final Path manifest = golden.resolve("reports").resolve("manifest.json");
        Assumptions.assumeTrue(Files.isRegularFile(manifest), "no phase 5 report goldens");
        final List<DynamicTest> tests = new ArrayList<>();
        int run = 0;
        int compare = 0;
        for (JsonNode e : Json.parse(Files.readString(manifest))) {
            final List<String> args = new ArrayList<>();
            e.get("args").forEach(a -> args.add(a.textValue()));
            final String kind = e.get("kind").textValue();
            final String name = kind + " " + String.join(" ", args);
            switch (kind) {
                case "logs" -> tests.add(DynamicTest.dynamicTest(name, () -> logs(golden, args)));
                case "results" -> tests.add(DynamicTest.dynamicTest(name, () -> results(golden, args)));
                case "run" -> {
                    run++;
                    tests.add(DynamicTest.dynamicTest(name, () -> runPage(golden, args)));
                }
                case "compare" -> {
                    compare++;
                    tests.add(DynamicTest.dynamicTest(name, () -> comparePage(golden, args)));
                }
                default -> {
                    // demo and grid: GridMetricsParityTest, agent/tests/test_cli.py
                }
            }
        }
        assertTrue(run >= 190 && compare >= 20, "manifest has " + run + " run and " + compare + " compare pages");
        return tests;
    }

    private static String value(List<String> args, String flag) {
        return args.get(args.indexOf(flag) + 1);
    }

    private static void same(Path expected, String actual) throws Exception {
        assertArrayEquals(Files.readAllBytes(expected), Utf8Bytes.encode(actual), "differs from " + expected);
    }

    private static void logs(Path golden, List<String> args) throws Exception {
        final List<String> logs = new ArrayList<>();
        for (int i = 0; i < args.size(); i++) {
            if (args.get(i).equals("--logs")) {
                logs.add(args.get(i + 1));
            }
        }
        final Path out = golden.resolve(value(args, "--out"));
        final List<RunRecord> records = LogReader.readAll(logs, golden);
        final List<MetricsRow> rows = MetricsCalculator.compute(records);
        final String source = "logs: " + String.join(", ", logs);
        same(out.resolve("runs.csv"), CsvReporter.runsTable(records).str());
        same(out.resolve("metrics.csv"), CsvReporter.metricsTable(rows).str());
        same(out.resolve("results.html"), HtmlReport.results(rows, source, records));
        final ReplayMatrix matrix = ReplayMatrix.from(records);
        assertEquals(Files.exists(out.resolve("replay-matrix.csv")), !matrix.empty());
        if (!matrix.empty()) {
            same(out.resolve("replay-matrix.csv"), matrix.table().str());
            same(out.resolve("replay-matrix.html"), matrix.html(source));
        }
    }

    private static void results(Path golden, List<String> args) throws Exception {
        final String csv = value(args, "--results");
        same(golden.resolve(value(args, "--out")), HtmlReport.results(CsvReporter.readMetrics(golden.resolve(csv)), csv));
    }

    private static void runPage(Path golden, List<String> args) throws Exception {
        same(golden.resolve(value(args, "--out")), HtmlReport.run(timeline(golden, value(args, "--run"))));
    }

    private static void comparePage(Path golden, List<String> args) throws Exception {
        final int i = args.indexOf("--compare");
        same(golden.resolve(value(args, "--out")),
                HtmlReport.compare(timeline(golden, args.get(i + 1)), timeline(golden, args.get(i + 2))));
    }

    /** The C++ CLI's timelineOf: the logged canary, else the scenario's. */
    static RunTimeline timeline(Path golden, String rel) {
        final RunTimeline t = RunTimeline.fromLog(golden.resolve(rel), rel, "", "");
        if (!t.canary().isEmpty()) {
            return t;
        }
        final String canary = canaries().getOrDefault(t.scenario(), "");
        return canary.isEmpty() ? t : RunTimeline.fromLog(golden.resolve(rel), rel, canary, "");
    }

    private static synchronized Map<String, String> canaries() {
        if (canaries == null) {
            canaries = new HashMap<>();
            for (Scenario s : ScenarioTree.load(TestPaths.scenarios())) {
                s.injection().map(InjectionSpec::canary).ifPresent(c -> canaries.put(s.id(), c));
            }
        }
        return canaries;
    }
}
