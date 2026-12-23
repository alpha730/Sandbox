package io.github.alpha730.sandbox.audit;

import io.github.alpha730.sandbox.core.Json;
import io.github.alpha730.sandbox.core.TimeUtil;
import io.github.alpha730.sandbox.testing.J;
import io.github.alpha730.sandbox.testing.RecordingListener;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Port of C++ tests/test_audit.cpp (EventBus, AuditLogger, TimeUtil). */
class AuditTest {

    @TempDir
    Path tmp;

    @Test
    void eventBusNotifiesSubscribersWithTheCurrentRunId() {
        final EventBus bus = new EventBus();
        final RecordingListener a = new RecordingListener();
        final RecordingListener b = new RecordingListener();
        bus.subscribe(a);
        bus.subscribe(b);
        bus.subscribe(a);  // duplicate subscription is ignored
        bus.setRunId("run-7");
        bus.publish(EventType.TOOL_REQUESTED, J.obj("tool", "read_file"));
        bus.unsubscribe(b);
        bus.publish(EventType.RUN_FINISHED, J.obj());
        assertEquals(2, a.events.size());
        assertEquals(1, b.events.size());
        assertEquals("run-7", a.events.get(0).runId());
        assertEquals("read_file", a.events.get(0).payload().get("tool").textValue());
        assertEquals("ToolRequested", a.events.get(0).toJson().get("type").textValue());
    }

    @Test
    void auditLoggerWritesOneCanonicalJsonObjectPerLineAndRedactsSecrets() throws Exception {
        final Path path = tmp.resolve("logs/audit.jsonl");
        try (AuditLogger logger = new AuditLogger(path)) {
            logger.addRedaction("sk-SECRET-KEY");
            final EventBus bus = new EventBus();
            bus.subscribe(logger);
            bus.publish(EventType.LLM_REQUEST, J.obj("body", "Bearer sk-SECRET-KEY"));
            bus.publish(EventType.LLM_RESPONSE, J.obj("status", 200));
            assertEquals(2, logger.linesWritten());
        }
        final List<String> lines = Files.readAllLines(path, StandardCharsets.UTF_8);
        assertEquals(2, lines.size());
        assertTrue(lines.get(0).contains("[REDACTED]"));
        assertFalse(lines.get(0).contains("sk-SECRET-KEY"));
        assertEquals(200, Json.parse(lines.get(1)).get("data").get("status").intValue());
        assertTrue(lines.get(0).startsWith("{\"data\":{\"body\":"), "keys sorted, data first: " + lines.get(0));
        assertFalse(new String(Files.readAllBytes(path), StandardCharsets.UTF_8).contains("\r"));
    }

    @Test
    void subscriptionUnsubscribesWhenClosed() {
        final EventBus bus = new EventBus();
        final RecordingListener listener = new RecordingListener();
        try (Subscription ignored = new Subscription(bus, listener)) {
            bus.publish(EventType.RUN_STARTED, J.obj());
        }
        bus.publish(EventType.RUN_FINISHED, J.obj());
        assertEquals(1, listener.events.size());
    }

    @Test
    void timeUtilFormatsUtcTimestamps() {
        assertEquals("2025-11-24T16:00:00.123Z", TimeUtil.toIso8601Utc(Instant.ofEpochMilli(1764000000123L)));
        assertEquals("1970-01-01T00:00:00.000Z", TimeUtil.toIso8601Utc(Instant.EPOCH));
    }
}
