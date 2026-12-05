#include "sandbox/serve/ControlledStrategy.hpp"

#include "sandbox/llm/LLMError.hpp"

namespace sandbox {

AgentAction ControlledStrategy::nextAction(const std::vector<Message>& context, const std::vector<nlohmann::json>& toolSchemas) {
    if (!signals_.sleepFor(stepDelay_)) throw LLMError(kStopped);
    return inner_->nextAction(context, toolSchemas);
}

}  // namespace sandbox
