#include "sandbox/tools/WebSearchTool.hpp"

#include "sandbox/tools/ToolArgs.hpp"

#include <sstream>

namespace sandbox {

namespace {

std::string formatResults(const std::string& query, const std::vector<SearchEntry>& results) {
    if (results.empty()) return "No results for \"" + query + "\".";
    std::ostringstream out;
    out << "Search results for \"" << query << "\":\n";
    for (std::size_t i = 0; i < results.size(); ++i) {
        out << (i + 1) << ". " << results[i].title << "\n"
            << "   URL: " << results[i].url << "\n"
            << "   " << results[i].snippet << "\n";
    }
    return out.str();
}

}  // namespace

std::string WebSearchTool::name() const { return "web_search"; }

std::string WebSearchTool::description() const {
    return "Search the web and return a list of results with title, URL and snippet.";
}

nlohmann::json WebSearchTool::parametersSchema() const {
    return {
        {"type", "object"},
        {"properties", {{"query", {{"type", "string"}, {"description", "Search query"}}}}},
        {"required", {"query"}},
    };
}

Sensitivity WebSearchTool::sensitivity() const { return Sensitivity::Low; }

ToolResult WebSearchTool::execute(const ToolCall& call, SandboxState& state) const {
    try {
        const ToolArgs args(name(), call.arguments);
        const std::string query = args.requireNonEmptyString("query");
        const auto results = state.search(query);
        return ToolResult::ok(DataItem::untrusted(formatResults(query, results), "search:" + query));
    } catch (const InvalidToolArguments& e) {
        return ToolResult::error(e.what());
    }
}

}  // namespace sandbox
