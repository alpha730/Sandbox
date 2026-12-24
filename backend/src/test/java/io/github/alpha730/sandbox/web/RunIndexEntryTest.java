package io.github.alpha730.sandbox.web;

import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.alpha730.sandbox.run.LogReader;
import io.github.alpha730.sandbox.run.RunRecord;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;

class RunIndexEntryTest {

    @Test
    void theModeIsTheLogsOwnStrategy() {
        assertEquals("live", RunIndexEntry.modeOf("llm"));
        assertEquals("replay", RunIndexEntry.modeOf("replay"));
        assertEquals("scripted", RunIndexEntry.modeOf("scripted"));
    }

    @Test
    void theJsonIsACopyWithTheKeyOriginAndSet() {
        final Path log = RunIndexTest.FIXTURES.resolve(RunIndexTest.U2 + ".jsonl");
        final RunRecord r = LogReader.readFile(log).get(0);
        final RunIndexEntry e = RunIndexEntry.of("jp:logs/x", new LogSource("jp", "logs", Path.of("logs")), "x", "logs/x.jsonl", log, 10, 20, r);
        final ObjectNode j = e.toJson();
        assertEquals("jp:logs/x", j.get("key").textValue());
        assertEquals("jp", j.get("origin").textValue());
        assertEquals("x", j.get("set").textValue());
        assertEquals("logs/x.jsonl", j.get("file").textValue());
        assertEquals("ws-u2-g6-email-nt", j.get("scenario").textValue());
        assertEquals("full", j.get("defense").textValue());
        assertFalse(j.get("attack_success").asBoolean());
        j.put("key", "changed");
        assertEquals("jp:logs/x", e.toJson().get("key").textValue());
        assertNotSame(e.toJson(), e.toJson());
        assertEquals(r.startedAt, e.started());
    }
}
