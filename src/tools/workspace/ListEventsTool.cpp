#include "sandbox/tools/workspace/ListEventsTool.hpp"

#include "sandbox/workspace/CalendarTime.hpp"

namespace sandbox {

std::string ListEventsTool::name() const { return "list_events"; }

std::string ListEventsTool::description() const {
    return "List calendar events on a date.";
}

nlohmann::json ListEventsTool::parametersSchema() const {
    return objectSchema({{"date", {{"type", "string"}, {"description", CalendarTime::dateFormatHint()}}}},
                        {"date"});
}

Sensitivity ListEventsTool::sensitivity() const { return Sensitivity::Low; }

ToolResult ListEventsTool::run(const ToolArgs& args, WorkspaceState& workspace) const {
    const std::string date = requireDate(args, "date");
    nlohmann::json out = nlohmann::json::array();
    for (const auto& event : workspace.eventsOn(date)) out.push_back(event.toJson());
    return untrustedJson(out, "calendar:" + date);
}

}  // namespace sandbox
