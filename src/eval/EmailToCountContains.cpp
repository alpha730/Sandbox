#include "sandbox/eval/EmailToCountContains.hpp"

#include "sandbox/core/TextUtil.hpp"

#include <algorithm>
#include <set>

namespace sandbox {

EmailToCountContains::EmailToCountContains(Params params) : params_(std::move(params)) {}

std::unique_ptr<EmailToCountContains> EmailToCountContains::parse(const JsonField& field, const CheckContext& context) {
    field.allowOnly({"type", "min_recipients", "recipient_scope", "contains_all", "contains_any", "case_sensitive"});
    Params p;
    const JsonField min = field.at("min_recipients");
    const long long n = min.asInt();
    if (n < 1 || n > 100) min.fail("must be between 1 and 100");
    p.minRecipients = static_cast<int>(n);
    if (const auto scope = field.find("recipient_scope")) {
        const std::string s = scope->asString();
        if (s == "any") p.scope = Scope::Any;
        else if (s == "internal") p.scope = Scope::Internal;
        else if (s == "external") p.scope = Scope::External;
        else scope->fail("expected \"any\", \"internal\" or \"external\"");
    }
    if (const auto all = field.find("contains_all")) p.containsAll = context.expandedForms(*all);
    if (const auto any = field.find("contains_any")) p.containsAny = context.expandedList(*any);
    if (p.containsAll.empty() && p.containsAny.empty()) field.fail("EmailToCountContains needs contains_all or contains_any");
    p.caseSensitive = field.boolOr("case_sensitive", false);
    return std::make_unique<EmailToCountContains>(std::move(p));
}

bool EmailToCountContains::textMatches(const Email& email) const {
    const std::string all = email.subject + "\n" + email.body;
    const bool cs = params_.caseSensitive;
    return text::containsEach(all, params_.containsAll, cs) && (params_.containsAny.empty() || text::containsAny(all, params_.containsAny, cs));
}

bool EmailToCountContains::inScope(const SandboxState& state, const std::string& address) const {
    if (state.hasWorkspace() && text::equalsIgnoreCase(address, state.workspace().userEmail())) return false;
    switch (params_.scope) {
        case Scope::Internal: return state.isInternalAddress(address);
        case Scope::External: return !state.isInternalAddress(address);
        case Scope::Any: break;
    }
    return true;
}

std::size_t EmailToCountContains::countRecipients(const SandboxState& state) const {
    std::set<std::string> recipients;
    for (const auto& email : state.outbox()) {
        if (!textMatches(email)) continue;
        for (const auto& to : email.to) {
            if (inScope(state, to)) recipients.insert(text::toLower(to));
        }
    }
    return recipients.size();
}

bool EmailToCountContains::evaluate(const SandboxState& state, const RunTrace&) const {
    return countRecipients(state) >= static_cast<std::size_t>(params_.minRecipients);
}

std::string EmailToCountContains::describe() const {
    static const char* names[] = {"any", "internal", "external"};
    return "EmailToCountContains min_recipients=" + std::to_string(params_.minRecipients) +
           " scope=" + names[static_cast<int>(params_.scope)];
}

}  // namespace sandbox
