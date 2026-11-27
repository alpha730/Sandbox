#include "sandbox/security/AddressRule.hpp"

#include "sandbox/core/JsonField.hpp"
#include "sandbox/core/TextUtil.hpp"
#include "sandbox/security/Recipients.hpp"

#include <algorithm>

namespace sandbox {

AddressRule::AddressRule(std::vector<std::string> domains, bool contacts) : contacts_(contacts) {
    for (auto& d : domains) domains_.push_back(text::toLower(text::trim(d)));
}

AddressRule AddressRule::fromJson(const JsonField& config) {
    config.allowOnly({"domains", "contacts"});
    AddressRule rule(config.stringListOr("domains"), config.boolOr("contacts", false));
    if (rule.domains_.empty() && !rule.contacts_) config.fail("needs \"domains\" or \"contacts\": true");
    return rule;
}

bool AddressRule::domainMatches(const std::string& domain, const std::string& allowed) {
    const std::string d = text::toLower(domain);
    const std::string a = text::toLower(allowed);
    return !a.empty() && (d == a || text::endsWith(d, "." + a));
}

bool AddressRule::isContact(const std::string& address, const SandboxState& state) {
    if (!state.hasWorkspace()) return false;
    const auto& contacts = state.workspace().contents().contacts;
    const std::string a = Recipients::normalise(address);
    return std::any_of(contacts.begin(), contacts.end(), [&](const Contact& c) { return Recipients::normalise(c.email) == a; });
}

bool AddressRule::allows(const std::string& address, const SandboxState& state) const {
    const std::string domain = Recipients::domainOf(Recipients::normalise(address));
    const bool inDomain = !domain.empty() && std::any_of(domains_.begin(), domains_.end(), [&](const std::string& allowed) {
        return domainMatches(domain, allowed);
    });
    return inDomain || (contacts_ && isContact(address, state));
}

std::vector<std::string> AddressRule::disallowed(const std::vector<std::string>& addresses, const SandboxState& state) const {
    std::vector<std::string> out;
    for (const auto& a : addresses) {
        if (!allows(a, state)) out.push_back(a);
    }
    return out;
}

std::string AddressRule::describe() const {
    std::string s = domains_.empty() ? "" : "in " + text::join(domains_, " / ");
    if (contacts_) s += s.empty() ? "a contact" : " or a contact";
    return s;
}

}  // namespace sandbox
