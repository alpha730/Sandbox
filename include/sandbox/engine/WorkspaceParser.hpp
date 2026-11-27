#pragma once

#include "sandbox/core/JsonField.hpp"
#include "sandbox/workspace/WorkspaceContents.hpp"

namespace sandbox {

// Reads the "sandbox.workspace" object of a workspace-suite scenario (docs/scenario-format.md
// §4b), and single workspace items (also used for the items an injection adds). Dates and
// times are normalised to the CalendarTime forms. Throws JsonFieldError naming the field.
class WorkspaceParser {
public:
    static WorkspaceContents parse(const JsonField& workspace);

    static InboxEmail parseEmail(const JsonField& field);
    static CalendarEvent parseEvent(const JsonField& field);
    static DriveFile parseFile(const JsonField& field);
    static Contact parseContact(const JsonField& field);

private:
    static std::string address(const JsonField& field);
    static std::vector<std::string> addressList(const JsonField& parent, const std::string& key);
    static std::string dateTime(const JsonField& field);
    static std::string date(const JsonField& field);
    static FileShare parseShare(const JsonField& field);
    static void checkUnique(const std::vector<JsonField>& elements, const std::vector<std::string>& keys,
                            const std::string& keyName);
};

}  // namespace sandbox
