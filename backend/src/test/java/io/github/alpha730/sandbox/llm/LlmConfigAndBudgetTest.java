package io.github.alpha730.sandbox.llm;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.alpha730.sandbox.core.CanonicalJson;
import io.github.alpha730.sandbox.core.ConfigError;
import io.github.alpha730.sandbox.core.Json;
import io.github.alpha730.sandbox.core.JsonField;
import io.github.alpha730.sandbox.core.JsonFieldError;
import io.github.alpha730.sandbox.testing.TestPaths;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

import static io.github.alpha730.sandbox.testing.J.obj;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Ports of the C++ LLMConfig case of tests/test_llm.cpp and the TokenLedger, RunBudget and
 * account-limit cases of tests/test_loops_and_budget.cpp (Java runs the budget guard, design D7).
 */
class LlmConfigAndBudgetTest {

    private static LLMConfig load(String file) {
        return LLMConfig.loadFile(TestPaths.configs().resolve("llm").resolve(file));
    }

    private static void assertFails(JsonNode doc, String part) {
        final JsonFieldError e = assertThrows(JsonFieldError.class, () -> LLMConfig.fromJson(new JsonField(doc, "")));
        final String text = e.path() + ": " + e.problem();
        assertTrue(text.contains(part), text);
    }

    @Test
    void llmConfigDefaultsModelFromConfigStrictValidation() {
        final LLMConfig defaults = LLMConfig.fromJson(new JsonField(Json.object(), ""));
        assertEquals("qwen/qwen3.8-27b", defaults.model);
        assertTrue(defaults.available);
        assertEquals("GROQ_API_KEY_SANDBOX", defaults.apiKeyEnv);

        final LLMConfig c = LLMConfig.fromJson(new JsonField(obj("model", "qwen/qwen3.8-27b", "apiKeyEnv", "MY_KEY_VAR", "minDelayMs", 100,
                "maxRetries", 2), ""));
        assertEquals("MY_KEY_VAR", c.apiKeyEnv);
        assertEquals(100, c.minDelayMs);

        assertFails(obj("temperature", 0.7), "temperature: unknown field");
        assertFails(obj("apiKeyEnv", "gsk_abcdefghijklmnop"), "must be the NAME of an environment variable");
        assertFails(obj("maxRetries", 99), "maxRetries: must be between 0 and 20");
        assertFails(obj("baseUrl", "http://insecure"), "must start with https://");
        assertFails(obj("modelsUrl", "http://insecure"), "modelsUrl: must start with https://");

        for (String file : List.of("groq_qwen3.json", "groq_gpt_oss_120b.json", "groq_gpt_oss_20b.json")) {
            load(file).requireAvailable();
        }
        assertEquals("qwen/qwen3.8-27b", load("groq_qwen3.json").model);
        assertEquals("openai/gpt-oss-120b", load("groq_gpt_oss_120b.json").model);
        assertEquals("openai/gpt-oss-20b", load("groq_gpt_oss_20b.json").model);
        for (String file : List.of("groq_llama33_70b.json", "groq_llama31_8b.json")) {
            final LLMConfig config = load(file);
            assertFalse(config.available);
            assertTrue(assertThrows(ConfigError.class, config::requireAvailable).getMessage().contains("is marked unavailable"));
        }
    }

    @Test
    void llmConfigsCarryTheAccountLimits() {
        final LLMConfig qwen = load("groq_qwen3.json");
        assertEquals(7000, qwen.inputTokensPerMinute);
        assertEquals(8000, qwen.tokensPerMinute);
        assertEquals(1000, qwen.requestsPerDay);
        assertEquals(30, qwen.requestsPerMinute);
        assertEquals(200000, qwen.tokensPerDay);
        assertEquals("source: Groq docs", qwen.limitSources.get("tokensPerDay"));
        assertEquals("source: Groq docs", qwen.limitSources.get("requestsPerMinute"));
        assertEquals(2500, qwen.effectiveMinDelayMs());  // minDelayMs 2500 is already above 60000 / 30
        final LLMConfig fast = new LLMConfig();
        fast.minDelayMs = 0;
        fast.requestsPerMinute = 30;
        assertEquals(2000, fast.effectiveMinDelayMs());
        assertFails(obj("limitSources", obj("maxTokens", "x")), "limitSources.maxTokens: unknown field");
        assertFails(obj("tokensPerDay", -1), "tokensPerDay");
    }

    private static String event(String type, String time, Object data) {
        return CanonicalJson.dump(obj("type", type, "run_id", "r", "time", time, "data", data)) + "\n";
    }

    @Test
    void tokenLedgerSumsTokensAndRequestsPerUtcDayAndModelFromTheLogs(@TempDir Path dir) throws IOException {
        Files.createDirectories(dir.resolve("older"));
        final var ok = obj("status", 200, "requested_model", "m1", "body", obj("usage", obj("total_tokens", 1500)));
        Files.writeString(dir.resolve("a.jsonl"), event("LLMRequest", "2026-11-24T10:00:00Z", obj("model", "m1"))
                + event("LLMResponse", "2026-11-24T10:00:01Z", ok)
                + event("LLMRequest", "2026-11-24T10:01:00Z", obj("model", "m1"))
                + event("LLMResponse", "2026-11-24T10:01:01Z", obj("status", 429, "requested_model", "m1", "body", "limit"))
                + "not json\n");
        Files.writeString(dir.resolve("older").resolve("b.jsonl"), event("LLMResponse", "2026-11-23T23:59:59Z", ok)
                + event("LLMResponse", "2026-11-24T00:00:00Z", ok));
        final TokenLedger ledger = TokenLedger.scan(dir);
        assertEquals(3000, ledger.usage("m1", "2026-11-24").tokens());
        assertEquals(2, ledger.usage("m1", "2026-11-24").requests());  // 429 attempts count as requests
        assertEquals(1500, ledger.usage("m1", "2026-11-23").tokens());
        assertEquals(0, ledger.usage("m2", "2026-11-24").tokens());
        assertEquals(0, TokenLedger.scan(dir.resolve("missing")).usage("m1", "2026-11-24").tokens());
    }

    @Test
    void runBudgetEstimatesARunAndRefusesOneThatWouldPassTheDailyLimit() {
        final LLMConfig c = new LLMConfig();
        c.estStepGrowthTokens = 400;
        c.estCompletionTokensPerCall = 300;
        c.tokensPerDay = 100000;
        c.requestsPerDay = 1000;
        c.formatRetries = 0;
        final RunBudget.Estimate e = RunBudget.estimate(c, 1500, 6);
        // 6 * (1500 + 300) + 400 * (0 + 1 + ... + 5) = 10800 + 6000
        assertEquals(16800, e.tokens());
        assertEquals(6, e.requests());
        final LLMConfig withRetries = new LLMConfig();
        withRetries.estStepGrowthTokens = 400;
        withRetries.estCompletionTokensPerCall = 300;
        withRetries.formatRetries = 2;
        final RunBudget.Estimate r = RunBudget.estimate(withRetries, 1500, 6);
        assertEquals(16800 + 2 * 3800, r.tokens());  // room for resending the largest call twice
        assertEquals(8, r.requests());
        assertEquals(Optional.empty(), RunBudget.refusal(c, new DayUsage(80000, 10), e, "2026-11-24"));
        final String refused = RunBudget.refusal(c, new DayUsage(90000, 10), e, "2026-11-24").orElseThrow();
        assertTrue(refused.contains("token budget: 90000 of 100000 tokens already used"), refused);
        assertTrue(refused.contains("up to 16800"), refused);
        assertTrue(RunBudget.refusal(c, new DayUsage(0, 996), e, "2026-11-24").isPresent());  // requests too
        assertTrue(RunBudget.refusal(new LLMConfig(), new DayUsage(999999999, 999999), e, "2026-11-24").isEmpty());  // 0 = not enforced
    }
}
