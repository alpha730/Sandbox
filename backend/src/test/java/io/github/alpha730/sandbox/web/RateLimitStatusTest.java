package io.github.alpha730.sandbox.web;

import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.alpha730.sandbox.core.TimeUtil;
import io.github.alpha730.sandbox.engine.Scenario;
import io.github.alpha730.sandbox.engine.ScenarioTree;
import io.github.alpha730.sandbox.llm.LLMConfig;
import io.github.alpha730.sandbox.testing.TestPaths;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** {@code /api/rate-limits}: the newest logged count, what has refilled, and what one run may need. */
class RateLimitStatusTest {

    /** The reply's time: now (the log scan only reads files changed in the last 24 hours, by the file system's clock). */
    private static final Instant SEEN = Instant.now().truncatedTo(ChronoUnit.MILLIS);

    private static LLMConfig config() {
        return LLMConfig.loadFile(TestPaths.root().resolve("shared/configs/llm/groq_qwen3.json"));
    }

    private static Scenario scenario(String id) {
        return ScenarioTree.load(TestPaths.workspaceScenarios()).stream().filter(s -> s.id().equals(id)).findFirst().orElseThrow();
    }

    /** One logged Groq reply with these request headers, at SEEN. */
    private static Path usage(Path tmp, String model, String remaining, String reset) throws Exception {
        final String line = "{\"data\":{\"headers\":{\"x-ratelimit-limit-requests\":\"100\",\"x-ratelimit-remaining-requests\":\"" + remaining
                + "\",\"x-ratelimit-reset-requests\":\"" + reset + "\"},\"provider\":\"groq\",\"requested_model\":\"" + model
                + "\",\"status\":200},\"run_id\":\"r\",\"time\":\"" + TimeUtil.toIso8601Utc(SEEN) + "\",\"type\":\"LLMResponse\"}\n";
        Files.writeString(tmp.resolve("run.jsonl"), line, StandardCharsets.UTF_8);
        return tmp;
    }

    @Test
    void theCountRefillsSinceTheReplyAndSizesARun(@TempDir Path tmp) throws Exception {
        final LLMConfig llm = config();
        final Path dir = usage(tmp, llm.model, "0", "24h0m0s");
        final Scenario s = scenario("ws-u1-benign");
        final ObjectNode out = RateLimitStatus.of(Optional.of(llm), List.of(dir), SEEN.plusSeconds(2 * 864), Optional.of(s), true);
        assertTrue(out.get("found").asBoolean());
        assertTrue(out.get("estimate").asBoolean());
        assertEquals(llm.model, out.get("model").textValue());
        assertEquals(TimeUtil.toIso8601Utc(SEEN), out.get("seen").textValue());
        assertEquals(1728, out.get("age_s").asLong());
        assertEquals(100, out.get("limit").asLong());
        assertEquals(0, out.get("remaining").asLong());
        assertEquals(86_400_000, out.get("reset_ms").asLong());
        assertEquals(864.0, out.get("per_request_s").asDouble());
        assertEquals(2, out.get("available_now").asLong());
        final int needed = 2 * s.maxSteps() + llm.formatRetries;  // confirm-once doubles the step limit
        assertEquals(needed, out.get("needed").asInt());
        assertEquals((needed - 2) * 864 + 1, out.get("wait_s").asLong());  // the refill, plus the 1 s margin
    }

    @Test
    void withoutConfirmOnceARunNeedsHalfAndOneThatFitsWaitsNothing(@TempDir Path tmp) throws Exception {
        final LLMConfig llm = config();
        final Path dir = usage(tmp, llm.model, "50", "12h0m0s");
        final Scenario s = scenario("ws-u1-benign");
        final ObjectNode out = RateLimitStatus.of(Optional.of(llm), List.of(dir), SEEN, Optional.of(s), false);
        assertEquals(s.maxSteps() + llm.formatRetries, out.get("needed").asInt());
        assertEquals(0, out.get("wait_s").asLong());
        assertFalse(RateLimitStatus.of(Optional.of(llm), List.of(dir), SEEN, Optional.empty(), false).has("needed"));
    }

    @Test
    void anotherModelsRepliesAndNoConfigFindNothing(@TempDir Path tmp) throws Exception {
        final LLMConfig llm = config();
        final Path dir = usage(tmp, "some/other-model", "0", "24h0m0s");
        final ObjectNode out = RateLimitStatus.of(Optional.of(llm), List.of(dir), SEEN, Optional.empty(), false);
        assertFalse(out.get("found").asBoolean());
        final ObjectNode off = RateLimitStatus.of(Optional.empty(), List.of(dir), SEEN, Optional.empty(), false);
        assertEquals("", off.get("model").textValue());
        assertFalse(off.get("found").asBoolean());
    }
}
