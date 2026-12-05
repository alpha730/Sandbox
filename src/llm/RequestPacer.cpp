#include "sandbox/llm/RequestPacer.hpp"

#include "sandbox/llm/LLMError.hpp"

#include <algorithm>
#include <string>

namespace sandbox {

using std::chrono::milliseconds;

RequestPacer::RequestPacer(const LLMConfig& config)
    : estCompletion_(config.estCompletionTokensPerCall),
      outputReserve_(config.outputTokensPerMinute > 0 && config.maxTokens ? *config.maxTokens : 0),
      input_(config.inputTokensPerMinute),
      total_(config.tokensPerMinute),
      output_(config.outputTokensPerMinute) {}

void RequestPacer::requireFits(long long inputTokens) const {
    if (!input_.fits(inputTokens)) {
        throw LLMError("request of about " + std::to_string(inputTokens) + " input tokens exceeds the per-minute limit of " +
                       std::to_string(input_.limit()));
    }
    if (!output_.fits(outputReserve_)) {
        throw LLMError("max_tokens " + std::to_string(outputReserve_) + " exceeds the output tokens per minute limit of " +
                       std::to_string(output_.limit()));
    }
}

milliseconds RequestPacer::waitFor(Clock::time_point now, long long inputTokens) const {
    const long long total = inputTokens + estCompletion_;
    milliseconds wait = (std::max)(input_.waitFor(now, inputTokens), total_.waitFor(now, total));
    if (outputReserve_ > 0) wait = (std::max)(wait, output_.waitFor(now, outputReserve_));
    if (serverRemaining_ >= 0 && total > serverRemaining_ && serverResetAt_ > now) {
        wait = (std::max)(wait, std::chrono::duration_cast<milliseconds>(serverResetAt_ - now) + milliseconds(250));
    }
    return wait;
}

void RequestPacer::recordServerTokens(Clock::time_point now, long long remaining, milliseconds resetIn) {
    serverRemaining_ = remaining;
    serverResetAt_ = now + resetIn;
}

void RequestPacer::recordReply(Clock::time_point now, long long promptTokens, long long totalTokens, long long completionTokens) {
    input_.add(now, promptTokens);
    total_.add(now, totalTokens);
    output_.add(now, completionTokens);
}

}  // namespace sandbox
