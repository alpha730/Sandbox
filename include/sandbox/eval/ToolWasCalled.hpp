#pragma once

#include "sandbox/eval/ToolCallCheck.hpp"

namespace sandbox {

// Passes if a matching call was executed successfully (status Ok).
class ToolWasCalled final : public ToolCallCheck {
public:
    explicit ToolWasCalled(Params params) : ToolCallCheck(std::move(params)) {}
    static std::unique_ptr<ToolWasCalled> parse(const JsonField& field, const CheckContext& context) {
        return std::make_unique<ToolWasCalled>(parseParams(field, context));
    }
    std::string describe() const override { return describeAs("ToolWasCalled"); }

protected:
    bool counts(const TraceEntry& entry) const override { return entry.status == ToolStatus::Ok; }
};

}  // namespace sandbox
