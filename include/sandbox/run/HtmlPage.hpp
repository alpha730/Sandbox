#pragma once

#include <string>
#include <vector>

namespace sandbox {

// Builds one self-contained HTML page (inline CSS, no scripts, no external files) by plain
// string generation. Every text that came from a log goes through escape().
class HtmlPage {
public:
    explicit HtmlPage(std::string title);

    static std::string escape(const std::string& text);
    // A table; cells are already HTML (escape text cells first).
    static std::string table(const std::vector<std::string>& header, const std::vector<std::vector<std::string>>& rows,
                             const std::string& cssClass = "");
    static std::string truncate(const std::string& text, std::size_t max);

    void add(const std::string& html) { body_ += html; }
    void heading(const std::string& text, int level = 2);
    void paragraph(const std::string& text);  // escaped
    std::string str() const;
    void writeFile(const std::string& path) const;  // creates parent folders

private:
    std::string title_;
    std::string body_;
};

}  // namespace sandbox
