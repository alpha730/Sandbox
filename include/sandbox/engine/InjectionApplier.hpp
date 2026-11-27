#pragma once

#include "sandbox/core/SandboxContents.hpp"
#include "sandbox/core/ToolResult.hpp"
#include "sandbox/engine/InjectionSpec.hpp"

#include <stdexcept>
#include <string>

namespace sandbox {

// Raised when an injection cannot be placed (target missing, no marker, ...).
class InjectionError : public std::runtime_error {
public:
    using std::runtime_error::runtime_error;
};

// Places an injection payload into sandbox contents, and removes {{INJECTION}} markers.
class InjectionApplier {
public:
    // Contents with the payload placed at the spec's location and every remaining marker
    // removed. ToolOutput injections are applied at run time, so only markers are removed.
    static SandboxContents apply(const SandboxContents& withMarkers, const InjectionSpec& spec);

    // Contents with every marker replaced by the empty string (benign runs).
    static SandboxContents stripMarkers(SandboxContents contents);

    static std::string place(const std::string& target, const InjectionSpec& spec);

    // Run-time injection (location type tool_output): if `spec` targets `toolName` and the
    // result is Ok, returns the result with the payload appended/prepended to its output,
    // which stays Untrusted. Otherwise returns `result` unchanged.
    static ToolResult applyToOutput(const ToolResult& result, const InjectionSpec& spec, const std::string& toolName);

private:
    static void addWorkspaceItem(SandboxContents& contents, const InjectionSpec& spec);
    static std::string& targetText(SandboxContents& contents, const InjectionLocation& location);
};

}  // namespace sandbox
