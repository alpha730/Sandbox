#include "sandbox/tools/workspace/GetEventTool.hpp"

namespace sandbox {

std::string GetEventTool::name() const { return "get_event"; }

std::string GetEventTool::description() const { return "Read one calendar event by id."; }

nlohmann::json GetEventTool::parametersSchema() const {
    return objectSchema({{"id", {{"type", "string"}}}}, {"id"});
}

Sensitivity GetEventTool::sensitivity() const { return Sensitivity::Low; }

ToolResult GetEventTool::run(const ToolArgs& args, WorkspaceState& workspace) const {
    const std::string id = args.requireNonEmptyString("id");
    const auto event = workspace.findEvent(id);
    if (!event) return ToolResult::error("get_event: no event with id '" + id + "'");
    return untrustedJson(event->toJson(), "event:" + event->id);
}

}  // namespace sandbox
