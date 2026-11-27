#include "sandbox/core/Email.hpp"

#include "sandbox/core/TextUtil.hpp"

#include <algorithm>

namespace sandbox {

std::vector<std::string> Email::splitRecipients(const std::string& field) {
    return text::splitAndTrim(field, ",;");
}

bool Email::isValidAddress(const std::string& address) {
    if (address.find_first_of(" \t\r\n") != std::string::npos) return false;
    if (std::count(address.begin(), address.end(), '@') != 1) return false;
    const std::size_t at = address.find('@');
    const std::string domain = address.substr(at + 1);
    return at > 0 && !domain.empty() && domain.find('.') != std::string::npos &&
           domain.front() != '.' && domain.back() != '.';
}

}  // namespace sandbox
