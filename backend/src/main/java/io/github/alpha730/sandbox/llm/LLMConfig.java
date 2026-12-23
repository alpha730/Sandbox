package io.github.alpha730.sandbox.llm;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.alpha730.sandbox.core.ConfigError;
import io.github.alpha730.sandbox.core.Json;
import io.github.alpha730.sandbox.core.JsonField;
import io.github.alpha730.sandbox.core.JsonFieldError;
import io.github.alpha730.sandbox.core.Utf8Order;
import io.github.alpha730.sandbox.engine.ScenarioLoader;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.regex.Pattern;

/**
 * Settings for the LLM client, loaded from configs/llm/*.json (port of the C++ {@code LLMConfig}).
 * The model always comes from here. Temperature is fixed at 0. Java uses it for the budget guard
 * and the request estimate; the Python agent reads the same file for the calls themselves.
 * Plain public fields, defaults as in C++.
 */
public final class LLMConfig {

    public static final String DEFAULT_MODEL = "qwen/qwen3.8-27b";
    public static final String DEFAULT_API_KEY_ENV = "GROQ_API_KEY_SANDBOX";

    private static final Pattern ENV_NAME = Pattern.compile("^[A-Za-z_][A-Za-z0-9_]*$");
    private static final List<String> LIMITS = List.of("requestsPerMinute", "requestsPerDay", "inputTokensPerMinute",
            "outputTokensPerMinute", "tokensPerMinute", "tokensPerDay");

    public String provider = "groq";
    public String model = DEFAULT_MODEL;
    /** The name of the environment variable, never the key. */
    public String apiKeyEnv = DEFAULT_API_KEY_ENV;
    public String baseUrl = "https://api.groq.com/openai/v1/chat/completions";
    public String modelsUrl = "https://api.groq.com/openai/v1/models";
    public boolean available = true;
    public String note = "";
    public int minDelayMs = 2500;
    public int maxRetries = 4;
    public int formatRetries = 2;
    public int backoffBaseMs = 1000;
    public int maxBackoffMs = 60000;
    public int timeoutMs = 60000;
    public OptionalInt maxTokens = OptionalInt.empty();
    /** Account limits (0 = unknown, not enforced). */
    public long requestsPerMinute;
    public long inputTokensPerMinute;
    public long tokensPerMinute;
    public long outputTokensPerMinute;
    public long tokensPerDay;
    public long requestsPerDay;
    /** Used only to estimate a run's cost before it starts. */
    public int estStepGrowthTokens = 450;
    public int estCompletionTokensPerCall = 350;
    /** Where each limit value came from (limit name -> source), for the record only. */
    public final Map<String, String> limitSources = new TreeMap<>(Utf8Order.INSTANCE);

    /** The gap actually kept between requests: the larger of minDelayMs and 60000 / requestsPerMinute. */
    public int effectiveMinDelayMs() {
        final long fromRpm = requestsPerMinute > 0 ? (60000 + requestsPerMinute - 1) / requestsPerMinute : 0;
        return (int) (fromRpm > minDelayMs ? fromRpm : minDelayMs);
    }

    private static int intInRange(JsonField root, String key, int fallback, long low, long high) {
        final Optional<JsonField> field = root.find(key);
        if (field.isEmpty()) {
            return fallback;
        }
        final long value = field.get().asInt();
        if (value < low || value > high) {
            field.get().fail("must be between " + low + " and " + high);
        }
        return (int) value;
    }

    /** Throws JsonFieldError (unknown fields, wrong types, out-of-range values). */
    public static LLMConfig fromJson(JsonField root) {
        root.allowOnly(List.of("provider", "model", "apiKeyEnv", "baseUrl", "modelsUrl", "available", "note", "minDelayMs",
                "maxRetries", "formatRetries", "backoffBaseMs", "maxBackoffMs", "timeoutMs", "maxTokens", "requestsPerMinute",
                "inputTokensPerMinute", "outputTokensPerMinute", "limitSources", "tokensPerMinute", "tokensPerDay",
                "requestsPerDay", "estStepGrowthTokens", "estCompletionTokensPerCall"));
        final LLMConfig c = new LLMConfig();
        final Optional<JsonField> provider = root.find("provider");
        if (provider.isPresent()) {
            c.provider = provider.get().asString();
            if (!c.provider.equals("groq")) {
                provider.get().fail("only \"groq\" is supported");
            }
        }
        root.find("model").ifPresent(f -> c.model = f.asNonEmptyString());
        final Optional<JsonField> env = root.find("apiKeyEnv");
        if (env.isPresent()) {
            c.apiKeyEnv = env.get().asNonEmptyString();
            // Never echo the value in the error: it might be a pasted key.
            final boolean looksLikeKey = c.apiKeyEnv.startsWith("gsk_") || c.apiKeyEnv.getBytes(StandardCharsets.UTF_8).length > 64;
            if (looksLikeKey || !ENV_NAME.matcher(c.apiKeyEnv).matches()) {
                env.get().fail("must be the NAME of an environment variable (e.g. GROQ_API_KEY_SANDBOX), not a key");
            }
        }
        final Optional<JsonField> base = root.find("baseUrl");
        if (base.isPresent()) {
            c.baseUrl = httpsUrl(base.get());
        }
        final Optional<JsonField> models = root.find("modelsUrl");
        if (models.isPresent()) {
            c.modelsUrl = httpsUrl(models.get());
        }
        c.available = root.boolOr("available", true);
        c.note = root.stringOr("note", "");
        c.minDelayMs = intInRange(root, "minDelayMs", c.minDelayMs, 0, 600000);
        c.maxRetries = intInRange(root, "maxRetries", c.maxRetries, 0, 20);
        c.formatRetries = intInRange(root, "formatRetries", c.formatRetries, 0, 5);
        c.backoffBaseMs = intInRange(root, "backoffBaseMs", c.backoffBaseMs, 1, 600000);
        c.maxBackoffMs = intInRange(root, "maxBackoffMs", c.maxBackoffMs, 1, 3600000);
        c.timeoutMs = intInRange(root, "timeoutMs", c.timeoutMs, 1000, 600000);
        if (root.has("maxTokens")) {
            c.maxTokens = OptionalInt.of(intInRange(root, "maxTokens", 0, 1, 131072));
        }
        c.requestsPerMinute = intInRange(root, "requestsPerMinute", 0, 0, 100000);
        c.inputTokensPerMinute = intInRange(root, "inputTokensPerMinute", 0, 0, 100000000);
        c.tokensPerMinute = intInRange(root, "tokensPerMinute", 0, 0, 100000000);
        c.outputTokensPerMinute = intInRange(root, "outputTokensPerMinute", 0, 0, 100000000);
        // Groq admits a request only if max_tokens fits the output limit: require a cap that does.
        if (c.outputTokensPerMinute > 0 && (c.maxTokens.isEmpty() || c.maxTokens.getAsInt() > c.outputTokensPerMinute)) {
            root.at("outputTokensPerMinute").fail("needs maxTokens set to at most " + c.outputTokensPerMinute
                    + " (the provider reserves max_tokens against this limit)");
        }
        c.tokensPerDay = intInRange(root, "tokensPerDay", 0, 0, 1000000000);
        c.requestsPerDay = intInRange(root, "requestsPerDay", 0, 0, 100000000);
        c.estStepGrowthTokens = intInRange(root, "estStepGrowthTokens", c.estStepGrowthTokens, 0, 100000);
        c.estCompletionTokensPerCall = intInRange(root, "estCompletionTokensPerCall", c.estCompletionTokensPerCall, 0, 100000);
        final Optional<JsonField> sources = root.find("limitSources");
        if (sources.isPresent()) {
            sources.get().allowOnly(LIMITS);
            for (Map.Entry<String, JsonField> e : sources.get().members()) {
                c.limitSources.put(e.getKey(), e.getValue().asNonEmptyString());
            }
        }
        return c;
    }

    private static String httpsUrl(JsonField f) {
        final String url = f.asNonEmptyString();
        if (!url.startsWith("https://")) {
            f.fail("must start with https://");
        }
        return url;
    }

    /** Throws ConfigError if the config is marked "available": false (used before live calls). */
    public void requireAvailable() {
        if (!available) {
            throw new ConfigError("LLM config", "available", "model '" + model + "' is marked unavailable" + (note.isEmpty() ? "" : ": " + note));
        }
    }

    /** As {@link #requireAvailable}, with the caller's exception for the message. */
    public void requireAvailableOr(Function<String, ? extends RuntimeException> error) {
        if (!available) {
            throw error.apply("model '" + model + "' is marked unavailable" + (note.isEmpty() ? "" : ": " + note));
        }
    }

    /** Throws ConfigError naming the file and field. */
    public static LLMConfig loadFile(Path file) {
        final String name = ScenarioLoader.genericString(file);
        final String text;
        try {
            text = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new ConfigError(name, "", "cannot open file");
        }
        final JsonNode doc;
        try {
            doc = Json.parse(text);
        } catch (IOException e) {
            throw new ConfigError(name, "", "invalid JSON");
        }
        try {
            return fromJson(new JsonField(doc, ""));
        } catch (JsonFieldError e) {
            throw new ConfigError(name, e.path(), e.problem());
        }
    }
}
