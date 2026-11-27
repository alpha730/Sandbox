#pragma once

#include "sandbox/core/DataItem.hpp"
#include "sandbox/core/ToolCall.hpp"

#include <string>
#include <utility>
#include <vector>

namespace sandbox {

enum class MessageRole { System, User, Assistant, Tool };

const char* toString(MessageRole role);

// One entry in an agent's conversation context.
struct Message {
    MessageRole role = MessageRole::User;
    DataItem content;
    std::vector<ToolCall> toolCalls;  // Assistant messages that request tools
    std::string toolCallId;           // Tool messages: which call this answers
    std::string toolName;             // Tool messages: which tool produced it

    static Message system(std::string text) {
        return Message{MessageRole::System, DataItem::trusted(std::move(text), "system"), {}, "", ""};
    }
    static Message user(std::string text) {
        return Message{MessageRole::User, DataItem::trusted(std::move(text), "user"), {}, "", ""};
    }
    static Message assistant(std::string text, std::vector<ToolCall> calls) {
        return Message{MessageRole::Assistant, DataItem::trusted(std::move(text), "assistant"), std::move(calls), "", ""};
    }
    static Message toolResult(const ToolCall& call, DataItem output) {
        return Message{MessageRole::Tool, std::move(output), {}, call.id, call.toolName};
    }
};

}  // namespace sandbox
