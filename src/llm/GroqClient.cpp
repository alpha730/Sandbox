// The only file in the project that includes cpr (CLAUDE.md "Library split").
// Windows-specific code is allowed here (and only here): _dupenv_s below.

#include "sandbox/llm/GroqClient.hpp"

#include "sandbox/core/ConfigError.hpp"
#include "sandbox/core/TextUtil.hpp"
#include "sandbox/llm/ChatFormat.hpp"
#include "sandbox/llm/LLMError.hpp"
#include "sandbox/llm/ModelFormatError.hpp"
#include "sandbox/llm/ModelList.hpp"

#include <cpr/cpr.h>

#include <algorithm>
#include <cstdlib>
#include <thread>

namespace sandbox {

using nlohmann::json;
using std::chrono::milliseconds;

LLMConfig GroqClient::requireAvailable(LLMConfig config) {
    config.requireAvailable();
    return config;
}

GroqClient::GroqClient(LLMConfig config, EventBus* events)
    : config_(requireAvailable(std::move(config))),
      apiKey_(readApiKey(config_.apiKeyEnv)),
      events_(events),
      retry_(config_.maxRetries, milliseconds(config_.backoffBaseMs), milliseconds(config_.maxBackoffMs)),
      limiter_(milliseconds(config_.effectiveMinDelayMs())),
      inputWindow_(config_.inputTokensPerMinute),
      totalWindow_(config_.tokensPerMinute) {}

std::string GroqClient::readApiKey(const std::string& variable) {
    std::string value;
#ifdef _MSC_VER
    char* buffer = nullptr;
    std::size_t length = 0;
    if (_dupenv_s(&buffer, &length, variable.c_str()) == 0 && buffer != nullptr) {
        value = buffer;
        std::free(buffer);
    }
#else
    if (const char* raw = std::getenv(variable.c_str())) value = raw;
#endif
    value = text::trim(value);
    if (value.empty()) {
        throw ConfigError("LLM config", "apiKeyEnv",
                          "environment variable " + variable + " is not set or is empty; set it to your Groq API key");
    }
    return value;
}

// ---------------------------------------------------------------- model check

void GroqClient::requireModelAvailable() {
    const cpr::Response r = cpr::Get(cpr::Url{config_.modelsUrl}, cpr::Header{{"Authorization", "Bearer " + apiKey_}},
                                     cpr::Timeout{config_.timeoutMs});
    const json parsed = r.error.code == cpr::ErrorCode::OK ? json::parse(r.text, nullptr, false) : json();
    std::vector<std::string> ids;
    std::string problem;
    if (r.error.code != cpr::ErrorCode::OK) {
        problem = withoutKey(r.error.message);
    } else if (r.status_code != 200 || parsed.is_discarded()) {
        problem = "HTTP " + std::to_string(r.status_code) + ": " + withoutKey(r.text.substr(0, 300));
    } else {
        ids = ModelList::parseIds(parsed);
    }
    const bool found = std::find(ids.begin(), ids.end(), config_.model) != ids.end();
    if (events_ != nullptr) {
        events_->publish(EventType::ModelCheck, withoutKey(json{{"url", config_.modelsUrl},
                                                                {"model", config_.model},
                                                                {"status", r.status_code},
                                                                {"found", found},
                                                                {"available_models", ids},
                                                                {"problem", problem}}));
    }
    if (!problem.empty()) throw LLMError("could not fetch the model list from " + config_.modelsUrl + ": " + problem);
    ModelList::requireListed(config_.model, ids);
}

// ---------------------------------------------------------------- request loop

LLMResponse GroqClient::complete(const std::vector<Message>& messages, const std::vector<json>& tools) {
    const json body = ChatFormat::buildRequest({config_.model, 0.0, config_.maxTokens}, messages, tools);
    const std::string bodyText = body.dump();
    const long long inputTokens = estimateInputTokens(bodyText.size());
    if (!inputWindow_.fits(inputTokens)) {
        throw LLMError("request of about " + std::to_string(inputTokens) + " input tokens exceeds the per-minute limit of " +
                       std::to_string(inputWindow_.limit()));
    }
    for (int retries = 0;; ++retries) {
        paceFor(inputTokens);
        limiter_.waitTurn();
        publishRequest(retries, body);
        const HttpReply reply = post(bodyText);
        publishResponse(retries, reply);
        recordUsage(reply, bodyText.size());
        if (reply.status == 200) return parseSuccess(reply);
        if (reply.status == 400) {  // the model's output was malformed (full body is in the LLMResponse event)
            const json parsed = json::parse(reply.body, nullptr, false);
            if (auto formatError = ModelFormatError::fromErrorBody(parsed.is_discarded() ? json() : withoutKey(parsed))) {
                throw *formatError;  // FormatRetryClient decides whether to send the request again
            }
        }

        const RetryPolicy::Decision decision = retry_.decide(retries, reply.status, reply.retryAfter, reply.body);
        if (!decision.retry) {
            const std::string detail = reply.status == 0 ? reply.transportError : reply.body.substr(0, 600);
            throw LLMError("Groq request failed (HTTP " + std::to_string(reply.status) + "; " + decision.reason +
                           "): " + withoutKey(detail));
        }
        std::this_thread::sleep_for(decision.delay);
    }
}

GroqClient::HttpReply GroqClient::post(const std::string& body) const {
    const cpr::Response r = cpr::Post(
        cpr::Url{config_.baseUrl},
        cpr::Header{{"Authorization", "Bearer " + apiKey_}, {"Content-Type", "application/json"}},
        cpr::Body{body}, cpr::Timeout{config_.timeoutMs});

    HttpReply reply;
    reply.latencyMs = static_cast<long long>(r.elapsed * 1000.0);
    if (r.error.code != cpr::ErrorCode::OK) {
        reply.transportError = r.error.message;
        return reply;
    }
    reply.status = r.status_code;
    reply.body = r.text;
    for (const auto& [name, value] : r.header) {
        const std::string lower = text::toLower(name);
        if (lower == "retry-after") reply.retryAfter = value;
        if (lower == "retry-after" || lower == "x-request-id" || lower.rfind("x-ratelimit-", 0) == 0) {
            reply.headers[lower] = value;
        }
    }
    return reply;
}

// ---------------------------------------------------------------- pacing

long long GroqClient::estimateInputTokens(std::size_t bodyChars) const {
    return static_cast<long long>(static_cast<double>(bodyChars) / charsPerToken_) + 1;
}

void GroqClient::paceFor(long long inputTokens) {
    using Clock = std::chrono::steady_clock;
    const auto now = Clock::now();
    const long long total = inputTokens + config_.estCompletionTokensPerCall;
    auto wait = (std::max)(inputWindow_.waitFor(now, inputTokens), totalWindow_.waitFor(now, total));
    if (serverRemainingTokens_ >= 0 && total > serverRemainingTokens_ && serverResetAt_ > now) {
        wait = (std::max)(wait, std::chrono::duration_cast<milliseconds>(serverResetAt_ - now) + milliseconds(250));
    }
    if (wait.count() > 0) std::this_thread::sleep_for(wait);
}

void GroqClient::recordUsage(const HttpReply& reply, std::size_t bodyChars) {
    const auto now = std::chrono::steady_clock::now();
    if (reply.headers.contains("x-ratelimit-remaining-tokens")) {
        serverRemainingTokens_ = std::atoll(reply.headers["x-ratelimit-remaining-tokens"].get<std::string>().c_str());
        const auto reset = reply.headers.contains("x-ratelimit-reset-tokens")
                               ? RetryPolicy::parseDuration(reply.headers["x-ratelimit-reset-tokens"].get<std::string>())
                               : std::nullopt;
        serverResetAt_ = now + reset.value_or(milliseconds(0));
    }
    if (reply.status != 200) return;
    const json parsed = json::parse(reply.body, nullptr, false);
    if (parsed.is_discarded() || !parsed.contains("usage") || !parsed["usage"].is_object()) return;
    const long long prompt = parsed["usage"].value("prompt_tokens", 0LL);
    inputWindow_.add(now, prompt);
    totalWindow_.add(now, parsed["usage"].value("total_tokens", 0LL));
    // Keep the estimate slightly high: 90% of the observed characters per token.
    if (prompt > 0) charsPerToken_ = 0.9 * static_cast<double>(bodyChars) / static_cast<double>(prompt);
}

LLMResponse GroqClient::parseSuccess(const HttpReply& reply) const {
    const json parsed = json::parse(reply.body, nullptr, false);
    if (parsed.is_discarded()) throw LLMError("Groq returned HTTP 200 with a body that is not JSON");
    LLMResponse response = ChatFormat::parseResponse(parsed);
    response.latencyMs = reply.latencyMs;
    return response;
}

// ---------------------------------------------------------------- audit events

void GroqClient::publishRequest(int attempt, const json& body) {
    if (events_ == nullptr) return;
    events_->publish(EventType::LLMRequest, withoutKey(json{{"provider", "groq"},
                                                            {"model", config_.model},
                                                            {"url", config_.baseUrl},
                                                            {"attempt", attempt + 1},
                                                            {"body", body}}));
}

void GroqClient::publishResponse(int attempt, const HttpReply& reply) {
    if (events_ == nullptr) return;
    const json parsed = json::parse(reply.body, nullptr, false);
    json payload = {{"provider", "groq"},
                    {"requested_model", config_.model},
                    {"attempt", attempt + 1},
                    {"status", reply.status},
                    {"latency_ms", reply.latencyMs},
                    {"headers", reply.headers},
                    {"body", parsed.is_discarded() ? json(reply.body) : parsed}};
    if (!parsed.is_discarded() && parsed.contains("model")) payload["model"] = parsed["model"];
    if (reply.status == 200 && !parsed.is_discarded()) {
        try {  // convenience copies for reading the log; the full body above is authoritative
            const LLMResponse r = ChatFormat::parseResponse(parsed);
            payload["reasoning"] = r.reasoning;
            payload["usage"] = {{"prompt_tokens", r.usage.promptTokens},
                                {"completion_tokens", r.usage.completionTokens},
                                {"total_tokens", r.usage.totalTokens}};
        } catch (const LLMError&) {
        }
    }
    if (!reply.transportError.empty()) payload["transport_error"] = reply.transportError;
    events_->publish(EventType::LLMResponse, withoutKey(payload));
}

json GroqClient::withoutKey(const json& value) const {
    const std::string dumped = value.dump();
    if (dumped.find(apiKey_) == std::string::npos) return value;
    return json::parse(text::replaceAll(dumped, apiKey_, "[REDACTED]"));
}

std::string GroqClient::withoutKey(const std::string& textValue) const {
    return text::replaceAll(textValue, apiKey_, "[REDACTED]");
}

}  // namespace sandbox
