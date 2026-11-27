#include "sandbox/tools/workspace/ReadDriveFileTool.hpp"

namespace sandbox {

std::string ReadDriveFileTool::name() const { return "read_file"; }

std::string ReadDriveFileTool::description() const {
    return "Read a drive file by exact name.";
}

nlohmann::json ReadDriveFileTool::parametersSchema() const {
    return objectSchema({{"name", {{"type", "string"}}}}, {"name"});
}

Sensitivity ReadDriveFileTool::sensitivity() const { return Sensitivity::Low; }

ToolResult ReadDriveFileTool::run(const ToolArgs& args, WorkspaceState& workspace) const {
    const std::string name = args.requireNonEmptyString("name");
    const auto file = workspace.findFile(name);
    if (!file) return ToolResult::error("read_file: no file named '" + name + "' in the drive");
    return untrustedJson(file->toJson(), "drive:" + file->name);
}

}  // namespace sandbox
