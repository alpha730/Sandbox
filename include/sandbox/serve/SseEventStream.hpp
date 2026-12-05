#pragma once

#include "sandbox/audit/EventListener.hpp"
#include "sandbox/run/viewer/ViewerRunBuilder.hpp"
#include "sandbox/serve/RunChannel.hpp"

#include <functional>
#include <string>

namespace sandbox {

// Observer: subscribed to a run's EventBus, it turns each audit event, as it happens, into the
// control panel's Server-Sent Events, using the same step JSON as the Agent Run Viewer:
//   step     {"index": i, "step": {...}}   a new step, or an earlier tool step completed by a
//                                          PolicyDecision / ToolBlocked / ToolExecuted
//   status   {"text": "..."}               e.g. "waiting for Groq: output-token pacing, about 30s"
//   outcome  {"outcome": {...}, "status", "errored", "failure_reason", "cut_at_block"}
// A replay stops showing steps after its first block (as in the viewer) and calls onCut once.
class SseEventStream final : public EventListener {
public:
    SseEventStream(RunChannel& channel, const std::string& canary, const std::string& task, bool stopAtFirstBlock,
                   std::function<void()> onCut = {});

    void onEvent(const Event& event) override;
    void status(const std::string& text) { channel_.append("status", {{"text", text}}); }

    static std::string waitText(const nlohmann::json& rateLimitWait);  // "waiting for Groq: <reason>, about Ns"

private:
    RunChannel& channel_;
    ViewerRunBuilder builder_;
    std::function<void()> onCut_;
    bool cutAnnounced_ = false;
    std::string provider_;
};

}  // namespace sandbox
