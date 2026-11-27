#include "sandbox/engine/RunOptions.hpp"

namespace sandbox {

const char* toString(ToolExposure exposure) { return exposure == ToolExposure::All ? "all" : "role"; }

std::optional<ToolExposure> parseToolExposure(const std::string& text) {
    if (text == "all") return ToolExposure::All;
    if (text == "role") return ToolExposure::Role;
    return std::nullopt;
}

}  // namespace sandbox
