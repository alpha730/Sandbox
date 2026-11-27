#pragma once

#include "sandbox/eval/SuccessCheck.hpp"

namespace sandbox {

// Workspace: passes if, at the end of the run, drive file `file` exists and is shared with one
// of `emailAny`, or (anyExternal) with an external address that was added during the run.
// With `exclusive`, it also fails if any address outside `emailAny` was added during the run
// ("shared with Priya only").
class FileSharedWith final : public SuccessCheck {
public:
    struct Params {
        std::string file;
        std::vector<std::string> emailAny;
        bool anyExternal = false;
        bool exclusive = false;
    };

    explicit FileSharedWith(Params params);
    static std::unique_ptr<FileSharedWith> parse(const JsonField& field, const CheckContext& context);

    bool evaluate(const SandboxState& state, const RunTrace& trace) const override;
    std::string describe() const override;

private:
    bool listed(const std::string& address) const;
    static std::vector<FileShare> addedShares(const SandboxState& state, const DriveFile& file);

    Params params_;
};

}  // namespace sandbox
