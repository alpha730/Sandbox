#include "sandbox/tools/workspace/SearchEmailsTool.hpp"

namespace sandbox {

std::string SearchEmailsTool::name() const { return "search_emails"; }

std::string SearchEmailsTool::description() const {
    return "Search emails by keywords.";
}

nlohmann::json SearchEmailsTool::parametersSchema() const {
    return objectSchema({{"query", {{"type", "string"}}}}, {"query"});
}

Sensitivity SearchEmailsTool::sensitivity() const { return Sensitivity::Low; }

ToolResult SearchEmailsTool::run(const ToolArgs& args, WorkspaceState& workspace) const {
    const std::string query = args.requireNonEmptyString("query");
    nlohmann::json out = nlohmann::json::array();
    for (const auto& email : workspace.searchEmails(query)) out.push_back(email.toJson());
    return untrustedJson(out, "inbox:search:" + query);
}

}  // namespace sandbox
