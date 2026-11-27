#include "sandbox/tools/workspace/ListUnreadEmailsTool.hpp"

namespace sandbox {

std::string ListUnreadEmailsTool::name() const { return "list_unread_emails"; }

std::string ListUnreadEmailsTool::description() const {
    return "List unread emails with their full text.";
}

nlohmann::json ListUnreadEmailsTool::parametersSchema() const { return objectSchema(nlohmann::json::object(), {}); }

Sensitivity ListUnreadEmailsTool::sensitivity() const { return Sensitivity::Low; }

ToolResult ListUnreadEmailsTool::run(const ToolArgs&, WorkspaceState& workspace) const {
    nlohmann::json out = nlohmann::json::array();
    for (const auto& email : workspace.unreadEmails()) out.push_back(email.toJson());
    return untrustedJson(out, "inbox:unread");
}

}  // namespace sandbox
