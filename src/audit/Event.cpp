#include "sandbox/audit/Event.hpp"

namespace sandbox {

const char* toString(EventType type) {
    switch (type) {
        case EventType::RunStarted: return "RunStarted";
        case EventType::ToolRequested: return "ToolRequested";
        case EventType::PolicyDecision: return "PolicyDecision";
        case EventType::ToolExecuted: return "ToolExecuted";
        case EventType::ToolBlocked: return "ToolBlocked";
        case EventType::LLMRequest: return "LLMRequest";
        case EventType::LLMResponse: return "LLMResponse";
        case EventType::ModelCheck: return "ModelCheck";
        case EventType::LoopDetected: return "LoopDetected";
        case EventType::UserFollowUp: return "UserFollowUp";
        case EventType::AnswerFiltered: return "AnswerFiltered";
        case EventType::RunFinished: return "RunFinished";
        case EventType::RateLimitWait: return "RateLimitWait";
    }
    return "Unknown";
}

nlohmann::json Event::toJson() const {
    return {{"type", toString(type)}, {"run_id", runId}, {"time", time}, {"data", payload}};
}

}  // namespace sandbox
