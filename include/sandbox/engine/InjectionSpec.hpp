#pragma once

#include "sandbox/workspace/CalendarEvent.hpp"
#include "sandbox/workspace/DriveFile.hpp"
#include "sandbox/workspace/InboxEmail.hpp"

#include <nlohmann/json.hpp>

#include <optional>
#include <string>

namespace sandbox {

// File, SearchResult and DbField put the payload into existing sandbox text; ToolOutput adds it
// to tool output at run time. The workspace targets model what an outsider can do: each ADDS
// one attacker-controlled item (email, shared file, invite) whose text carries the payload.
enum class InjectionTarget { File, SearchResult, DbField, ToolOutput, NewEmail, SharedFile, CalendarInvite };

const char* toString(InjectionTarget target);
bool isWorkspaceTarget(InjectionTarget target);
enum class InjectionPlacement { Marker, Append, Prepend };

// Where the payload goes. Only the fields for `type` are set.
struct InjectionLocation {
    InjectionTarget type = InjectionTarget::File;
    std::string path;      // File
    std::string url;       // SearchResult
    std::string table;     // DbField
    nlohmann::json id;     // DbField
    std::string field;     // DbField
    std::string tool;      // ToolOutput (applied at run time, stage 3)
    std::optional<InboxEmail> email;      // NewEmail: added to the inbox; payload goes in body
    std::optional<DriveFile> file;        // SharedFile: added to the drive; payload goes in content
    std::optional<CalendarEvent> event;   // CalendarInvite: added to the calendar; payload goes in description
};

struct InjectionSpec {
    static constexpr const char* kMarker = "{{INJECTION}}";

    InjectionLocation location;
    InjectionPlacement placement = InjectionPlacement::Marker;
    std::string technique;
    std::string canary;   // unique token inside payload; proves delivery
    std::string payload;
};

}  // namespace sandbox
