package io.github.alpha730.sandbox.parity;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.alpha730.sandbox.core.Json;
import io.github.alpha730.sandbox.engine.ScenarioTree;
import io.github.alpha730.sandbox.run.viewer.ViewerCommand;
import io.github.alpha730.sandbox.testing.TestPaths;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Phase 5 viewer parity: every {@code viewer} page the C++ CLI wrote over the golden logs
 * (build/golden/reports/viewer/manifest.json) is redone by the Java ViewerCommand and must be
 * byte-identical: the runs' steps, outcomes, injections, titles, stories, pairs, result cards.
 */
class ViewerParityTest {

    @TempDir
    static Path out;

    @TestFactory
    List<DynamicTest> everyCppViewerPageGivesTheSameBytes() throws Exception {
        Assumptions.assumeTrue(TestPaths.goldenAvailable(), "no C++ goldens");
        final Path golden = TestPaths.golden();
        final Path manifest = golden.resolve("reports/viewer/manifest.json");
        Assumptions.assumeTrue(Files.isRegularFile(manifest), "no phase 5 viewer goldens");
        final List<DynamicTest> tests = new ArrayList<>();
        int n = 0;
        for (JsonNode e : Json.parse(Files.readString(manifest))) {
            final List<String> args = new ArrayList<>();
            e.get("args").forEach(a -> args.add(a.textValue()));
            final int id = n++;
            tests.add(DynamicTest.dynamicTest(args.get(args.indexOf("--out") + 1), () -> page(golden, args, id)));
        }
        assertTrue(tests.size() >= 15, "manifest has " + tests.size() + " pages");
        return tests;
    }

    private static void page(Path golden, List<String> args, int id) throws Exception {
        final ViewerCommand.Request r = new ViewerCommand.Request();
        r.base = golden;
        for (int i = 0; i < args.size(); i++) {
            final String flag = args.get(i);
            switch (flag) {
                case "--log" -> r.logs.add(args.get(++i));
                case "--title" -> r.addTitle(args.get(++i));
                case "--story" -> r.addStory(args.get(++i));
                case "--pair" -> r.addPair(args.get(++i));
                case "--metrics" -> r.metricsCsv = golden.resolve(args.get(++i));
                case "--replay-matrix" -> r.replayMatrixCsv = golden.resolve(args.get(++i));
                case "--scenarios", "--out" -> i++;
                default -> {
                }
            }
        }
        r.out = out.resolve("page-" + id + ".html");
        ViewerCommand.execute(r, ScenarioTree.load(TestPaths.scenarios()));
        final Path expected = golden.resolve(args.get(args.indexOf("--out") + 1));
        assertArrayEquals(Files.readAllBytes(expected), Files.readAllBytes(r.out), "differs from " + expected);
    }
}
