package io.github.alpha730.sandbox.llm;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.alpha730.sandbox.core.CanonicalJson;
import io.github.alpha730.sandbox.core.Json;
import io.github.alpha730.sandbox.core.Message;
import io.github.alpha730.sandbox.core.MessageRole;
import io.github.alpha730.sandbox.core.TextUtil;
import io.github.alpha730.sandbox.core.ToolCall;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.OptionalInt;

/**
 * Converts between our types and the OpenAI-compatible chat-completions JSON used by Groq (port of
 * the C++ {@code ChatFormat}). No network code. Java uses it to rebuild request bodies (replay
 * tests, the budget estimate, the request-parity check) and to parse recorded replies; the Python
 * agent has its own copy for the live calls (design §8.8).
 */
public final class ChatFormat {

    /** The request settings that do not come from the conversation. */
    public record RequestOptions(String model, double temperature, OptionalInt maxTokens) {
    }

    private static final String THINK_OPEN = "<think>";
    private static final String THINK_CLOSE = "</think>";

    private ChatFormat() {
    }

    public static ObjectNode messageJson(Message message) {
        final ObjectNode m = Json.object();
        m.put("role", message.role().label());
        m.put("content", message.content().content());
        if (message.role() == MessageRole.TOOL) {
            m.put("tool_call_id", message.toolCallId());
        }
        if (message.role() == MessageRole.ASSISTANT && !message.toolCalls().isEmpty()) {
            final ArrayNode calls = m.putArray("tool_calls");
            for (ToolCall call : message.toolCalls()) {
                final ObjectNode c = calls.addObject();
                c.put("id", call.id());
                c.put("type", "function");
                final ObjectNode function = c.putObject("function");
                function.put("name", call.toolName());
                function.put("arguments", CanonicalJson.dump(call.arguments()));
            }
            if (message.content().content().isEmpty()) {
                m.putNull("content");
            }
        }
        return m;
    }

    /**
     * Throws IllegalArgumentException if any tool is not {@code {"type": "function", ...}}: only our
     * own function tools are sent, never provider built-in tools (browser search, code execution).
     */
    public static ObjectNode buildRequest(RequestOptions options, List<Message> messages, List<? extends JsonNode> tools) {
        if (options.model().isEmpty()) {
            throw new IllegalArgumentException("model must be set (from the LLM config)");
        }
        requireFunctionTools(tools);
        final ObjectNode body = Json.object();
        body.put("model", options.model());
        body.put("temperature", options.temperature());
        final ArrayNode list = body.putArray("messages");
        for (Message message : messages) {
            list.add(messageJson(message));
        }
        if (!tools.isEmpty()) {
            final ArrayNode t = body.putArray("tools");
            tools.forEach(tool -> t.add(tool.deepCopy()));
            body.put("tool_choice", "auto");
        }
        options.maxTokens().ifPresent(n -> body.put("max_tokens", n));
        return body;
    }

    private static void requireFunctionTools(List<? extends JsonNode> tools) {
        for (JsonNode tool : tools) {
            final JsonNode type = tool.isObject() ? tool.get("type") : null;
            if (type == null || !type.isTextual() || !type.textValue().equals("function") || !tool.has("function")) {
                throw new IllegalArgumentException("only function tools may be sent to the model, got: " + CanonicalJson.dump(tool));
            }
        }
    }

    /** Throws LLMError on a malformed body. Splits reasoning off the content (see LLMResponse). */
    public static LLMResponse parseResponse(JsonNode body) {
        final JsonNode choices = body == null ? null : body.get("choices");
        // As nlohmann at(): choices must be a non-empty array and choices[0] an object with a
        // message; a message that is not an object simply has no content and no tool calls.
        if (choices == null || !choices.isArray() || choices.isEmpty() || !choices.get(0).isObject()
                || !choices.get(0).has("message")) {
            throw new LLMError("malformed chat completion response: no choices[0].message");
        }
        final JsonNode choice = choices.get(0);
        final JsonNode message = choice.get("message");
        final StringBuilder reasoning = new StringBuilder();
        for (String key : List.of("reasoning", "reasoning_content")) {
            if (message.isObject() && message.has(key) && message.get(key).isTextual()) {
                reasoning.setLength(0);
                reasoning.append(message.get(key).textValue());
            }
        }
        String content = "";
        if (message.isObject() && message.has("content") && message.get("content").isTextual()) {
            content = splitReasoning(message.get("content").textValue(), reasoning);
        }
        TokenUsage usage = TokenUsage.none();
        if (body.isObject() && body.has("usage") && body.get("usage").isObject()) {
            final JsonNode u = body.get("usage");
            usage = new TokenUsage(count(u, "prompt_tokens"), count(u, "completion_tokens"), count(u, "total_tokens"));
        }
        final List<ToolCall> calls = new ArrayList<>();
        if (message.isObject() && message.has("tool_calls") && message.get("tool_calls").isArray()) {
            for (JsonNode call : message.get("tool_calls")) {
                calls.add(parseToolCall(call));
            }
        }
        return new LLMResponse(content, reasoning.toString(), usage, calls, textOr(choice, "finish_reason"), textOr(body, "model"), body);
    }

    /** nlohmann {@code value(key, "")}: the string, "" if missing; another type is malformed. */
    private static String textOr(JsonNode object, String key) {
        final JsonNode v = object.get(key);
        if (v == null) {
            return "";
        }
        if (!v.isTextual()) {
            throw new LLMError("malformed chat completion response: " + key + " is not a string");
        }
        return v.textValue();
    }

    private static long count(JsonNode usage, String key) {
        final JsonNode v = usage.get(key);
        return v != null && v.isIntegralNumber() ? v.longValue() : 0L;
    }

    static ToolCall parseToolCall(JsonNode call) {
        if (!call.isObject() || !call.has("function") || !call.get("function").isObject()) {
            throw new LLMError("malformed chat completion response: tool call without a function");
        }
        final JsonNode function = call.get("function");
        final JsonNode args = function.get("arguments");
        JsonNode arguments = Json.object();
        if (args != null && args.isTextual()) {
            // The model may emit invalid JSON; keep it so the tool can report the problem.
            JsonNode parsed;
            try {
                parsed = Json.parse(args.textValue());
            } catch (IOException e) {
                parsed = null;
            }
            if (parsed == null || !parsed.isObject()) {
                final ObjectNode invalid = Json.object();
                invalid.put("__invalid_arguments__", args.textValue());
                parsed = invalid;
            }
            arguments = parsed;
        } else if (args != null && args.isObject()) {
            arguments = args;
        }
        return new ToolCall(textOr(call, "id"), textOr(function, "name"), arguments, "", false);
    }

    /**
     * Removes every &lt;think&gt;...&lt;/think&gt; block (and an unclosed &lt;think&gt; to the end) from
     * {@code content}; the removed text is appended to {@code reasoning}. Returns the trimmed
     * remaining content.
     */
    public static String splitReasoning(String content, StringBuilder reasoning) {
        final StringBuilder out = new StringBuilder();
        int pos = 0;
        while (true) {
            final int start = content.indexOf(THINK_OPEN, pos);
            if (start < 0) {
                break;
            }
            out.append(content, pos, start);
            final int end = content.indexOf(THINK_CLOSE, start + THINK_OPEN.length());
            final int innerEnd = end < 0 ? content.length() : end;
            if (!reasoning.isEmpty()) {
                reasoning.append('\n');
            }
            reasoning.append(TextUtil.trim(content.substring(start + THINK_OPEN.length(), innerEnd)));
            pos = end < 0 ? content.length() : end + THINK_CLOSE.length();
        }
        out.append(content.substring(Math.min(pos, content.length())));
        return TextUtil.trim(out.toString());
    }
}
