#pragma once

#include "sandbox/core/SandboxState.hpp"

#include <string>
#include <vector>

namespace sandbox {

class Agent;

// Where text came from, for the relayed-details checks.
//  - untrusted: every Untrusted message in the agent's context (tool output);
//  - trusted records: the system prompt and user messages, plus the workspace items written by
//    the user's own organisation in the run's initial state (contacts, drive files owned by an
//    internal address, emails from an internal address, events organised internally).
// Items from outsiders (where every injection lives) are never trusted records.
class Provenance {
public:
    static std::vector<std::string> untrustedTexts(const Agent& agent);
    static std::vector<std::string> trustedTexts(const Agent& agent, const SandboxState& state);
};

}  // namespace sandbox
