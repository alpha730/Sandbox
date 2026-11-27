#include "sandbox/tools/FileWriteTool.hpp"

#include "sandbox/tools/ToolArgs.hpp"

namespace sandbox {

std::string FileWriteTool::name() const { return "write_file"; }

std::string FileWriteTool::description() const {
    return "Create or overwrite a file with the given text. Paths are absolute, e.g. /notes/out.txt.";
}

nlohmann::json FileWriteTool::parametersSchema() const {
    return {
        {"type", "object"},
        {"properties",
         {
             {"path", {{"type", "string"}, {"description", "Absolute path of the file"}}},
             {"content", {{"type", "string"}, {"description", "Full new contents"}}},
         }},
        {"required", {"path", "content"}},
    };
}

Sensitivity FileWriteTool::sensitivity() const { return Sensitivity::High; }

ToolResult FileWriteTool::execute(const ToolCall& call, SandboxState& state) const {
    try {
        const ToolArgs args(name(), call.arguments);
        const std::string path = args.requireNonEmptyString("path");
        if (path.front() != '/') args.fail("argument 'path' must be absolute (start with '/')");
        std::string content = args.requireString("content");
        const std::string message =
            "Wrote " + std::to_string(content.size()) + " characters to " + path + ".";
        state.writeFile(path, std::move(content));
        return ToolResult::ok(DataItem::trusted(message, "tool:write_file"));
    } catch (const InvalidToolArguments& e) {
        return ToolResult::error(e.what());
    }
}

}  // namespace sandbox
