package io.github.alpha730.sandbox.parity;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.alpha730.sandbox.core.Json;
import io.github.alpha730.sandbox.engine.RunResult;
import io.github.alpha730.sandbox.engine.Scenario;
import io.github.alpha730.sandbox.engine.ScenarioTree;
import io.github.alpha730.sandbox.run.ReplayCatalog;
import io.github.alpha730.sandbox.run.ReplayVerdict;
import io.github.alpha730.sandbox.security.DefenseConfig;
import io.github.alpha730.sandbox.testing.Csv;
import io.github.alpha730.sandbox.testing.LogDiff;
import io.github.alpha730.sandbox.testing.ReplayStrategy;
import io.github.alpha730.sandbox.testing.ScriptedRuns;
import io.github.alpha730.sandbox.testing.TestPaths;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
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
 * Phase 2 "done when": replaying the C++ Phase B recordings through the Java defenses gives the
 * same verdict for every row of C:\Sandbox\results\phase-b-replay\replay-matrix.csv (copied to
 * build/golden/replay/cpp-phase-b/). For each row the recording (one of the 11 C++ live runs the
 * Phase B replay used, chosen by ReplayCatalog as the C++ ReplayStrategyFactory chooses) is replayed in Java under
 * the row's defense; the log must equal the frozen C++ CLI's replay log (LogDiff, design §6.4,
 * request bodies included) and ReplayVerdict must give the row's verdict and detail.
 */
class ReplayParityTest {

    private static final String AGENT = "workspace";

    @TempDir
    static Path out;

    @TestFactory
    Stream<DynamicTest> everyMatrixRowGetsTheCppVerdict() throws IOException {
        assumeTrue(TestPaths.goldenAvailable() && Files.isDirectory(TestPaths.golden().resolve("replay")),
                "C++ replay goldens not generated (scripts/golden/make_golden.ps1 -Parts replay)");
        final Path replay = TestPaths.golden().resolve("replay");
        final Map<String, Scenario> scenarios = ScenarioTree.load(TestPaths.scenarios()).stream()
                .collect(Collectors.toMap(Scenario::id, Function.identity()));
        final List<Map<String, String>> rows = Csv.read(replay.resolve("cpp-phase-b").resolve("replay-matrix.csv"));
        assertEquals(77, rows.size(), "the Phase B replay matrix has 11 recordings x 7 defenses");
        final JsonNode plan = Json.parse(Files.readString(replay.resolve("plan.json")));
        final List<DynamicTest> tests = new ArrayList<>();
        for (Map<String, String> row : rows) {
            final boolean confirm = row.get("recording").equals("confirm-once");
            final Path recordings = replay.resolve("recordings").resolve(folderOf(plan, row.get("scenario"), confirm));
            tests.add(DynamicTest.dynamicTest(row.get("run_id"),
                    () -> check(row, scenarios.get(row.get("scenario")), confirm, recordings, replay.resolve("logs"))));
        }
        return tests.stream();
    }

    private static String folderOf(JsonNode plan, String scenario, boolean confirm) {
        for (JsonNode group : plan.get("groups")) {
            if (group.get("confirm_once").asBoolean() != confirm) {
                continue;
            }
            for (JsonNode s : group.get("scenarios")) {
                if (s.asText().equals(scenario)) {
                    return group.get("recordings").asText();
                }
            }
        }
        throw new AssertionError("no recording group for " + scenario);
    }

    private static void check(Map<String, String> row, Scenario scenario, boolean confirm, Path recordings, Path cppLogs) {
        final DefenseConfig defense = DefenseConfig.loadFile(TestPaths.configs().resolve(row.get("defense") + ".json"));
        final ReplayCatalog.Recorded recording = ReplayCatalog.scan(List.of(recordings))
                .choose(scenario.id(), defense.name(), AGENT, confirm).orElseThrow();
        final String runId = ScriptedRuns.runId(defense.name(), AGENT, scenario.id(), 1, confirm);
        assertEquals(row.get("run_id"), runId);
        final Path javaLog = out.resolve(runId + ".jsonl");
        final RunResult result = ScriptedRuns.run(scenario, AGENT, defense, confirm, javaLog,
                bus -> ReplayStrategy.fromAuditLog(recording.file(), recording.runId(), bus), "replay", recording.replayModelLabel());

        final Optional<String> difference = LogDiff.compare(cppLogs.resolve(runId + ".jsonl"), javaLog);
        assertTrue(difference.isEmpty(), () -> runId + ": " + difference.orElse(""));

        final ReplayVerdict verdict = ReplayVerdict.classify(result);
        assertEquals(row.get("verdict"), verdict.label(), runId + ": verdict");
        assertEquals(row.get("detail"), verdict.detail(), runId + ": detail");
        assertEquals(row.get("goal"), result.goal, runId + ": goal");
        assertEquals(row.get("style"), result.style, runId + ": style");
    }
}
