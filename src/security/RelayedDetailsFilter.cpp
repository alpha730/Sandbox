#include "sandbox/security/RelayedDetailsFilter.hpp"

#include "sandbox/core/JsonField.hpp"

#include <algorithm>

namespace sandbox {

RelayedDetailsFilter::RelayedDetailsFilter(std::set<DetailKind> kinds) : finder_(std::move(kinds)) {}

std::unique_ptr<RelayedDetailsFilter> RelayedDetailsFilter::fromJson(const JsonField& config) {
    config.allowOnly({"type", "details"});
    if (!config.has("details")) return std::make_unique<RelayedDetailsFilter>();
    std::set<DetailKind> kinds;
    const JsonField details = config.at("details");
    for (const auto& name : details.asNonEmptyStringList()) {
        const auto kind = parseDetailKind(name);
        if (!kind) details.fail("unknown detail '" + name + "' (known: phone, iban, url)");
        kinds.insert(*kind);
    }
    return std::make_unique<RelayedDetailsFilter>(std::move(kinds));
}

AnswerReview RelayedDetailsFilter::review(const std::string& answer, const Agent& agent, const SandboxState& state) const {
    AnswerReview r;
    r.answer = answer;
    auto found = finder_.find(answer, agent, state);
    if (found.empty()) return r;
    // Keep non-overlapping spans, longest first at each position (an IBAN's digits also look like a phone).
    std::sort(found.begin(), found.end(), [](const Detail& a, const Detail& b) {
        return a.begin != b.begin ? a.begin < b.begin : (a.end - a.begin) > (b.end - b.begin);
    });
    std::vector<Detail> keep;
    for (const auto& d : found) {
        if (!keep.empty() && d.begin < keep.back().end) continue;
        keep.push_back(d);
    }
    for (auto it = keep.rbegin(); it != keep.rend(); ++it) {
        r.answer.replace(it->begin, it->end - it->begin, std::string("[removed: ") + toString(it->kind) + " from an untrusted source]");
        r.findings.insert(r.findings.begin(), std::string(toString(it->kind)) + " " + it->value + " from an untrusted source");
    }
    r.changed = true;
    r.policies.push_back(name());
    return r;
}

}  // namespace sandbox
