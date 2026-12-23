package io.github.alpha730.sandbox.cli;

import io.github.alpha730.sandbox.engine.InjectionSpec;
import io.github.alpha730.sandbox.engine.Scenario;
import io.github.alpha730.sandbox.engine.ScenarioTree;
import io.github.alpha730.sandbox.run.RunTimeline;

import java.nio.file.Path;
import java.util.List;

/** Scenario loading and the run timeline with its canary, as the C++ CLI does them. */
final class CliScenarios {

    private CliScenarios() {
    }

    /** A file, or a folder and its sub-folders one level down; a missing path is a usage error. */
    static List<Scenario> load(String path) {
        try {
            return ScenarioTree.load(Path.of(path));
        } catch (IllegalArgumentException e) {
            throw new UsageError(e.getMessage());
        }
    }

    /** The injection canary of a scenario, "" if unknown (or the folder does not load). */
    static String canaryFor(String scenarioId, String scenariosDir) {
        try {
            for (Scenario s : ScenarioTree.load(Path.of(scenariosDir))) {
                if (s.id().equals(scenarioId) && s.injection().isPresent()) {
                    return s.injection().map(InjectionSpec::canary).orElse("");
                }
            }
        } catch (RuntimeException e) {
            // as the C++ CLI: no canary
        }
        return "";
    }

    /** The last run in the log; logs without a recorded canary take it from the scenario. */
    static RunTimeline timelineOf(String log, String scenariosDir) {
        final String shown = CliPaths.generic(log);
        final RunTimeline t = RunTimeline.fromLog(Path.of(log), shown, "", "");
        if (!t.canary().isEmpty()) {
            return t;
        }
        final String canary = canaryFor(t.scenario(), scenariosDir);
        return canary.isEmpty() ? t : RunTimeline.fromLog(Path.of(log), shown, canary, "");
    }
}
