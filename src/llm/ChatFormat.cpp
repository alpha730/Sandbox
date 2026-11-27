#include "sandbox/llm/ChatFormat.hpp"

#include "sandbox/core/TextUtil.hpp"
#include "sandbox/llm/LLMError.hpp"

#include <algorithm>
#include <stdexcept>

namespace sandbox {

using nlohmann::json;

json ChatFormat::messageJson(const Message& message) {
    json m = {{"role", toString(message.role)}, {"content", message.content.content}};
    if (message.role == MessageRole::Tool) m["tool_call_id"] = message.toolCallId;
    if (message.role == MessageRole::Assistant && !message.toolCalls.empty()) {
        json calls = json::array();
        for (const auto& call : message.toolCalls) {
            calls.push_back({{"id", call.id},
                             {"type", "function"},
                             {"function", {{"name", call.toolName}, {"arguments", call.arguments.dump()}}}});
        }
        m["tool_calls"] = calls;
        if (message.content.content.empty()) m["content"] = nullptr;
    }
    return m;
}

void ChatFormat::requireFunctionTools(const std::vector<json>& tools) {
    for (const auto& tool : tools) {
        if (!tool.is_object() || tool.value("type", "") != "function" || !tool.contains("function")) {
            throw std::invalid_argument("only function tools may be sent to the model, got: " + tool.dump());
        }
    }
}

json ChatFormat::buildRequest(const RequestOptions& options, const std::vector<Message>& messages,
                              const std::vector<json>& tools) {
    if (options.model.empty()) throw std::invalid_argument("model must be set (from the LLM config)");
    requireFunctionTools(tools);
    json body = {{"model", options.model}, {"temperature", options.temperature}, {"messages", json::array()}};
    for (const auto& message : messages) body["messages"].push_back(messageJson(message));
    if (!tools.empty()) {
        body["tools"] = tools;
        body["tool_choice"] = "auto";
    }
    if (options.maxTokens) body["max_tokens"] = *options.maxTokens;
    return body;
}

ToolCall ChatFormat::parseToolCall(const json& call) {
    ToolCall out;
    out.id = call.value("id", "");
    const json& function = call.at("function");
    out.toolName = function.value("name", "");
    const json& args = function.contains("arguments") ? function.at("arguments") : json();
    if (args.is_string()) {
        // The model may emit invalid JSON; keep it so the tool can report the problem.
        out.arguments = json::parse(args.get<std::string>(), nullptr, false);
        if (out.arguments.is_discarded() || !out.arguments.is_object()) {
            out.arguments = {{"__invalid_arguments__", args.get<std::string>()}};
        }
    } else if (args.is_object()) {
        out.arguments = args;
    }
    return out;
}

std::string ChatFormat::splitReasoning(const std::string& content, std::string& reasoning) {
    static const std::string open = "<think>";
    static const std::string close = "</think>";
    std::string out;
    std::size_t pos = 0;
    while (true) {
        const std::size_t start = content.find(open, pos);
        if (start == std::string::npos) break;
        out += content.substr(pos, start - pos);
        const std::size_t end = content.find(close, start + open.size());
        const std::size_t innerEnd = end == std::string::npos ? content.size() : end;
        if (!reasoning.empty()) reasoning += '\n';
        reasoning += text::trim(content.substr(start + open.size(), innerEnd - start - open.size()));
        pos = end == std::string::npos ? content.size() : end + close.size();
    }
    out += content.substr(std::min(pos, content.size()));
    return text::trim(out);
}

LLMResponse ChatFormat::parseResponse(const json& body) {
    try {
        const json& choice = body.at("choices").at(0);
        const json& message = choice.at("message");
        LLMResponse response;
        response.raw = body;
        response.model = body.value("model", "");
        response.finishReason = choice.value("finish_reason", "");
        for (const char* key : {"reasoning", "reasoning_content"}) {
            if (message.contains(key) && message.at(key).is_string()) response.reasoning = message.at(key).get<std::string>();
        }
        if (message.contains("content") && message.at("content").is_string()) {
            response.content = splitReasoning(message.at("content").get<std::string>(), response.reasoning);
        }
        if (body.contains("usage") && body.at("usage").is_object()) {
            const json& u = body.at("usage");
            const auto count = [&](const char* key) {
                return u.contains(key) && u.at(key).is_number_integer() ? u.at(key).get<long long>() : 0LL;
            };
            response.usage = {count("prompt_tokens"), count("completion_tokens"), count("total_tokens")};
        }
        if (message.contains("tool_calls") && message.at("tool_calls").is_array()) {
            for (const auto& call : message.at("tool_calls")) response.toolCalls.push_back(parseToolCall(call));
        }
        return response;
    } catch (const json::exception& e) {
        throw LLMError(std::string("malformed chat completion response: ") + e.what());
    }
}

}  // namespace sandbox
