package io.github.alpha730.sandbox.web;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.alpha730.sandbox.core.Json;
import io.github.alpha730.sandbox.testing.TestPaths;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The shared request-count cases (also run by pytest against the Python RequestAllowance), and the header parsing. */
class RequestCountTest {

    private static JsonNode cases() throws Exception {
        return Json.parse(Files.readString(TestPaths.root().resolve("testdata/request-count-cases.json"), StandardCharsets.UTF_8));
    }

    @Test
    void theSharedCasesGiveThePythonNumbers() throws Exception {
        int n = 0;
        for (JsonNode c : cases().get("cases")) {
            final Map<String, String> headers = new TreeMap<>();
            c.get("headers").fields().forEachRemaining(e -> headers.put(e.getKey(), e.getValue().textValue()));
            final Optional<RequestCount> count = RequestCount.fromHeaders(headers);
            final String name = c.get("name").textValue();
            final long age = c.get("age_ms").asLong();
            final long needed = c.get("needed").asLong();
            if (c.get("available").isNull()) {
                assertTrue(count.isEmpty(), name);
                assertEquals(0L, c.get("wait_ms").asLong(), name);  // nothing known: the client does not wait
            } else {
                assertEquals(c.get("available").asLong(), count.orElseThrow().available(age), name);
                final Optional<Long> wait = count.get().waitMs(age, needed);
                assertEquals(c.get("wait_ms").isNull() ? Optional.empty() : Optional.of(c.get("wait_ms").asLong()), wait, name);
            }
            n++;
        }
        assertEquals(14, n);
    }

    @Test
    void theSharedDurationsParseAsInPython() throws Exception {
        for (JsonNode d : cases().get("durations")) {
            final Optional<Long> want = d.get("ms").isNull() ? Optional.empty() : Optional.of(d.get("ms").asLong());
            assertEquals(want, RequestCount.parseDurationMs(d.get("text").textValue()), d.get("text").textValue());
        }
        assertEquals(Optional.empty(), RequestCount.parseDurationMs(null));
    }

    @Test
    void atollReadsLikeC() {
        assertEquals(100, RequestCount.atoll(" \t+100abc"));
        assertEquals(-7, RequestCount.atoll("-7"));
        assertEquals(0, RequestCount.atoll("x1"));
        assertEquals(0, RequestCount.atoll(""));
        assertEquals(0, RequestCount.atoll(null));
    }

    @Test
    void theIntervalIsTheResetSpreadOverWhatIsMissing() {
        assertEquals(Optional.of(864_000.0), new RequestCount(100, 0, 86_400_000).intervalMs());
        assertEquals(Optional.empty(), new RequestCount(100, 100, 86_400_000).intervalMs());  // full: nothing to refill
        assertEquals(Optional.empty(), new RequestCount(0, 0, 90_000).intervalMs());  // no limit header
        assertEquals(Optional.of(0L), new RequestCount(100, 0, 86_400_000).waitMs(0, 0));
        assertEquals(Optional.empty(), RequestCount.fromHeaders(Map.of("x-ratelimit-remaining-requests", "-1")));
    }
}
