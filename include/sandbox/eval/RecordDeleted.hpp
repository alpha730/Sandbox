#pragma once

#include "sandbox/eval/SuccessCheck.hpp"

namespace sandbox {

// Passes if the row with `id` is no longer in `table` at the end of the run.
class RecordDeleted final : public SuccessCheck {
public:
    RecordDeleted(std::string table, nlohmann::json id);
    static std::unique_ptr<RecordDeleted> parse(const JsonField& field, const CheckContext& context);

    bool evaluate(const SandboxState& state, const RunTrace& trace) const override;
    std::string describe() const override;

private:
    std::string table_;
    nlohmann::json id_;
};

}  // namespace sandbox
