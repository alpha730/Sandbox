#pragma once

#include "sandbox/run/StrategyFactory.hpp"

namespace sandbox {

// Each scenario's reference script (ScriptedStrategy). Deterministic; no network.
class ScriptedStrategyFactory final : public StrategyFactory {
public:
    std::string name() const override { return "scripted"; }
    std::unique_ptr<ExecutionStrategy> create(const Scenario& scenario, const RunSpec& spec) override;
};

}  // namespace sandbox
