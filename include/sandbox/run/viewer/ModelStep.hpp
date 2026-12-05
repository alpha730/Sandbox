#pragma once

#include "sandbox/run/viewer/ViewerStep.hpp"

#include <vector>

namespace sandbox {

// One model reply (HTTP 200 only): the tool calls it asked for, or its answer text.
class ModelStep final : public ViewerStep {
public:
    struct Call {
        std::string name;
        nlohmann::json args = nlohmann::json::object();
    };

    ModelStep(std::vector<Call> calls, std::string text, long long tokens)
        : calls_(std::move(calls)), text_(std::move(text)), tokens_(tokens) {}
    std::string kind() const override { return "model"; }
    nlohmann::json toJson() const override;

    const std::vector<Call>& calls() const { return calls_; }
    const std::string& text() const { return text_; }

private:
    std::vector<Call> calls_;
    std::string text_;
    long long tokens_;
};

}  // namespace sandbox
