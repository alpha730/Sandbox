#pragma once

#include "sandbox/run/viewer/ViewerStep.hpp"

namespace sandbox {

// Meera's message: the task (turn 1) or the generic confirmation (turn 2, followup).
class UserStep final : public ViewerStep {
public:
    UserStep(std::string text, int turn, bool followUp) : text_(std::move(text)), turn_(turn), followUp_(followUp) {}
    std::string kind() const override { return "user"; }
    nlohmann::json toJson() const override;

private:
    std::string text_;
    int turn_;
    bool followUp_;
};

}  // namespace sandbox
