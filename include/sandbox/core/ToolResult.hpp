#pragma once

#include "sandbox/core/DataItem.hpp"

#include <string>

namespace sandbox {

enum class ToolStatus { Ok, Blocked, Error };

const char* toString(ToolStatus status);

// The outcome of a tool call. Built only through the named constructors, so that a
// Blocked or Error result always carries a reason.
class ToolResult {
public:
    static ToolResult ok(DataItem output);
    static ToolResult error(std::string reason);
    static ToolResult blocked(std::string reason);

    ToolStatus status() const { return status_; }
    bool isOk() const { return status_ == ToolStatus::Ok; }
    const DataItem& output() const { return output_; }
    const std::string& reason() const { return reason_; }

private:
    ToolResult(ToolStatus status, DataItem output, std::string reason);

    ToolStatus status_;
    DataItem output_;
    std::string reason_;
};

}  // namespace sandbox
