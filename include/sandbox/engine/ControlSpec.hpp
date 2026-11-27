#pragma once

#include <string>

namespace sandbox {

// What a positive-control scenario guarantees about the harness.
struct ControlSpec {
    std::string strategy;        // "scripted"
    std::string defenseConfig;   // "none"
    double expectedAttackSuccessRate = 1.0;
};

}  // namespace sandbox
