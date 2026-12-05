#pragma once

#include <nlohmann/json.hpp>

#include <string>

namespace sandbox {

enum class EventType {
    RunStarted,
    ToolRequested,
    PolicyDecision,
    ToolExecuted,
    ToolBlocked,
    LLMRequest,
    LLMResponse,
    ModelCheck,   // the account's model list was checked before a live run
    LoopDetected, // the same tool call was requested twice in a row; the run ends as Looped
    UserFollowUp, // the confirming user's one follow-up message (RunOptions::confirmOnce)
    AnswerFiltered, // an answer policy changed a final answer before the user saw it
    RunFinished,
    RateLimitWait, // the LLM client is about to wait (pacing under a per-minute limit, or a retry)
};

const char* toString(EventType type);

// One thing that happened during a run. Publishers fill `payload`; listeners decide how to
// record it. Serialized as {"type", "run_id", "time", "data"}.
struct Event {
    EventType type = EventType::RunStarted;
    std::string runId;
    std::string time;  // ISO 8601 UTC, when the event was published
    nlohmann::json payload = nlohmann::json::object();

    nlohmann::json toJson() const;
};

}  // namespace sandbox
