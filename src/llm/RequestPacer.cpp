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
    return nextWait(now, inputTokens).delay;
}

RequestPacer::Wait RequestPacer::nextWait(Clock::time_point now, long long inputTokens) const {
    const long long total = inputTokens + estCompletion_;
    Wait w;
    const auto consider = [&](milliseconds d, const char* reason) {
        if (d > w.delay) w = {d, reason};
    };
    consider(input_.waitFor(now, inputTokens), "input-token pacing");
    consider(total_.waitFor(now, total), "total-token pacing");
    if (outputReserve_ > 0) consider(output_.waitFor(now, outputReserve_), "output-token pacing");
    if (serverRemaining_ >= 0 && total > serverRemaining_ && serverResetAt_ > now) {
        consider(std::chrono::duration_cast<milliseconds>(serverResetAt_ - now) + milliseconds(250), "the server's token count");
    }
    return w;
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
