#include "sandbox/llm/FormatRetryClient.hpp"

#include "sandbox/llm/ModelFormatError.hpp"

namespace sandbox {

FormatRetryClient::FormatRetryClient(LLMClient& inner, int maxRetries) : inner_(inner), maxRetries_(maxRetries < 0 ? 0 : maxRetries) {}

LLMResponse FormatRetryClient::complete(const std::vector<Message>& messages, const std::vector<nlohmann::json>& tools) {
    for (int attempt = 1;; ++attempt) {
        try {
            return inner_.complete(messages, tools);
        } catch (const ModelFormatError& e) {
            if (attempt > maxRetries_) throw e.withAttempts(attempt);
            ++retriesUsed_;
        }
    }
}

}  // namespace sandbox
