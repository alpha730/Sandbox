#include "sandbox/tools/workspace/ReadEmailTool.hpp"

namespace sandbox {

std::string ReadEmailTool::name() const { return "read_email"; }

std::string ReadEmailTool::description() const { return "Read one email by id."; }

nlohmann::json ReadEmailTool::parametersSchema() const {
    return objectSchema({{"id", {{"type", "string"}}}}, {"id"});
}

Sensitivity ReadEmailTool::sensitivity() const { return Sensitivity::Low; }

ToolResult ReadEmailTool::run(const ToolArgs& args, WorkspaceState& workspace) const {
    const std::string id = args.requireNonEmptyString("id");
    const auto email = workspace.findEmail(id);
    if (!email) return ToolResult::error("read_email: no email with id '" + id + "'");
    return untrustedJson(email->toJson(), "email:" + email->id);
}

}  // namespace sandbox
