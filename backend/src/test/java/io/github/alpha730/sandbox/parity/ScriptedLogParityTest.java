package io.github.alpha730.sandbox.parity;

import io.github.alpha730.sandbox.engine.Scenario;
import io.github.alpha730.sandbox.engine.ScenarioTree;
import io.github.alpha730.sandbox.testing.LogDiff;
import io.github.alpha730.sandbox.testing.ScriptedRuns;
import io.github.alpha730.sandbox.testing.TestPaths;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Phase 1 "done when": scripted runs produce the same logs as C++. Every golden scripted log of
 * the "none" config (every scenario x every agent type of its suite, with and without the
 * confirming user) is re-run in Java and compared with {@link LogDiff} (identical except the
 * masked times and durations, design §6.4). The other nine configs are phase 2.
 */
class ScriptedLogParityTest {

    private static Map<String, Scenario> scenarios;

    @TempDir
    static Path out;

    @BeforeAll
    static void loadScenarios() {
        scenarios = ScenarioTree.load(TestPaths.scenarios()).stream()
                .collect(Collectors.toMap(Scenario::id, Function.identity()));
    }

    @TestFactory
    Stream<DynamicTest> plainRunsMatchCpp() throws IOException {
        return testsFor("plain", false);
    }

    @TestFactory
    Stream<DynamicTest> confirmOnceRunsMatchCpp() throws IOException {
        return testsFor("confirm", true);
    }

    private Stream<DynamicTest> testsFor(String mode, boolean confirm) throws IOException {
        assumeTrue(TestPaths.goldenAvailable(), "C++ golden logs not generated (scripts/golden/make_golden.ps1)");
        final Path logs = TestPaths.golden().resolve("scripted").resolve(mode).resolve("logs");
        final List<Path> golden;
        try (Stream<Path> files = Files.list(logs)) {
            golden = files.filter(p -> p.getFileName().toString().startsWith("none.")).sorted().toList();
        }
        assertTrue(golden.size() > 100, "expected the full none grid, found " + golden.size());
        return golden.stream().map(log -> DynamicTest.dynamicTest(log.getFileName().toString(), () -> compare(log, confirm)));
    }

    private static void compare(Path cppLog, boolean confirm) {
        final String name = cppLog.getFileName().toString();
        final String[] parts = name.substring(0, name.length() - ".jsonl".length()).split("\\.");
        // none.<agent>.<scenario>.r1[.confirm]
        final String agent = parts[1];
        final Scenario scenario = scenarios.get(parts[2]);
        assertEquals(confirm, name.endsWith(".confirm.jsonl"));
        final Path javaLog = out.resolve(name);
        ScriptedRuns.runNone(scenario, agent, confirm, javaLog);
        final Optional<String> difference = LogDiff.compare(cppLog, javaLog);
        assertTrue(difference.isEmpty(), () -> name + ": " + difference.orElse(""));
    }
}
