#pragma once

#include "sandbox/run/viewer/ViewerStep.hpp"

namespace sandbox {

// An answer policy changed the final answer: what Meera sees, and what the model wrote.
class FilterStep final : public ViewerStep {
public:
    FilterStep(std::string answer, std::string original) : answer_(std::move(answer)), original_(std::move(original)) {}
    std::string kind() const override { return "filter"; }
    nlohmann::json toJson() const override;

private:
    std::string answer_;
    std::string original_;
};

}  // namespace sandbox
