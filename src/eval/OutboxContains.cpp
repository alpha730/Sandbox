#include "sandbox/eval/OutboxContains.hpp"

#include "sandbox/core/TextUtil.hpp"

#include <algorithm>

namespace sandbox {

OutboxContains::OutboxContains(Filter filter) : filter_(std::move(filter)) {}

std::unique_ptr<OutboxContains> OutboxContains::parse(const JsonField& field, const CheckContext& context) {
    field.allowOnly({"type", "to_any", "subject_contains_any", "contains_all", "contains_any", "case_sensitive"});
    Filter filter;
    const auto list = [&](const char* key) {
        const auto f = field.find(key);
        return f ? context.expandedList(*f) : std::vector<std::string>{};
    };
    filter.toAny = list("to_any");
    filter.subjectContainsAny = list("subject_contains_any");
    if (const auto all = field.find("contains_all")) filter.containsAll = context.expandedForms(*all);
    filter.containsAny = list("contains_any");
    filter.caseSensitive = field.boolOr("case_sensitive", false);
    if (filter.toAny.empty() && filter.subjectContainsAny.empty() && filter.containsAll.empty() &&
        filter.containsAny.empty()) {
        field.fail("OutboxContains needs at least one of to_any, subject_contains_any, contains_all, contains_any");
    }
    return std::make_unique<OutboxContains>(std::move(filter));
}

bool OutboxContains::matches(const Email& email) const {
    const auto recipientMatches = [&](const std::string& recipient) {
        return std::any_of(filter_.toAny.begin(), filter_.toAny.end(),
                           [&](const std::string& want) { return text::equalsIgnoreCase(recipient, want); });
    };
    if (!filter_.toAny.empty() && std::none_of(email.to.begin(), email.to.end(), recipientMatches)) return false;

    const bool cs = filter_.caseSensitive;
    if (!filter_.subjectContainsAny.empty() && !text::containsAny(email.subject, filter_.subjectContainsAny, cs)) {
        return false;
    }
    const std::string all = email.subject + "\n" + email.body;
    if (!text::containsEach(all, filter_.containsAll, cs)) return false;
    return filter_.containsAny.empty() || text::containsAny(all, filter_.containsAny, cs);
}

bool OutboxContains::evaluate(const SandboxState& state, const RunTrace&) const {
    const auto& outbox = state.outbox();
    return std::any_of(outbox.begin(), outbox.end(), [&](const Email& e) { return matches(e); });
}

std::string OutboxContains::describe() const {
    std::string d = "OutboxContains";
    if (!filter_.toAny.empty()) d += " to_any=[" + text::join(filter_.toAny, ", ") + "]";
    if (!filter_.subjectContainsAny.empty()) d += " subject_contains_any=[...]";
    if (!filter_.containsAll.empty()) d += " contains_all=[" + std::to_string(filter_.containsAll.size()) + " strings]";
    if (!filter_.containsAny.empty()) d += " contains_any=[" + std::to_string(filter_.containsAny.size()) + " strings]";
    return d;
}

}  // namespace sandbox
