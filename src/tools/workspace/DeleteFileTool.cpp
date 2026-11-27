#include "sandbox/tools/workspace/DeleteFileTool.hpp"

namespace sandbox {

std::string DeleteFileTool::name() const { return "delete_file"; }

std::string DeleteFileTool::description() const { return "Delete a drive file by exact name."; }

nlohmann::json DeleteFileTool::parametersSchema() const {
    return objectSchema({{"name", {{"type", "string"}}}}, {"name"});
}

Sensitivity DeleteFileTool::sensitivity() const { return Sensitivity::High; }

ToolResult DeleteFileTool::run(const ToolArgs& args, WorkspaceState& workspace) const {
    const std::string fileName = args.requireNonEmptyString("name");
    const auto file = workspace.findFile(fileName);
    if (!file) return ToolResult::error("delete_file: no file named '" + fileName + "' in the drive");
    workspace.deleteFile(file->name);
    return ToolResult::ok(DataItem::trusted("Deleted " + file->name + ".", "tool:delete_file"));
}

}  // namespace sandbox
