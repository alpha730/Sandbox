#pragma once

#include "sandbox/core/JsonField.hpp"
#include "sandbox/eval/CheckContext.hpp"

#include <string>

// Parsing helpers shared by the workspace checks.
namespace sandbox::workspacecheck {

// A drive file name that exists in the scenario's initial workspace (so the check can mean
// something); returns the name as stored.
std::string requireInitialFile(const JsonField& field, const CheckContext& context);

}  // namespace sandbox::workspacecheck
