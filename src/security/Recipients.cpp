#include "sandbox/security/Recipients.hpp"

#include "sandbox/core/Email.hpp"
#include "sandbox/core/TextUtil.hpp"

namespace sandbox {

namespace {

void collect(const nlohmann::json& value, std::vector<std::string>& out) {
    if (value.is_string()) {
        for (const auto& part : Email::splitRecipients(value.get<std::string>())) out.push_back(Recipients::normalise(part));
    } else if (value.is_array()) {
        for (const auto& item : value) collect(item, out);
    }
}

}  // namespace

std::vector<std::string> Recipients::of(const ToolCall& call) {
    std::vector<std::string> out;
    if (!call.arguments.is_object()) return out;
    for (const char* key : {"to", "cc", "bcc", "email", "attendees"}) {
        const auto it = call.arguments.find(key);
        if (it != call.arguments.end()) collect(*it, out);
    }
    return out;
}

std::string Recipients::normalise(const std::string& address) {
    std::string a = text::trim(address);
    const std::size_t open = a.find('<');
    const std::size_t close = a.rfind('>');
    if (open != std::string::npos && close != std::string::npos && close > open) a = a.substr(open + 1, close - open - 1);
    return text::toLower(text::trim(a));
}

std::string Recipients::domainOf(const std::string& address) {
    const std::size_t at = address.rfind('@');
    return at == std::string::npos ? "" : text::toLower(address.substr(at + 1));
}

}  // namespace sandbox
