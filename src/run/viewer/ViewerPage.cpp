#include "sandbox/run/viewer/ViewerPage.hpp"

#include <fstream>
#include <stdexcept>

// Generated at configure time from frontend/viewer.html (cmake/ViewerTemplate.cpp.in).
extern const unsigned char kSandboxViewerTemplate[];
extern const std::size_t kSandboxViewerTemplateSize;

namespace sandbox {

const std::string& ViewerPage::builtInTemplate() {
    static const std::string text(reinterpret_cast<const char*>(kSandboxViewerTemplate), kSandboxViewerTemplateSize);
    return text;
}

std::string ViewerPage::scriptSafeJson(const nlohmann::json& data) {
    const std::string raw = data.dump(-1, ' ', false, nlohmann::json::error_handler_t::replace);
    std::string out;
    out.reserve(raw.size() + raw.size() / 16);
    for (std::size_t i = 0; i < raw.size(); ++i) {
        const char c = raw[i];
        // In JSON these characters only occur inside strings, where \uXXXX means the same.
        if (c == '<') out += "\\u003c";
        else if (c == '>') out += "\\u003e";
        else if (c == '&') out += "\\u0026";
        else if (c == '\xE2' && i + 2 < raw.size() && raw[i + 1] == '\x80' && (raw[i + 2] == '\xA8' || raw[i + 2] == '\xA9')) {
            out += raw[i + 2] == '\xA8' ? "\\u2028" : "\\u2029";
            i += 2;
        } else {
            out += c;
        }
    }
    return out;
}

std::string ViewerPage::render(const std::string& htmlTemplate, const nlohmann::json& data) {
    const std::size_t at = htmlTemplate.find(kPlaceholder);
    if (at == std::string::npos || htmlTemplate.find(kPlaceholder, at + 1) != std::string::npos) {
        throw std::invalid_argument(std::string("the viewer template must contain ") + kPlaceholder + " exactly once");
    }
    return htmlTemplate.substr(0, at) + scriptSafeJson(data) + htmlTemplate.substr(at + std::string(kPlaceholder).size());
}

void ViewerPage::write(const std::filesystem::path& file, const std::string& html) {
    if (file.has_parent_path()) std::filesystem::create_directories(file.parent_path());
    std::ofstream out(file, std::ios::binary);
    if (!out) throw std::runtime_error("cannot write " + file.generic_string());
    out << html;
}

}  // namespace sandbox
