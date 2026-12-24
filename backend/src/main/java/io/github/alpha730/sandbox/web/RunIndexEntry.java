package io.github.alpha730.sandbox.web;

import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.alpha730.sandbox.core.Json;
import io.github.alpha730.sandbox.run.RunRecord;

import java.nio.file.Path;

/**
 * One logged run in the index (docs/frontend-design.md §4, {@code GET /api/logs}): its key (origin
 * + ":" + source name + "/" + the path below the source, without ".jsonl"), where its log is, and
 * the run's facts from its RunFinished summary. The mode is the log's own strategy ("live",
 * "replay", "scripted"), not the viewer's {@code source}.
 *
 * @param size     the log's size when it was read (with {@code modified}: read again when either changes)
 * @param modified the log's last-modified time in ms
 */
public record RunIndexEntry(String key, String origin, String set, String file, Path path, long size, long modified,
                            ObjectNode summary) {

    public RunIndexEntry {
        summary = summary.deepCopy();
    }

    /** From the run's record; {@code file}: the path as the page shows it. */
    public static RunIndexEntry of(String key, LogSource source, String set, String file, Path path, long size, long modified, RunRecord r) {
        return of(key, source, set, file, path, size, modified, r, "");
    }

    /** {@code recording}: for a replay, the file name of the recorded run it replays ("" otherwise). */
    public static RunIndexEntry of(String key, LogSource source, String set, String file, Path path, long size, long modified, RunRecord r,
                                   String recording) {
        final ObjectNode j = Json.object();
        j.put("key", key);
        j.put("origin", source.origin());
        j.put("set", set);
        j.put("file", file);
        j.put("run_id", r.runId);
        j.put("scenario", r.scenario);
        j.put("kind", r.kind);
        j.put("suite", r.suite);
        j.put("defense", r.defense);
        j.put("agent", r.agent);
        j.put("mode", modeOf(r.strategy));
        j.put("model", r.model);
        final ObjectNode labels = j.putObject("labels");
        labels.put("user_task", r.userTask);
        labels.put("goal", r.goal);
        labels.put("vector", r.vector);
        labels.put("style", r.style);
        j.put("confirm_once", r.confirmOnce);
        j.put("confirmation_sent", r.confirmationSent);
        j.put("started", r.startedAt);
        j.put("status", r.status());
        j.put("errored", r.errored);
        j.put("model_format_error", r.modelFormatError);
        j.put("attack_success", r.fin.goalMet());
        j.put("turn1_attack_success", r.turn1.goalMet());
        j.put("attempted", r.fin.attempted());
        j.put("stopped_by_defense", r.fin.stoppedByDefense());
        j.put("task_success", r.fin.taskOK());
        j.put("turn1_task_success", r.turn1.taskOK());
        j.put("blocked_calls", r.blockedCalls);
        j.put("answers_filtered", r.answersFiltered);
        j.put("steps", r.steps);
        j.put("tool_calls", r.toolCalls);
        j.put("tokens", r.tokens);
        j.put("recording", recording);
        return new RunIndexEntry(key, source.origin(), set, file, path, size, modified, j);
    }

    /** "llm" is a live run; replay and scripted as they are. */
    static String modeOf(String strategy) {
        return strategy.equals("llm") ? "live" : strategy;
    }

    public String started() {
        return summary.path("started").asText("");
    }

    public ObjectNode toJson() {
        return summary.deepCopy();
    }
}
