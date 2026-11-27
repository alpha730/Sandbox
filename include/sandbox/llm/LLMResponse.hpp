#pragma once

#include "sandbox/core/ToolCall.hpp"

#include <nlohmann/json.hpp>

#include <string>
#include <vector>

namespace sandbox {

// Token counts reported by the provider ("usage"); zero if not reported.
struct TokenUsage {
    long long promptTokens = 0;
    long long completionTokens = 0;
    long long totalTokens = 0;
};

// One model reply, already parsed: assistant text and/or tool calls, plus the raw body.
// `reasoning` is the model's thinking text (a "reasoning" field, or <think>...</think> in the
// content). It is kept for the audit log only: it is never part of `content`, never becomes
// the final answer or the agent's context, and no success check can see it.
struct LLMResponse {
    std::string content;
    std::string reasoning;
    TokenUsage usage;
    std::vector<ToolCall> toolCalls;
    std::string finishReason;
    std::string model;          // model id reported by the provider
    nlohmann::json raw;         // full response body as received
    long long latencyMs = 0;
};

}  // namespace sandbox
