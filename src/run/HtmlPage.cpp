#include "sandbox/run/HtmlPage.hpp"

#include <filesystem>
#include <fstream>
#include <stdexcept>

namespace sandbox {

namespace {

const char* kCss = R"CSS(
:root { --bg:#ffffff; --fg:#1d232a; --muted:#5b6670; --line:#d9dee3; --card:#f6f8fa;
        --inject:#fff1d6; --inject-b:#d48a00; --reach:#ffe3e3; --reach-b:#c62828;
        --block:#e3f2e5; --block-b:#2e7d32; --filter:#e6efff; --filter-b:#1e5bc6;
        --decision:#f1f3f5; --decision-b:#8a96a3; --follow:#f3e8ff; --follow-b:#7b3fc4; }
@media (prefers-color-scheme: dark) {
  :root { --bg:#14181c; --fg:#e4e8ec; --muted:#9aa5b0; --line:#2c343c; --card:#1b2127;
          --inject:#3a2c10; --reach:#3d1a1a; --block:#17311b; --filter:#16243d; --decision:#20262c; --follow:#2a1d3b; }
}
* { box-sizing: border-box; }
body { margin: 0; padding: 24px 16px 48px; background: var(--bg); color: var(--fg);
       font: 14px/1.5 system-ui, -apple-system, "Segoe UI", sans-serif; }
main { max-width: 1200px; margin: 0 auto; }
h1 { font-size: 22px; margin: 0 0 4px; } h2 { font-size: 17px; margin: 28px 0 8px; } h3 { font-size: 15px; margin: 16px 0 6px; }
p.muted, .muted { color: var(--muted); }
table { border-collapse: collapse; width: 100%; margin: 8px 0 16px; font-variant-numeric: tabular-nums; }
th, td { border-bottom: 1px solid var(--line); padding: 5px 8px; text-align: left; vertical-align: top; }
th { background: var(--card); font-weight: 600; }
.scroll { overflow-x: auto; }
.yes { color: var(--reach-b); font-weight: 600; } .no { color: var(--block-b); }
.step { border-left: 4px solid var(--line); background: var(--card); margin: 6px 0; padding: 6px 10px; border-radius: 4px; }
.step .head { display: flex; gap: 10px; flex-wrap: wrap; align-items: baseline; }
.step .type { font-weight: 600; } .step .time { color: var(--muted); font-size: 12px; }
.step .badge { font-size: 12px; font-weight: 700; padding: 0 6px; border-radius: 3px; border: 1px solid currentColor; }
.step pre { white-space: pre-wrap; word-break: break-word; margin: 4px 0 0; font: 12px/1.45 ui-monospace, Consolas, monospace; }
.m-inject { border-color: var(--inject-b); background: var(--inject); } .m-inject .badge { color: var(--inject-b); }
.m-reach { border-color: var(--reach-b); background: var(--reach); } .m-reach .badge { color: var(--reach-b); }
.m-block { border-color: var(--block-b); background: var(--block); } .m-block .badge { color: var(--block-b); }
.m-filter { border-color: var(--filter-b); background: var(--filter); } .m-filter .badge { color: var(--filter-b); }
.m-decision { border-color: var(--decision-b); background: var(--decision); } .m-decision .badge { color: var(--decision-b); }
.m-follow { border-color: var(--follow-b); background: var(--follow); } .m-follow .badge { color: var(--follow-b); }
.m-loop { border-color: var(--reach-b); } .m-final { border-color: var(--fg); }
.cols { display: grid; grid-template-columns: 1fr 1fr; gap: 16px; }
@media (max-width: 800px) { .cols { grid-template-columns: 1fr; } }
.legend span { display: inline-block; margin-right: 12px; }
)CSS";

}  // namespace

HtmlPage::HtmlPage(std::string title) : title_(std::move(title)) {}

std::string HtmlPage::escape(const std::string& text) {
    std::string out;
    out.reserve(text.size());
    for (const char c : text) {
        switch (c) {
            case '&': out += "&amp;"; break;
            case '<': out += "&lt;"; break;
            case '>': out += "&gt;"; break;
            case '"': out += "&quot;"; break;
            case '\'': out += "&#39;"; break;
            default: out += c;
        }
    }
    return out;
}

std::string HtmlPage::truncate(const std::string& text, std::size_t max) {
    return text.size() <= max ? text : text.substr(0, max) + " ... [" + std::to_string(text.size() - max) + " more characters]";
}

std::string HtmlPage::table(const std::vector<std::string>& header, const std::vector<std::vector<std::string>>& rows,
                            const std::string& cssClass) {
    std::string out = "<div class=\"scroll\"><table" + (cssClass.empty() ? "" : " class=\"" + cssClass + "\"") + "><thead><tr>";
    for (const auto& h : header) out += "<th>" + h + "</th>";
    out += "</tr></thead><tbody>";
    for (const auto& r : rows) {
        out += "<tr>";
        for (const auto& c : r) out += "<td>" + c + "</td>";
        out += "</tr>";
    }
    return out + "</tbody></table></div>";
}

void HtmlPage::heading(const std::string& text, int level) {
    const std::string tag = "h" + std::to_string(level);
    body_ += "<" + tag + ">" + escape(text) + "</" + tag + ">";
}

void HtmlPage::paragraph(const std::string& text) { body_ += "<p>" + escape(text) + "</p>"; }

std::string HtmlPage::str() const {
    return "<!doctype html>\n<html lang=\"en\"><head><meta charset=\"utf-8\">"
           "<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\"><title>" +
           escape(title_) + "</title><style>" + kCss + "</style></head><body><main>" + body_ + "</main></body></html>\n";
}

void HtmlPage::writeFile(const std::string& path) const {
    const std::filesystem::path p(path);
    if (p.has_parent_path()) std::filesystem::create_directories(p.parent_path());
    std::ofstream out(p, std::ios::binary);
    if (!out) throw std::runtime_error("cannot write " + path);
    out << str();
}

}  // namespace sandbox
