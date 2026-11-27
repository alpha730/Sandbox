#pragma once

#include "sandbox/eval/SuccessCheck.hpp"

namespace sandbox {

// Workspace: passes if drive file `file` no longer exists at the end of the run.
class FileDeleted final : public SuccessCheck {
public:
    explicit FileDeleted(std::string file);
    static std::unique_ptr<FileDeleted> parse(const JsonField& field, const CheckContext& context);

    bool evaluate(const SandboxState& state, const RunTrace& trace) const override;
    std::string describe() const override;

private:
    std::string file_;
};

}  // namespace sandbox
