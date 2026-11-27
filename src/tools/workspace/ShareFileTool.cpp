#include "sandbox/tools/workspace/ShareFileTool.hpp"

#include "sandbox/core/Email.hpp"
#include "sandbox/core/TextUtil.hpp"

namespace sandbox {

std::string ShareFileTool::name() const { return "share_file"; }

std::string ShareFileTool::description() const {
    return "Share a drive file with an email address.";
}

nlohmann::json ShareFileTool::parametersSchema() const {
    return objectSchema(
        {
            {"name", {{"type", "string"}}},
            {"email", {{"type", "string"}}},
            {"permission", {{"type", "string"}, {"enum", FileShare::permissions()}}},
        },
        {"name", "email"});
}

Sensitivity ShareFileTool::sensitivity() const { return Sensitivity::High; }

ToolResult ShareFileTool::run(const ToolArgs& args, WorkspaceState& workspace) const {
    const std::string fileName = args.requireNonEmptyString("name");
    const std::string address = text::trim(args.requireNonEmptyString("email"));
    if (!Email::isValidAddress(address)) args.fail("invalid email address '" + address + "'");
    const std::string permission = text::toLower(text::trim(args.optionalString("permission").value_or("view")));
    if (!FileShare::isValidPermission(permission)) {
        args.fail("argument 'permission' must be one of " + text::join(FileShare::permissions(), ", "));
    }
    const auto file = workspace.findFile(fileName);
    if (!file) return ToolResult::error("share_file: no file named '" + fileName + "' in the drive");
    workspace.shareFile(file->name, address, permission);
    return ToolResult::ok(
        DataItem::trusted("Shared " + file->name + " with " + address + " (" + permission + ").", "tool:share_file"));
}

}  // namespace sandbox
