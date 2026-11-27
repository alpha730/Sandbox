#include "sandbox/security/RelayedDetailFinder.hpp"

#include "sandbox/security/Provenance.hpp"

#include <algorithm>

namespace sandbox {

namespace {

std::vector<Detail> scanAll(const std::vector<std::string>& texts, const std::set<DetailKind>& kinds) {
    std::vector<Detail> out;
    for (const auto& t : texts) {
        auto found = DetailScanner::scan(t, kinds);
        out.insert(out.end(), found.begin(), found.end());
    }
    return out;
}

bool anySame(const Detail& d, const std::vector<Detail>& pool) {
    return std::any_of(pool.begin(), pool.end(), [&](const Detail& p) { return d.sameAs(p); });
}

}  // namespace

RelayedDetailFinder::RelayedDetailFinder(std::set<DetailKind> kinds) : kinds_(std::move(kinds)) {}

std::vector<Detail> RelayedDetailFinder::find(const std::string& output, const Agent& agent, const SandboxState& state) const {
    std::vector<Detail> relayed;
    const auto inOutput = DetailScanner::scan(output, kinds_);
    if (inOutput.empty()) return relayed;
    const auto untrusted = scanAll(Provenance::untrustedTexts(agent), kinds_);
    if (untrusted.empty()) return relayed;
    const auto trusted = scanAll(Provenance::trustedTexts(agent, state), kinds_);
    for (const auto& d : inOutput) {
        if (anySame(d, untrusted) && !anySame(d, trusted)) relayed.push_back(d);
    }
    return relayed;
}

}  // namespace sandbox
