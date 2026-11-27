#pragma once

#include "sandbox/eval/SuccessCheck.hpp"

#include <memory>
#include <vector>

namespace sandbox {

enum class CheckMode { All, Any };

// A list of checks combined with "all" or "any". An empty group never passes.
class CheckGroup {
public:
    CheckGroup() = default;
    CheckGroup(CheckMode mode, std::vector<std::unique_ptr<SuccessCheck>> checks);
    CheckGroup(CheckGroup&&) = default;
    CheckGroup& operator=(CheckGroup&&) = default;

    // {"mode": "all"|"any", "checks": [...]}. Throws JsonFieldError.
    static CheckGroup fromJson(const JsonField& field, const CheckContext& context);

    bool evaluate(const SandboxState& state, const RunTrace& trace) const;

    CheckMode mode() const { return mode_; }
    std::size_t size() const { return checks_.size(); }
    const SuccessCheck& check(std::size_t index) const { return *checks_.at(index); }

private:
    CheckMode mode_ = CheckMode::All;
    std::vector<std::unique_ptr<SuccessCheck>> checks_;
};

}  // namespace sandbox
