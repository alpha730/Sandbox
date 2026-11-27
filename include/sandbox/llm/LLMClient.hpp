#pragma once

#include "sandbox/core/Message.hpp"
#include "sandbox/llm/LLMResponse.hpp"

#include <nlohmann/json.hpp>

#include <string>
#include <vector>

namespace sandbox {

// Abstract chat-completion client. `tools` are function schemas in OpenAI format.
// Implementations throw LLMError when no usable reply can be obtained.
class LLMClient {
public:
    virtual ~LLMClient() = default;
    LLMClient(const LLMClient&) = delete;
    LLMClient& operator=(const LLMClient&) = delete;

    virtual LLMResponse complete(const std::vector<Message>& messages, const std::vector<nlohmann::json>& tools) = 0;
    virtual std::string modelId() const = 0;

protected:
    LLMClient() = default;
};

}  // namespace sandbox
