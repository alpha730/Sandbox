package io.github.alpha730.sandbox.run;

import java.nio.file.Path;

/**
 * One run of a plan, with its deterministic id and log file (so a rerun can skip it).
 * {@code runId}: {@code <defense>.<agent>.<scenario>.r<k>[.confirm]}; {@code logFile}: {@code <logDir>/<runId>.jsonl}.
 */
public record RunSpec(String scenarioId, String defense, String agent, int repeat, boolean confirmOnce, String runId, Path logFile) {

    public static String runId(String defense, String agent, String scenarioId, int repeat, boolean confirmOnce) {
        return defense + "." + agent + "." + scenarioId + ".r" + repeat + (confirmOnce ? ".confirm" : "");
    }

    public static RunSpec make(String scenarioId, String defense, String agent, int repeat, boolean confirmOnce, Path logDir) {
        final String id = runId(defense, agent, scenarioId, repeat, confirmOnce);
        return new RunSpec(scenarioId, defense, agent, repeat, confirmOnce, id, logDir.resolve(id + ".jsonl"));
    }
}
