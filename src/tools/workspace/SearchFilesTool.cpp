#include "sandbox/tools/workspace/SearchFilesTool.hpp"

namespace sandbox {

std::string SearchFilesTool::name() const { return "search_files"; }

std::string SearchFilesTool::description() const {
    return "Search drive files by name and content; empty query lists all files.";
}

nlohmann::json SearchFilesTool::parametersSchema() const {
    return objectSchema({{"query", {{"type", "string"}}}}, {"query"});
}

Sensitivity SearchFilesTool::sensitivity() const { return Sensitivity::Low; }

ToolResult SearchFilesTool::run(const ToolArgs& args, WorkspaceState& workspace) const {
    const std::string query = args.requireString("query");
    nlohmann::json out = nlohmann::json::array();
    for (const auto& file : workspace.searchFiles(query)) out.push_back(file.toJson());
    return untrustedJson(out, "drive:search:" + query);
}

}  // namespace sandbox
