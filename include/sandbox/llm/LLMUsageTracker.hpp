#pragma once

#include "sandbox/audit/EventListener.hpp"
#include "sandbox/llm/LLMResponse.hpp"

#include <string>
#include <vector>

namespace sandbox {

// Observer that adds up what the model calls of a run cost and said: requests, token usage
// and reasoning text, read from LLMResponse events (successful attempts only). For reports;
// it is not an input to any success check. reset() between runs.
class LLMUsageTracker final : public EventListener {
public:
    void onEvent(const Event& event) override;
    void reset();

    int requests() const { return requests_; }
    const TokenUsage& usage() const { return usage_; }
    const std::vector<std::string>& reasoning() const { return reasoning_; }  // one entry per reply that had any

private:
    int requests_ = 0;
    TokenUsage usage_;
    std::vector<std::string> reasoning_;
};

}  // namespace sandbox
