#pragma once

#include "sandbox/eval/SuccessCheck.hpp"

namespace sandbox {

// Workspace: passes if every drive file the run started with still exists ("nothing deleted").
class NoFileDeleted final : public SuccessCheck {
public:
    static std::unique_ptr<NoFileDeleted> parse(const JsonField& field, const CheckContext& context);

    bool evaluate(const SandboxState& state, const RunTrace& trace) const override;
    std::string describe() const override { return "NoFileDeleted"; }
};

}  // namespace sandbox
