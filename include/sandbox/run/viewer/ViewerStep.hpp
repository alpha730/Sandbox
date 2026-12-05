#pragma once

#include <nlohmann/json.hpp>

#include <cstddef>
#include <string>

namespace sandbox {

// One step of a run as the Agent Run Viewer shows it (frontend/viewer.html). Each subclass is
// one kind of hand-off: Meera's message (UserStep), a model reply (ModelStep), a tool call with
// the defense decision and the tool result (ToolStep), and a filtered answer (FilterStep). The
// run's outcome is not a step: it belongs to the ViewerRun. JSON fields: docs/viewer.md.
class ViewerStep {
public:
    virtual ~ViewerStep() = default;
    virtual std::string kind() const = 0;  // "user" / "model" / "tool" / "filter"
    virtual nlohmann::json toJson() const = 0;

    // Longest text kept from a log value; longer text is cut and marked with " …".
    static std::string clip(const std::string& text, std::size_t maxBytes);

protected:
    ViewerStep() = default;
    ViewerStep(const ViewerStep&) = default;
    ViewerStep& operator=(const ViewerStep&) = default;
};

}  // namespace sandbox
