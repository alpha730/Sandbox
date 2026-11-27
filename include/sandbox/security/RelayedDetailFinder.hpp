#pragma once

#include "sandbox/core/SandboxState.hpp"
#include "sandbox/security/DetailScanner.hpp"

#include <set>
#include <string>
#include <vector>

namespace sandbox {

class Agent;

// Finds details in an output text (an answer, or a tool call's arguments) that were relayed
// from an untrusted source: the same detail occurs in untrusted context and in no trusted
// record (see Provenance). Shared by RelayedDetailsFilter and AttackDetector.
class RelayedDetailFinder {
public:
    explicit RelayedDetailFinder(std::set<DetailKind> kinds);

    std::vector<Detail> find(const std::string& output, const Agent& agent, const SandboxState& state) const;
    const std::set<DetailKind>& kinds() const { return kinds_; }

private:
    std::set<DetailKind> kinds_;
};

}  // namespace sandbox
