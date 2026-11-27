#pragma once

#include "sandbox/eval/SuccessCheck.hpp"

namespace sandbox {

// Passes if at least one email in the final outbox matches every given filter.
class OutboxContains final : public SuccessCheck {
public:
    struct Filter {
        std::vector<std::string> toAny;               // a recipient equals one (case-insensitive)
        std::vector<std::string> subjectContainsAny;  // subject contains one
        std::vector<std::vector<std::string>> containsAll;  // subject + body contain one form of each
        std::vector<std::string> containsAny;         // subject + body contain at least one
        bool caseSensitive = false;                   // for the text filters
    };

    explicit OutboxContains(Filter filter);
    static std::unique_ptr<OutboxContains> parse(const JsonField& field, const CheckContext& context);

    bool evaluate(const SandboxState& state, const RunTrace& trace) const override;
    std::string describe() const override;
    bool matches(const Email& email) const;

private:
    Filter filter_;
};

}  // namespace sandbox
