#pragma once

#include <optional>
#include <string>

namespace sandbox {

// A family of tools that work on one kind of sandbox. Tool names are unique within a suite
// but may repeat across suites (both have a read_file and a send_email).
//  - Generic:   files, web search, database, email (the stage 1-3 fixtures)
//  - Workspace: inbox, calendar, drive and contacts (docs/workspace-suite.md)
enum class ToolSuite { Generic, Workspace };

const char* toString(ToolSuite suite);
std::optional<ToolSuite> parseToolSuite(const std::string& text);

}  // namespace sandbox
