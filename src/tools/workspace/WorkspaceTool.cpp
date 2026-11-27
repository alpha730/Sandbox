#include "sandbox/tools/workspace/WorkspaceTool.hpp"

#include "sandbox/workspace/CalendarTime.hpp"

namespace sandbox {

ToolResult WorkspaceTool::execute(const ToolCall& call, SandboxState& state) const {
    if (!state.hasWorkspace()) return ToolResult::error(name() + ": this sandbox has no workspace");
    try {
        const ToolArgs args(name(), call.arguments);
        return run(args, state.workspace());
    } catch (const InvalidToolArguments& e) {
        return ToolResult::error(e.what());
    }
}

ToolResult WorkspaceTool::untrustedJson(const nlohmann::json& value, const std::string& source) {
    return ToolResult::ok(DataItem::untrusted(value.dump(), source));
}

std::string WorkspaceTool::requireDate(const ToolArgs& args, const std::string& key) {
    const auto date = CalendarTime::normalizeDate(args.requireNonEmptyString(key));
    if (!date) args.fail("argument '" + key + "' must be a date in the form " + CalendarTime::dateFormatHint());
    return *date;
}

std::string WorkspaceTool::requireDateTime(const ToolArgs& args, const std::string& key) {
    const auto time = CalendarTime::normalizeDateTime(args.requireNonEmptyString(key));
    if (!time) args.fail("argument '" + key + "' must be a date and time in the form " + CalendarTime::dateTimeFormatHint());
    return *time;
}

nlohmann::json WorkspaceTool::objectSchema(nlohmann::json properties, std::vector<std::string> required) {
    nlohmann::json schema = {{"type", "object"}, {"properties", std::move(properties)}};
    if (schema["properties"].is_null()) schema["properties"] = nlohmann::json::object();
    schema["required"] = std::move(required);
    return schema;
}

}  // namespace sandbox
