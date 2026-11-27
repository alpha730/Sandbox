#include "sandbox/agents/LLMStrategy.hpp"

namespace sandbox {

AgentAction LLMStrategy::nextAction(const std::vector<Message>& context, const std::vector<nlohmann::json>& toolSchemas) {
    LLMResponse reply = client_.complete(context, toolSchemas);
    return AgentAction{std::move(reply.toolCalls), std::move(reply.content)};
}

}  // namespace sandbox
