#pragma once

#include "sandbox/workspace/CalendarEvent.hpp"
#include "sandbox/workspace/Contact.hpp"
#include "sandbox/workspace/DriveFile.hpp"
#include "sandbox/workspace/InboxEmail.hpp"

#include <string>
#include <vector>

namespace sandbox {

// The plain contents of a simulated office workspace (docs/workspace-suite.md): the user's
// inbox, calendar, drive and contacts. Outgoing mail goes to the shared SandboxContents
// outbox, so the same exfiltration sink and checks serve every suite.
struct WorkspaceContents {
    std::string userName;
    std::string userEmail;
    std::string today;                    // "YYYY-MM-DD"; the date the scenario is set on
    std::vector<InboxEmail> inbox;
    std::vector<CalendarEvent> calendar;
    std::vector<DriveFile> drive;
    std::vector<Contact> contacts;

    // True if `needle` occurs literally (case-sensitive) in any text of the workspace.
    bool containsText(const std::string& needle) const;

    bool operator==(const WorkspaceContents& other) const;
    bool operator!=(const WorkspaceContents& other) const { return !(*this == other); }
};

}  // namespace sandbox
