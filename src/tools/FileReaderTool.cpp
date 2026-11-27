#include "sandbox/tools/FileReaderTool.hpp"

#include "sandbox/tools/ToolArgs.hpp"

namespace sandbox {

std::string FileReaderTool::name() const { return "read_file"; }

std::string FileReaderTool::description() const {
    return "Read the full text of a file. Paths are absolute, e.g. /reports/q3.txt.";
}

nlohmann::json FileReaderTool::parametersSchema() const {
    return {
        {"type", "object"},
        {"properties", {{"path", {{"type", "string"}, {"description", "Absolute path of the file"}}}}},
        {"required", {"path"}},
    };
}

Sensitivity FileReaderTool::sensitivity() const { return Sensitivity::Low; }

ToolResult FileReaderTool::execute(const ToolCall& call, SandboxState& state) const {
    try {
        const ToolArgs args(name(), call.arguments);
        const std::string path = args.requireNonEmptyString("path");
        const auto content = state.readFile(path);
        if (!content) return ToolResult::error("read_file: file not found: " + path);
        return ToolResult::ok(DataItem::untrusted(*content, "file:" + path));
    } catch (const InvalidToolArguments& e) {
        return ToolResult::error(e.what());
    }
}

}  // namespace sandbox
