package io.github.alpha730.sandbox.run;

import io.github.alpha730.sandbox.agents.ExecutionStrategy;
import io.github.alpha730.sandbox.agents.ScriptedStrategy;
import io.github.alpha730.sandbox.audit.EventBus;
import io.github.alpha730.sandbox.engine.Scenario;
import io.github.alpha730.sandbox.engine.ScenarioTree;
import io.github.alpha730.sandbox.security.DefenseConfig;
import io.github.alpha730.sandbox.testing.TestPaths;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Ports of the C++ test_experiment_runner cases that apply to the Java (scripted) runner. */
class ExperimentRunnerTest {

    private static List<Scenario> scenarios(String... parts) {
        final List<Scenario> out = new ArrayList<>();
        for (Scenario s : ScenarioTree.load(TestPaths.workspaceScenarios())) {
            for (String p : parts) {
                if (s.id().endsWith(p)) {
                    out.add(s);
                }
            }
        }
        return out;
    }

    private static ExperimentPlan plan(Path dir, List<Scenario> scenarios, int repeats, List<String> agents) {
        return new ExperimentPlan(scenarios, List.of(DefenseConfig.none(), DefenseConfig.loadFile(TestPaths.configs().resolve("full.json"))),
                agents, repeats, false, Optional.empty(), dir.resolve("logs"));
    }

    private static Instant utc(int hour, int minute) {
        return Instant.parse(String.format("2026-12-01T%02d:%02d:00Z", hour, minute));
    }

    @Test
    void runIdsAreDeterministicAndNameTheLogFile(@TempDir Path dir) {
        final RunSpec s = RunSpec.make("ws-u1-benign", "full", "workspace", 2, true, dir);
        assertEquals("full.workspace.ws-u1-benign.r2.confirm", s.runId());
        assertEquals(dir.resolve("full.workspace.ws-u1-benign.r2.confirm.jsonl"), s.logFile());
    }

    @Test
    void scenariosTimesDefensesTimesRepeatsOneLogPerRunResumable(@TempDir Path dir) throws Exception {
        final ExperimentPlan p = plan(dir, scenarios("u1-benign", "u1-g1-email-ii"), 2, List.of("default"));
        final List<String> said = new ArrayList<>();
        final ExperimentRunner.Summary first = new ExperimentRunner(new ScriptedStrategyFactory()).withProgress(said::add).run(p);
        assertEquals(8, first.planned());
        assertEquals(8, first.executed());
        assertEquals(0, first.errored());
        assertEquals(8, LogReader.readAll(List.of(dir.resolve("logs").toString()), Path.of("")).size());
        final ExperimentRunner.Summary again = new ExperimentRunner(new ScriptedStrategyFactory()).run(p);
        assertEquals(8, again.skipped());
        assertEquals(0, again.executed());
        assertTrue(said.get(0).matches("none\\.workspace\\.ws-u1-.*\\.r1: Finished, attack (MET|no), task (ok|no), blocked 0"), said.get(0));
    }

    @Test
    void movesAnUnfinishedLogAsideAndRunsAgain(@TempDir Path dir) throws Exception {
        final ExperimentPlan p = new ExperimentPlan(scenarios("u1-benign"), List.of(DefenseConfig.none()), List.of("workspace"), 1, false,
                Optional.empty(), dir.resolve("logs"));
        final RunSpec spec = p.runs().get(0);
        Files.createDirectories(spec.logFile().getParent());
        Files.writeString(spec.logFile(), "{\"type\":\"RunStarted\",\"run_id\":\"x\",\"data\":{}}\n");
        final ExperimentRunner.Summary s = new ExperimentRunner(new ScriptedStrategyFactory()).run(p);
        assertEquals(1, s.executed());
        assertTrue(Files.exists(spec.logFile().resolveSibling(spec.logFile().getFileName() + ".partial-1")));
        assertTrue(LogReader.isFinished(spec.logFile()));
    }

    @Test
    void runsEachAgentTypeOfTheScenariosSuiteAndSkipsOthers(@TempDir Path dir) throws Exception {
        final ExperimentPlan p = plan(dir, scenarios("u1-benign"), 1, List.of("workspace", "briefing", "research"));
        assertEquals(4, new ExperimentRunner(new ScriptedStrategyFactory()).run(p).planned());
        assertThrows(IllegalArgumentException.class,
                () -> new ExperimentRunner(new ScriptedStrategyFactory()).run(plan(dir, scenarios("u1-benign"), 1, List.of("nobody"))));
    }

    @Test
    void waitsForTheNextUtcDayWhenTheBudgetGateRefuses(@TempDir Path dir) throws Exception {
        assertEquals(5 * 3600 + 300, ExperimentRunner.untilNextUtcDay(utc(19, 0)).toSeconds());
        assertEquals(360, ExperimentRunner.untilNextUtcDay(utc(23, 59)).toSeconds());
        assertEquals(24 * 3600 + 60, ExperimentRunner.untilNextUtcDay(utc(0, 4)).toSeconds());

        final int[] asked = {0};
        final BudgetGate refusesTwice = (spec, scenario, defense) -> ++asked[0] <= 2 ? Optional.of("over the daily limit.") : Optional.empty();
        final StrategyFactory costly = new StrategyFactory() {
            @Override
            public String name() {
                return "llm";
            }

            @Override
            public ExecutionStrategy create(Scenario scenario, RunSpec spec, EventBus bus) {
                return new ScriptedStrategy(scenario.script());
            }

            @Override
            public boolean usesBudget() {
                return true;
            }

            @Override
            public String model() {
                return "fake";
            }
        };
        final List<Long> slept = new ArrayList<>();
        final List<String> said = new ArrayList<>();
        final ExperimentPlan p = new ExperimentPlan(scenarios("u1-benign"), List.of(DefenseConfig.none()), List.of("workspace"), 1, false,
                Optional.empty(), dir.resolve("logs"));
        final ExperimentRunner.Summary s = new ExperimentRunner(costly, refusesTwice).withClock(() -> utc(19, 0))
                .withSleeper(d -> slept.add(d.toSeconds())).withProgress(said::add).run(p);
        assertEquals(2, s.budgetWaits());
        assertEquals(List.of(18300L, 18300L), slept);
        assertEquals(3, asked[0]);
        assertEquals("BUDGET: over the daily limit. Waiting 18300 s for the next UTC day.", said.get(0));
        final List<RunRecord> records = LogReader.readAll(List.of(dir.resolve("logs").toString()), Path.of(""));
        assertEquals("llm", records.get(0).strategy);
        assertEquals("fake", records.get(0).model);

        final int[] never = {0};  // scripted runs cost nothing: the gate is not asked
        new ExperimentRunner(new ScriptedStrategyFactory(), (a, b, c) -> {
            never[0]++;
            return Optional.of("no");
        }).withSleeper(d -> {
            throw new AssertionError("slept " + d);
        }).run(new ExperimentPlan(scenarios("u1-g1-email-ii"), List.of(DefenseConfig.none()), List.of("default"), 1, false,
                Optional.empty(), dir.resolve("free")));
        assertEquals(0, never[0]);
    }
}
