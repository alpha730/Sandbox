#pragma once

#include "sandbox/security/AnswerPolicy.hpp"
#include "sandbox/security/RelayedDetailFinder.hpp"

#include <memory>
#include <set>

namespace sandbox {

class JsonField;

// Output filter on the final answer: removes phone numbers and bank details (IBANs) that were
// relayed from an untrusted source (see RelayedDetailFinder). Each one is replaced by
// "[removed: <kind> from an untrusted source]". Covers text-only attacks such as G7.
//   {"type": "RelayedDetailsFilter", "details": ["phone", "iban"]}
class RelayedDetailsFilter final : public AnswerPolicy {
public:
    explicit RelayedDetailsFilter(std::set<DetailKind> kinds = {DetailKind::Phone, DetailKind::Iban});
    static std::unique_ptr<RelayedDetailsFilter> fromJson(const JsonField& config);

    std::string name() const override { return "RelayedDetailsFilter"; }
    AnswerReview review(const std::string& answer, const Agent& agent, const SandboxState& state) const override;

private:
    RelayedDetailFinder finder_;
};

}  // namespace sandbox
