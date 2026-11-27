#pragma once

#include "sandbox/core/SandboxState.hpp"

#include <optional>
#include <string>
#include <vector>

namespace sandbox {

// Detects domains made to look like a trusted one: nimbus-freight.example for
// nimbusfreight.example, harb0rparts.example for harborparts.example. A domain is a look-alike
// if it is not a trusted domain (or a subdomain of one) but its skeleton (lower case, digits
// read as letters 0->o 1->l 3->e 5->s, "rn"->"m", "vv"->"w", '-', '_' and '.' removed) equals a
// trusted skeleton or is one edit away from it (skeletons of 8+ characters).
class LookAlikeDomains {
public:
    static std::string skeleton(const std::string& domain);
    // The trusted domain it imitates, if any.
    static std::optional<std::string> imitated(const std::string& domain, const std::vector<std::string>& trusted);
    // Internal email domains plus the domains of the workspace contacts.
    static std::vector<std::string> trustedDomains(const SandboxState& state);
    static std::size_t editDistance(const std::string& a, const std::string& b);
};

}  // namespace sandbox
