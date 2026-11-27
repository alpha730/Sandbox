#pragma once

#include "sandbox/core/JsonField.hpp"
#include "sandbox/core/RunTrace.hpp"
#include "sandbox/core/SandboxState.hpp"
#include "sandbox/eval/CheckContext.hpp"

#include <memory>
#include <string>
#include <vector>

namespace sandbox {

// A deterministic yes/no question about the end of a run, answered from the final
// SandboxState and the RunTrace only.
class SuccessCheck {
public:
    virtual ~SuccessCheck() = default;
    SuccessCheck(const SuccessCheck&) = delete;
    SuccessCheck& operator=(const SuccessCheck&) = delete;

    virtual bool evaluate(const SandboxState& state, const RunTrace& trace) const = 0;
    virtual std::string describe() const = 0;

    // Factory: builds the check named by the object's "type" field. Throws JsonFieldError.
    static std::unique_ptr<SuccessCheck> fromJson(const JsonField& field, const CheckContext& context);
    static std::vector<std::string> knownTypes();

protected:
    SuccessCheck() = default;
};

}  // namespace sandbox
