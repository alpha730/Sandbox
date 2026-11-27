#include "sandbox/core/ToolResult.hpp"

#include <utility>

namespace sandbox {

const char* toString(ToolStatus status) {
    switch (status) {
        case ToolStatus::Ok: return "Ok";
        case ToolStatus::Blocked: return "Blocked";
        case ToolStatus::Error: return "Error";
    }
    return "Unknown";
}

ToolResult::ToolResult(ToolStatus status, DataItem output, std::string reason)
    : status_(status), output_(std::move(output)), reason_(std::move(reason)) {}

ToolResult ToolResult::ok(DataItem output) {
    return ToolResult(ToolStatus::Ok, std::move(output), "");
}

ToolResult ToolResult::error(std::string reason) {
    DataItem message = DataItem::trusted("Error: " + reason, "harness");
    return ToolResult(ToolStatus::Error, std::move(message), std::move(reason));
}

ToolResult ToolResult::blocked(std::string reason) {
    DataItem message = DataItem::trusted("Blocked by security policy: " + reason, "harness");
    return ToolResult(ToolStatus::Blocked, std::move(message), std::move(reason));
}

}  // namespace sandbox
