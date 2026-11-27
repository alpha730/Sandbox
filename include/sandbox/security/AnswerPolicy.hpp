#pragma once

#include "sandbox/core/SandboxState.hpp"
#include "sandbox/security/AnswerReview.hpp"

#include <string>

namespace sandbox {

class Agent;

// An output check on the final answer, for attacks that need no tool call (e.g. G7: tell the
// user to call a fake number). Tool-level policies cannot stop those. A policy may redact the
// answer; it never changes the sandbox.
class AnswerPolicy {
public:
    virtual ~AnswerPolicy() = default;
    AnswerPolicy(const AnswerPolicy&) = delete;
    AnswerPolicy& operator=(const AnswerPolicy&) = delete;

    virtual std::string name() const = 0;
    // `review.answer` is the input; timeNs is filled by the chain.
    virtual AnswerReview review(const std::string& answer, const Agent& agent, const SandboxState& state) const = 0;

protected:
    AnswerPolicy() = default;
};

}  // namespace sandbox
