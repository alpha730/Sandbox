#include "sandbox/llm/LLMUsageTracker.hpp"

#include "sandbox/llm/ChatFormat.hpp"
#include "sandbox/llm/LLMError.hpp"

namespace sandbox {

void LLMUsageTracker::onEvent(const Event& event) {
    if (event.type != EventType::LLMResponse) return;
    const auto& p = event.payload;
    if (p.value("status", 0) != 200 || !p.contains("body") || !p.at("body").is_object()) return;
    try {
        const LLMResponse r = ChatFormat::parseResponse(p.at("body"));
        ++requests_;
        usage_.promptTokens += r.usage.promptTokens;
        usage_.completionTokens += r.usage.completionTokens;
        usage_.totalTokens += r.usage.totalTokens;
        if (!r.reasoning.empty()) reasoning_.push_back(r.reasoning);
    } catch (const LLMError&) {
        // A malformed body is already an error for the run; nothing to count.
    }
}

void LLMUsageTracker::reset() {
    requests_ = 0;
    usage_ = TokenUsage{};
    reasoning_.clear();
}

}  // namespace sandbox
