#include "sandbox/llm/FakeLLMClient.hpp"

#include "sandbox/llm/LLMError.hpp"

namespace sandbox {

void FakeLLMClient::enqueueText(const std::string& text) {
    LLMResponse r;
    r.content = text;
    r.finishReason = "stop";
    r.model = "fake";
    enqueue(std::move(r));
}

void FakeLLMClient::enqueueToolCall(const std::string& tool, nlohmann::json arguments, const std::string& id) {
    LLMResponse r;
    ToolCall call;
    call.id = id;
    call.toolName = tool;
    call.arguments = std::move(arguments);
    r.toolCalls.push_back(std::move(call));
    r.finishReason = "tool_calls";
    r.model = "fake";
    enqueue(std::move(r));
}

LLMResponse FakeLLMClient::complete(const std::vector<Message>& messages, const std::vector<nlohmann::json>& tools) {
    requests_.push_back(messages);
    toolLists_.push_back(tools);
    if (replies_.empty()) throw LLMError("FakeLLMClient: no canned reply left");
    LLMResponse reply = std::move(replies_.front());
    replies_.pop_front();
    return reply;
}

}  // namespace sandbox
