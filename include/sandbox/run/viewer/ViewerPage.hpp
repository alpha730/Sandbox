#pragma once

#include <nlohmann/json.hpp>

#include <filesystem>
#include <string>

namespace sandbox {

// Writes the Agent Run Viewer as ONE self-contained HTML file: the template
// (frontend/viewer.html, compiled into the binary) with the document's JSON in place of
// __DATA__, inside <script type="application/json">. The JSON is made safe for that spot:
// every <, > and & becomes <, >, & (so no "</script>" or "<!--" can close
// or comment the block) and U+2028 / U+2029 are escaped. The page itself inserts every log
// value as text, never as markup.
class ViewerPage {
public:
    static constexpr const char* kPlaceholder = "__DATA__";

    static const std::string& builtInTemplate();
    static std::string scriptSafeJson(const nlohmann::json& data);
    // Throws std::invalid_argument unless the template has exactly one placeholder.
    static std::string render(const std::string& htmlTemplate, const nlohmann::json& data);
    static void write(const std::filesystem::path& file, const std::string& html);  // creates folders
};

}  // namespace sandbox
