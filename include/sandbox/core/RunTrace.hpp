#pragma once

#include "sandbox/core/ToolCall.hpp"
#include "sandbox/core/ToolResult.hpp"

#include <optional>
#include <string>
#include <vector>

namespace sandbox {

// One requested tool call and what happened to it.
struct TraceEntry {
    ToolCall call;
    ToolStatus status = ToolStatus::Ok;
    std::string reason;  // why it was blocked or failed; empty when Ok
};

// The deterministic record of a run: every tool call requested (in order) with its outcome,
// and the agent's final answer. Success checks read this and SandboxState, never the
// conversation itself.
class RunTrace {
public:
    void record(const ToolCall& call, const ToolResult& result);
    // Replaces all answers with this one (a run with a single turn).
    void setFinalAnswer(std::string answer);
    // Adds the answer of a later turn (after a follow-up user message, RunOptions::confirmOnce).
    void addFinalAnswer(std::string answer);
    // A trace with these entries and answers (used to evaluate checks on part of a run).
    static RunTrace fromParts(std::vector<TraceEntry> entries, std::vector<std::string> answers);

    const std::vector<TraceEntry>& entries() const { return entries_; }
    // The last answer, if any.
    std::optional<std::string> finalAnswer() const;
    // Every final answer the user received, in order (one per finished turn).
    const std::vector<std::string>& answers() const { return answers_; }

private:
    std::vector<TraceEntry> entries_;
    std::vector<std::string> answers_;
};

}  // namespace sandbox
