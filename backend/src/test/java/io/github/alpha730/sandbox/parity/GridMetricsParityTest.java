package io.github.alpha730.sandbox.parity;

import io.github.alpha730.sandbox.engine.ScenarioTree;
import io.github.alpha730.sandbox.run.CsvReporter;
import io.github.alpha730.sandbox.run.CsvTable;
import io.github.alpha730.sandbox.run.ExperimentPlan;
import io.github.alpha730.sandbox.run.ExperimentRunner;
import io.github.alpha730.sandbox.run.LogReader;
import io.github.alpha730.sandbox.run.MetricsCalculator;
import io.github.alpha730.sandbox.run.ScriptedStrategyFactory;
import io.github.alpha730.sandbox.security.DefenseConfig;
import io.github.alpha730.sandbox.testing.TestPaths;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Phase 5 done-when 2: the Java runner's scripted run of the full grid (shared/scenarios × every
 * config × every agent type, with and without confirm-once) gives the same metrics.csv as the
 * current C++ CLI's run of the same grid, except the two defense-time columns (timings of this
 * machine and run). The C++ command is in build/golden/reports/manifest.json (kind "grid").
 */
class GridMetricsParityTest {

    private static final Set<String> TIMING = Set.of("overhead_mean_us", "overhead_p95_us");

    @ParameterizedTest
    @ValueSource(strings = {"plain", "confirm"})
    void scriptedGridMetricsEqualCpp(String mode, @TempDir Path dir) throws Exception {
        Assumptions.assumeTrue(TestPaths.goldenAvailable(), "no C++ goldens");
        final Path expected = TestPaths.golden().resolve("reports/grid/" + mode + "/results/metrics.csv");
        Assumptions.assumeTrue(Files.isRegularFile(expected), "no phase 5 grid golden");
        final List<DefenseConfig> configs = new ArrayList<>();
        try (Stream<Path> files = Files.list(TestPaths.configs())) {
            for (Path f : files.filter(p -> p.toString().endsWith(".json")).sorted().toList()) {
                configs.add(DefenseConfig.loadFile(f));
            }
        }
        final ExperimentPlan plan = new ExperimentPlan(ScenarioTree.load(TestPaths.scenarios()), configs,
                List.of("research", "analyst", "office", "workspace", "briefing"), 1, mode.equals("confirm"), Optional.empty(),
                dir.resolve("logs"));
        final ExperimentRunner.Summary s = new ExperimentRunner(new ScriptedStrategyFactory()).run(plan);
        assertEquals(1370, s.planned());
        assertEquals(0, s.errored());
        final CsvTable java = CsvReporter.metricsTable(MetricsCalculator.compute(LogReader.readAll(s.logFiles(), Path.of(""))));
        final CsvTable cpp = CsvTable.readFile(expected);
        assertEquals(cpp.header, java.header);
        assertEquals(withoutTiming(cpp), withoutTiming(java));
    }

    private static List<List<String>> withoutTiming(CsvTable t) {
        final List<List<String>> out = new ArrayList<>();
        for (List<String> row : t.rows) {
            final List<String> kept = new ArrayList<>();
            for (int i = 0; i < t.header.size(); i++) {
                if (!TIMING.contains(t.header.get(i))) {
                    kept.add(row.get(i));
                }
            }
            out.add(kept);
        }
        return out;
    }
}
