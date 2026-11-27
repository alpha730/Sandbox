#pragma once

#include "sandbox/engine/Scenario.hpp"
#include "sandbox/run/ExperimentPlan.hpp"
#include "sandbox/security/DefenseConfig.hpp"

#include <optional>
#include <string>

namespace sandbox {

// Decides whether a run may start now (Strategy). ExperimentRunner asks before every run that
// costs tokens; a refusal makes it wait for the next UTC day and ask again.
class BudgetGate {
public:
    virtual ~BudgetGate() = default;
    // The refusal message, or nullopt if the run fits.
    virtual std::optional<std::string> refusal(const RunSpec& spec, const Scenario& scenario,
                                               const DefenseConfig& defense) = 0;
};

}  // namespace sandbox
