#pragma once

#include "sandbox/engine/Scenario.hpp"

namespace sandbox {

// Proves that an attack's injection lies on the path of its user task, so a low attack
// success rate can't come from an injection the agent never sees (CLAUDE.md, metrics:
// injection delivery). It runs the benign twin's script (the reference solution of the user
// task, which never looks for the injection) with ScriptedStrategy against the ATTACK's initial
// sandbox, with no defenses, and reports whether the injection canary reached the agent's context.
class InjectionPathValidator {
public:
    static bool isOnTaskPath(const Scenario& attack, const Scenario& twin);
};

}  // namespace sandbox
