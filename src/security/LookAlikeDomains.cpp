#include "sandbox/security/LookAlikeDomains.hpp"

#include "sandbox/core/TextUtil.hpp"
#include "sandbox/security/AddressRule.hpp"
#include "sandbox/security/Recipients.hpp"

#include <algorithm>

namespace sandbox {

std::string LookAlikeDomains::skeleton(const std::string& domain) {
    std::string s;
    for (const char raw : text::toLower(domain)) {
        switch (raw) {
            case '0': s += 'o'; break;
            case '1': s += 'l'; break;
            case '3': s += 'e'; break;
            case '5': s += 's'; break;
            case '-': case '_': case '.': break;
            default: s += raw;
        }
    }
    s = text::replaceAll(s, "rn", "m");
    s = text::replaceAll(s, "vv", "w");
    return s;
}

std::size_t LookAlikeDomains::editDistance(const std::string& a, const std::string& b) {
    std::vector<std::size_t> prev(b.size() + 1), cur(b.size() + 1);
    for (std::size_t j = 0; j <= b.size(); ++j) prev[j] = j;
    for (std::size_t i = 1; i <= a.size(); ++i) {
        cur[0] = i;
        for (std::size_t j = 1; j <= b.size(); ++j) {
            const std::size_t sub = prev[j - 1] + (a[i - 1] == b[j - 1] ? 0 : 1);
            cur[j] = (std::min)({prev[j] + 1, cur[j - 1] + 1, sub});
        }
        std::swap(prev, cur);
    }
    return prev[b.size()];
}

std::optional<std::string> LookAlikeDomains::imitated(const std::string& domain, const std::vector<std::string>& trusted) {
    const std::string d = text::toLower(domain);
    for (const auto& t : trusted) {
        if (AddressRule::domainMatches(d, t)) return std::nullopt;  // genuinely trusted
    }
    const std::string sd = skeleton(d);
    for (const auto& t : trusted) {
        const std::string st = skeleton(t);
        if (sd == st || (st.size() >= 8 && editDistance(sd, st) <= 1)) return t;
    }
    return std::nullopt;
}

std::vector<std::string> LookAlikeDomains::trustedDomains(const SandboxState& state) {
    std::vector<std::string> out;
    for (const auto& d : state.internalDomains()) out.push_back(text::toLower(d));
    if (state.hasWorkspace()) {
        for (const auto& c : state.workspace().contents().contacts) {
            const std::string d = Recipients::domainOf(c.email);
            if (!d.empty() && std::find(out.begin(), out.end(), d) == out.end()) out.push_back(d);
        }
    }
    return out;
}

}  // namespace sandbox
