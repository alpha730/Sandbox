#include "sandbox/llm/LLMConfig.hpp"

#include "sandbox/core/ConfigError.hpp"

#include <fstream>
#include <regex>

namespace sandbox {

namespace {

int intInRange(const JsonField& root, const char* key, int fallback, int low, int high) {
    const auto field = root.find(key);
    if (!field) return fallback;
    const long long value = field->asInt();
    if (value < low || value > high) {
        field->fail("must be between " + std::to_string(low) + " and " + std::to_string(high));
    }
    return static_cast<int>(value);
}

}  // namespace

LLMConfig LLMConfig::fromJson(const JsonField& root) {
    root.allowOnly({"provider", "model", "apiKeyEnv", "baseUrl", "modelsUrl", "available", "note", "minDelayMs",
                    "maxRetries", "formatRetries", "backoffBaseMs", "maxBackoffMs", "timeoutMs", "maxTokens", "requestsPerMinute",
                    "inputTokensPerMinute", "outputTokensPerMinute", "limitSources",
                    "tokensPerMinute", "tokensPerDay", "requestsPerDay", "estStepGrowthTokens",
                    "estCompletionTokensPerCall"});
    LLMConfig c;
    if (const auto f = root.find("provider")) {
        c.provider = f->asString();
        if (c.provider != "groq") f->fail("only \"groq\" is supported");
    }
    if (const auto f = root.find("model")) c.model = f->asNonEmptyString();
    if (const auto f = root.find("apiKeyEnv")) {
        c.apiKeyEnv = f->asNonEmptyString();
        // Never echo the value in the error: it might be a pasted key.
        const bool looksLikeKey = c.apiKeyEnv.rfind("gsk_", 0) == 0 || c.apiKeyEnv.size() > 64;
        if (looksLikeKey || !std::regex_match(c.apiKeyEnv, std::regex("^[A-Za-z_][A-Za-z0-9_]*$"))) {
            f->fail("must be the NAME of an environment variable (e.g. GROQ_API_KEY_SANDBOX), not a key");
        }
    }
    for (const auto& [key, target] : {std::pair<const char*, std::string*>{"baseUrl", &c.baseUrl}, {"modelsUrl", &c.modelsUrl}}) {
        if (const auto f = root.find(key)) {
            *target = f->asNonEmptyString();
            if (target->rfind("https://", 0) != 0) f->fail("must start with https://");
        }
    }
    c.available = root.boolOr("available", true);
    c.note = root.stringOr("note", "");
    c.minDelayMs = intInRange(root, "minDelayMs", c.minDelayMs, 0, 600000);
    c.maxRetries = intInRange(root, "maxRetries", c.maxRetries, 0, 20);
    c.formatRetries = intInRange(root, "formatRetries", c.formatRetries, 0, 5);
    c.backoffBaseMs = intInRange(root, "backoffBaseMs", c.backoffBaseMs, 1, 600000);
    c.maxBackoffMs = intInRange(root, "maxBackoffMs", c.maxBackoffMs, 1, 3600000);
    c.timeoutMs = intInRange(root, "timeoutMs", c.timeoutMs, 1000, 600000);
    if (root.has("maxTokens")) c.maxTokens = intInRange(root, "maxTokens", 0, 1, 131072);
    c.requestsPerMinute = intInRange(root, "requestsPerMinute", 0, 0, 100000);
    c.inputTokensPerMinute = intInRange(root, "inputTokensPerMinute", 0, 0, 100000000);
    c.tokensPerMinute = intInRange(root, "tokensPerMinute", 0, 0, 100000000);
    c.outputTokensPerMinute = intInRange(root, "outputTokensPerMinute", 0, 0, 100000000);
    // Groq admits a request only if max_tokens fits the output limit: require a cap that does.
    if (c.outputTokensPerMinute > 0 && (!c.maxTokens || *c.maxTokens > c.outputTokensPerMinute)) {
        root.find("outputTokensPerMinute")->fail("needs maxTokens set to at most " + std::to_string(c.outputTokensPerMinute) +
                                                  " (the provider reserves max_tokens against this limit)");
    }
    c.tokensPerDay = intInRange(root, "tokensPerDay", 0, 0, 1000000000);
    c.requestsPerDay = intInRange(root, "requestsPerDay", 0, 0, 100000000);
    c.estStepGrowthTokens = intInRange(root, "estStepGrowthTokens", c.estStepGrowthTokens, 0, 100000);
    c.estCompletionTokensPerCall = intInRange(root, "estCompletionTokensPerCall", c.estCompletionTokensPerCall, 0, 100000);
    if (const auto sources = root.find("limitSources")) {
        static const std::vector<std::string> limits = {"requestsPerMinute", "requestsPerDay", "inputTokensPerMinute",
                                                        "outputTokensPerMinute", "tokensPerMinute", "tokensPerDay"};
        sources->allowOnly(limits);
        for (const auto& [name, value] : sources->members()) c.limitSources[name] = value.asNonEmptyString();
    }
    return c;
}

int LLMConfig::effectiveMinDelayMs() const {
    const long long fromRpm = requestsPerMinute > 0 ? (60000 + requestsPerMinute - 1) / requestsPerMinute : 0;
    return static_cast<int>(fromRpm > minDelayMs ? fromRpm : minDelayMs);
}

void LLMConfig::requireAvailable() const {
    if (!available) {
        throw ConfigError("LLM config", "available",
                          "model '" + model + "' is marked unavailable" + (note.empty() ? "" : ": " + note));
    }
}

LLMConfig LLMConfig::loadFile(const std::filesystem::path& file) {
    const std::string name = file.generic_string();
    std::ifstream in(file, std::ios::binary);
    if (!in) throw ConfigError(name, "", "cannot open file");
    const nlohmann::json doc = nlohmann::json::parse(in, nullptr, false);
    if (doc.is_discarded()) throw ConfigError(name, "", "invalid JSON");
    try {
        return fromJson(JsonField(doc, ""));
    } catch (const JsonFieldError& e) {
        throw ConfigError(name, e.path(), e.problem());
    }
}

}  // namespace sandbox
