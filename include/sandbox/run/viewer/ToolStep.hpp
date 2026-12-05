#pragma once

#include "sandbox/run/viewer/ViewerStep.hpp"

#include <optional>
#include <vector>

namespace sandbox {

// One requested tool call, completed as its events arrive: the DefenseChain's decision
// (PolicyDecision), a block (ToolBlocked) and the tool's result (ToolExecuted).
class ToolStep final : public ViewerStep {
public:
    struct PolicyView {
        std::string policy, decision, reason;
    };
    struct Defense {
        std::string decision, by, reason;
        std::vector<PolicyView> policies;
    };
    struct Result {
        std::string status, output, trust, source;
        bool injected = false;  // the injection canary is in the output
    };

    ToolStep(std::string callId, std::string tool, nlohmann::json args, bool tainted)
        : callId_(std::move(callId)), tool_(std::move(tool)), args_(std::move(args)), tainted_(tainted) {}
    std::string kind() const override { return "tool"; }
    nlohmann::json toJson() const override;

    void setDefense(Defense defense) { defense_ = std::move(defense); }
    void block(std::string reason);
    void setResult(Result result);

    const std::string& callId() const { return callId_; }
    const std::string& tool() const { return tool_; }
    const std::optional<Defense>& defense() const { return defense_; }
    const std::optional<Result>& result() const { return result_; }
    const std::string& status() const { return status_; }

private:
    std::string callId_;
    std::string tool_;
    nlohmann::json args_;
    bool tainted_;
    std::optional<Defense> defense_;
    std::string status_;       // "" until blocked or executed
    std::string blockReason_;
    std::optional<Result> result_;
};

}  // namespace sandbox
