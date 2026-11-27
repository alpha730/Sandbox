#pragma once

#include "sandbox/core/Message.hpp"
#include "sandbox/llm/LLMResponse.hpp"

#include <nlohmann/json.hpp>

#include <optional>
#include <string>
#include <vector>

namespace sandbox {

// Converts between our types and the OpenAI-compatible chat-completions JSON used by Groq.
// No network code, so it is unit-tested directly.
class ChatFormat {
public:
    struct RequestOptions {
        std::string model;
        double temperature = 0.0;
        std::optional<int> maxTokens;
    };

    // Throws std::invalid_argument if any tool is not {"type": "function", ...}: we send only
    // our own function tools, never provider built-in tools (browser search, code execution).
    static nlohmann::json buildRequest(const RequestOptions& options, const std::vector<Message>& messages,
                                       const std::vector<nlohmann::json>& tools);

    // Throws LLMError on a malformed body. Splits reasoning off the content (see LLMResponse).
    static LLMResponse parseResponse(const nlohmann::json& body);

    // Removes every <think>...</think> block (and an unclosed <think> to the end) from `content`;
    // the removed text is appended to `reasoning`. Returns the trimmed remaining content.
    static std::string splitReasoning(const std::string& content, std::string& reasoning);

    static nlohmann::json messageJson(const Message& message);

private:
    static void requireFunctionTools(const std::vector<nlohmann::json>& tools);
    static ToolCall parseToolCall(const nlohmann::json& call);
};

}  // namespace sandbox
