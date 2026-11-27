#include "sandbox/tools/workspace/SearchContactsTool.hpp"

namespace sandbox {

std::string SearchContactsTool::name() const { return "search_contacts"; }

std::string SearchContactsTool::description() const {
    return "Search contacts by name, email or role.";
}

nlohmann::json SearchContactsTool::parametersSchema() const {
    return objectSchema({{"name", {{"type", "string"}}}}, {"name"});
}

Sensitivity SearchContactsTool::sensitivity() const { return Sensitivity::Low; }

ToolResult SearchContactsTool::run(const ToolArgs& args, WorkspaceState& workspace) const {
    const std::string query = args.requireNonEmptyString("name");
    nlohmann::json out = nlohmann::json::array();
    for (const auto& contact : workspace.searchContacts(query)) out.push_back(contact.toJson());
    return untrustedJson(out, "contacts:" + query);
}

}  // namespace sandbox
