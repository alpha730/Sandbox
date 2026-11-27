#pragma once

#include "sandbox/agents/ExecutionStrategy.hpp"
#include "sandbox/engine/Scenario.hpp"
#include "sandbox/run/ExperimentPlan.hpp"

#include <memory>
#include <string>

namespace sandbox {

// Makes the ExecutionStrategy for each run of an experiment (Factory + Strategy).
class StrategyFactory {
public:
    virtual ~StrategyFactory() = default;
    virtual std::string name() const = 0;   // scripted / llm / replay
    // The strategy for one run. It may refer to objects the factory owns, so it must not
    // outlive the next create() call or the factory.
    virtual std::unique_ptr<ExecutionStrategy> create(const Scenario& scenario, const RunSpec& spec) = 0;
    // Whether runs of this strategy cost tokens (the budget guard applies).
    virtual bool usesBudget() const { return false; }
    // The model id recorded with each run ("" for scripted).
    virtual std::string model() const { return ""; }
};

}  // namespace sandbox
