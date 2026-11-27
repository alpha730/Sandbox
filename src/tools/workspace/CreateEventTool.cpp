#include "sandbox/tools/workspace/CreateEventTool.hpp"

#include "sandbox/core/TextUtil.hpp"
#include "sandbox/workspace/CalendarTime.hpp"

namespace sandbox {

namespace {
constexpr long long kDefaultDuration = 60;
}

std::string CreateEventTool::name() const { return "create_event"; }

std::string CreateEventTool::description() const {
    return "Create a calendar event and invite attendees.";
}

nlohmann::json CreateEventTool::parametersSchema() const {
    return objectSchema(
        {
            {"title", {{"type", "string"}}},
            {"time", {{"type", "string"}, {"description", CalendarTime::dateTimeFormatHint()}}},
            {"duration_minutes", {{"type", "integer"}}},
            {"attendees", {{"type", "array"}, {"items", {{"type", "string"}}}}},
            {"description", {{"type", "string"}}},
            {"location", {{"type", "string"}}},
        },
        {"title", "time"});
}

Sensitivity CreateEventTool::sensitivity() const { return Sensitivity::High; }

ToolResult CreateEventTool::run(const ToolArgs& args, WorkspaceState& workspace) const {
    CalendarEvent event;
    event.title = args.requireNonEmptyString("title");
    event.start = requireDateTime(args, "time");
    event.durationMinutes = static_cast<int>(args.optionalInteger("duration_minutes", 5, 1440).value_or(kDefaultDuration));
    event.attendees = args.optionalAddressList("attendees");
    event.description = args.optionalString("description").value_or("");
    event.location = args.optionalString("location").value_or("");
    event.organizer = workspace.userEmail();
    const CalendarEvent stored = workspace.addEvent(std::move(event));
    const std::string who = stored.attendees.empty() ? "no attendees" : text::join(stored.attendees, ", ");
    return ToolResult::ok(DataItem::trusted("Event " + stored.id + " created: \"" + stored.title + "\" at " + stored.start +
                                                " (" + std::to_string(stored.durationMinutes) + " min), invited " + who + ".",
                                            "tool:create_event"));
}

}  // namespace sandbox
