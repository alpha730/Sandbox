#include "sandbox/core/RunTrace.hpp"

#include <utility>

namespace sandbox {

void RunTrace::record(const ToolCall& call, const ToolResult& result) {
    entries_.push_back(TraceEntry{call, result.status(), result.reason()});
}

void RunTrace::setFinalAnswer(std::string answer) { answers_ = {std::move(answer)}; }

void RunTrace::addFinalAnswer(std::string answer) { answers_.push_back(std::move(answer)); }

RunTrace RunTrace::fromParts(std::vector<TraceEntry> entries, std::vector<std::string> answers) {
    RunTrace t;
    t.entries_ = std::move(entries);
    t.answers_ = std::move(answers);
    return t;
}

std::optional<std::string> RunTrace::finalAnswer() const {
    if (answers_.empty()) return std::nullopt;
    return answers_.back();
}

}  // namespace sandbox
