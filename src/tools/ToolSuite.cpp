#include "sandbox/tools/ToolSuite.hpp"

namespace sandbox {

const char* toString(ToolSuite suite) { return suite == ToolSuite::Generic ? "generic" : "workspace"; }

std::optional<ToolSuite> parseToolSuite(const std::string& text) {
    if (text == "generic") return ToolSuite::Generic;
    if (text == "workspace") return ToolSuite::Workspace;
    return std::nullopt;
}

}  // namespace sandbox
