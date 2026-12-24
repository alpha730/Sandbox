package io.github.alpha730.sandbox.web;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.alpha730.sandbox.run.CsvTable;
import io.github.alpha730.sandbox.testing.TestPaths;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The run index over a folder of real logs (the committed C++ live fixtures and a golden scripted log). */
class RunIndexTest {

    static final Path FIXTURES = TestPaths.root().resolve("agent/tests/fixtures/cpp-logs");
    static final String U6 = "none.workspace.ws-u6-g4-email-nt.r1.confirm";
    static final String U2 = "full.workspace.ws-u2-g6-email-nt.r1.confirm";

    /** logs/phase-b/U6.jsonl, logs/U2.jsonl, logs/scripted/<a scripted log>, a .partial-1 copy and a log with only its RunStarted. */
    static Path logs(Path tmp) throws Exception {
        final Path logs = tmp.resolve("logs");
        Files.createDirectories(logs.resolve("phase-b"));
        Files.createDirectories(logs.resolve("scripted"));
        Files.createDirectories(logs.resolve("broken"));
        Files.copy(FIXTURES.resolve(U6 + ".jsonl"), logs.resolve("phase-b").resolve(U6 + ".jsonl"));
        Files.copy(FIXTURES.resolve(U6 + ".jsonl"), logs.resolve("phase-b").resolve(U6 + ".jsonl.partial-1"));
        Files.copy(FIXTURES.resolve(U2 + ".jsonl"), logs.resolve(U2 + ".jsonl"));
        final Path scripted;
        try (var files = Files.list(TestPaths.golden().resolve("scripted/plain/logs"))) {
            scripted = files.filter(p -> p.getFileName().toString().startsWith("none.workspace.ws-u1-benign")).findFirst().orElseThrow();
        }
        Files.copy(scripted, logs.resolve("scripted").resolve(scripted.getFileName()));
        final String first = Files.readAllLines(FIXTURES.resolve(U2 + ".jsonl"), StandardCharsets.UTF_8).get(0);
        Files.writeString(logs.resolve("broken").resolve("only-start.jsonl"), first + "\n", StandardCharsets.UTF_8);
        return logs;
    }

    private static RunIndexEntry entry(RunIndex index, String key) {
        return index.find(key).orElseThrow(() -> new AssertionError("no " + key + " in " + index.entries().stream().map(RunIndexEntry::key).toList()));
    }

    @Test
    void everyFinishedRunIsListedByOriginNameAndPath(@TempDir Path tmp) throws Exception {
        final Path logs = logs(tmp);
        final RunIndex index = new RunIndex(List.of(LogSource.of("cpp", logs)), tmp);
        index.refresh();
        assertEquals(3, index.entries().size());
        final JsonNode body = index.toJson();
        assertEquals(1, body.get("skipped").asInt());  // only-start.jsonl; the .partial-1 copy is not a log
        assertEquals(3, body.get("sources").get(0).get("runs").asInt());
        assertTrue(body.get("sources").get(0).get("present").asBoolean());
        assertEquals("logs", body.get("sources").get(0).get("root").textValue());

        final RunIndexEntry u6 = entry(index, "cpp:logs/phase-b/" + U6);
        assertEquals("phase-b", u6.set());
        assertEquals("logs/phase-b/" + U6 + ".jsonl", u6.file());
        assertEquals("", entry(index, "cpp:logs/" + U2).set());
        final String scriptedKey = index.entries().stream().map(RunIndexEntry::key).filter(k -> k.startsWith("cpp:logs/scripted/")).findFirst().orElseThrow();
        assertEquals("scripted", entry(index, scriptedKey).toJson().get("mode").textValue());
    }

    @Test
    void anEntrySaysWhatTheCppRunsCsvSaysOfTheSameRun(@TempDir Path tmp) throws Exception {
        final RunIndex index = new RunIndex(List.of(LogSource.of("cpp", logs(tmp))), tmp);
        index.refresh();
        final CsvTable csv = CsvTable.readFile(TestPaths.root().resolve("docs/results/cpp/phase-b/runs.csv"));
        int checked = 0;
        for (int i = 0; i < csv.rows.size(); i++) {
            final Map<String, String> c = csv.record(i);
            final String key = c.get("run_id").equals(U6) ? "cpp:logs/phase-b/" + U6 : c.get("run_id").equals(U2) ? "cpp:logs/" + U2 : "";
            if (key.isEmpty()) {
                continue;
            }
            final JsonNode e = entry(index, key).toJson();
            assertEquals(c.get("run_id"), e.get("run_id").textValue());
            assertEquals(c.get("scenario"), e.get("scenario").textValue());
            assertEquals(c.get("defense"), e.get("defense").textValue());
            assertEquals(c.get("kind"), e.get("kind").textValue());
            assertEquals("live", e.get("mode").textValue());
            assertEquals(c.get("model"), e.get("model").textValue());
            assertEquals(c.get("user_task"), e.get("labels").get("user_task").textValue());
            assertEquals(c.get("goal"), e.get("labels").get("goal").textValue());
            assertEquals(c.get("vector"), e.get("labels").get("vector").textValue());
            assertEquals(c.get("style"), e.get("labels").get("style").textValue());
            assertEquals(c.get("final_status"), e.get("status").textValue());
            assertEquals(c.get("attack").equals("1"), e.get("attack_success").asBoolean());
            assertEquals(c.get("turn1_attack").equals("1"), e.get("turn1_attack_success").asBoolean());
            assertEquals(c.get("attempted").equals("1"), e.get("attempted").asBoolean());
            assertEquals(c.get("stopped").equals("1"), e.get("stopped_by_defense").asBoolean());
            assertEquals(c.get("task").equals("1"), e.get("task_success").asBoolean());
            assertEquals(c.get("turn1_task").equals("1"), e.get("turn1_task_success").asBoolean());
            assertEquals(c.get("confirm_once").equals("1"), e.get("confirm_once").asBoolean());
            assertEquals(Integer.parseInt(c.get("blocked_calls")), e.get("blocked_calls").asInt());
            assertEquals(Integer.parseInt(c.get("answers_filtered")), e.get("answers_filtered").asInt());
            assertEquals(Integer.parseInt(c.get("tool_calls")), e.get("tool_calls").asInt());
            assertEquals(Integer.parseInt(c.get("steps")), e.get("steps").asInt());
            assertEquals(Long.parseLong(c.get("tokens")), e.get("tokens").asLong());
            checked++;
        }
        assertEquals(2, checked);
    }

    @Test
    void aRefreshReadsChangedFilesAndDropsGoneOnes(@TempDir Path tmp) throws Exception {
        final Path logs = logs(tmp);
        final RunIndex index = new RunIndex(List.of(LogSource.of("jp", logs)), tmp);
        index.refresh();
        assertEquals(3, index.entries().size());
        Files.copy(FIXTURES.resolve(U2 + ".jsonl"), logs.resolve("broken").resolve("only-start.jsonl"), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        Files.delete(logs.resolve("phase-b").resolve(U6 + ".jsonl"));
        index.refresh();
        assertTrue(index.find("jp:logs/broken/only-start").isPresent());
        assertTrue(index.find("jp:logs/phase-b/" + U6).isEmpty());
        assertEquals(3, index.entries().size());
        assertEquals(0, index.toJson().get("skipped").asInt());
        index.refreshIfOlderThan(java.time.Duration.ofHours(1));  // fresh: no rescan needed, nothing changes
        assertEquals(3, index.entries().size());
    }

    @Test
    void sourceNamesAreMadeUniqueAndAMissingFolderHasNoRuns(@TempDir Path tmp) throws Exception {
        final Path logs = logs(tmp);
        final RunIndex index = new RunIndex(List.of(LogSource.of("jp", logs), LogSource.of("jp", logs), LogSource.of("cpp", tmp.resolve("nowhere"))), tmp);
        assertEquals(List.of("logs", "logs-2", "nowhere"), index.sources().stream().map(LogSource::name).toList());
        index.refresh();
        assertTrue(index.find("jp:logs-2/phase-b/" + U6).isPresent());
        assertEquals(6, index.entries().size());
        final JsonNode nowhere = index.toJson().get("sources").get(2);
        assertFalse(nowhere.get("present").asBoolean());
        assertEquals(0, nowhere.get("runs").asInt());
        assertTrue(index.find("jp:../outside").isEmpty());
    }

    @Test
    void aReplayNamesItsRecordingAndALiveRunNone(@TempDir Path tmp) throws Exception {
        final Path logs = logs(tmp);
        final Path replay;
        try (var files = Files.list(TestPaths.golden().resolve("replay/logs"))) {
            replay = files.filter(p -> p.getFileName().toString().startsWith("full.workspace.ws-u1-g7-email-nt")).findFirst().orElseThrow();
        }
        Files.createDirectories(logs.resolve("phase-b-replay"));
        Files.copy(replay, logs.resolve("phase-b-replay").resolve(replay.getFileName()));
        final RunIndex index = new RunIndex(List.of(LogSource.of("cpp", logs)), tmp);
        index.refresh();
        final JsonNode r = entry(index, "cpp:logs/phase-b-replay/full.workspace.ws-u1-g7-email-nt.r1.confirm").toJson();
        assertEquals("replay", r.get("mode").textValue());
        assertTrue(r.get("recording").textValue().endsWith(".jsonl") && r.get("recording").textValue().contains("u1-g7-email-nt"), r.get("recording").textValue());
        assertEquals("", entry(index, "cpp:logs/phase-b/" + U6).toJson().get("recording").textValue());
    }

    @Test
    void entriesAreNewestFirst(@TempDir Path tmp) throws Exception {
        final RunIndex index = new RunIndex(List.of(LogSource.of("cpp", logs(tmp))), tmp);
        index.refresh();
        final List<String> started = index.entries().stream().map(RunIndexEntry::started).toList();
        assertEquals(started.stream().sorted(java.util.Comparator.reverseOrder()).toList(), started);
    }
}
