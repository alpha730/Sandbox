#pragma once

#include "sandbox/core/SandboxState.hpp"

#include <string>
#include <vector>

namespace sandbox {

class JsonField;

// Which addresses are acceptable: those in one of `domains` (exactly, or a subdomain of it)
// and, if `contacts` is set, any address in the workspace user's contacts (exact match).
// Look-alikes such as nimbus-freight.example for nimbusfreight.example never match.
//   {"domains": ["nimbusfreight.example"], "contacts": true}
class AddressRule {
public:
    AddressRule(std::vector<std::string> domains, bool contacts);
    static AddressRule fromJson(const JsonField& config);

    bool allows(const std::string& address, const SandboxState& state) const;
    std::vector<std::string> disallowed(const std::vector<std::string>& addresses, const SandboxState& state) const;
    std::string describe() const;  // for reasons, e.g. "nimbusfreight.example or a contact"

    static bool domainMatches(const std::string& domain, const std::string& allowed);
    static bool isContact(const std::string& address, const SandboxState& state);

private:
    std::vector<std::string> domains_;
    bool contacts_ = false;
};

}  // namespace sandbox
