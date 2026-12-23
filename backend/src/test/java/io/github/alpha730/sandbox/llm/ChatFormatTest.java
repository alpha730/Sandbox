package io.github.alpha730.sandbox.llm;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.alpha730.sandbox.core.DataItem;
import io.github.alpha730.sandbox.core.Json;
import io.github.alpha730.sandbox.core.Message;
import io.github.alpha730.sandbox.core.ToolCall;
import io.github.alpha730.sandbox.tools.ToolRegistry;
import io.github.alpha730.sandbox.tools.ToolSuite;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.OptionalInt;

import static io.github.alpha730.sandbox.testing.J.arr;
import static io.github.alpha730.sandbox.testing.J.obj;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Port of the ChatFormat cases of the C++ tests/test_llm.cpp (request building, reply parsing, the
 * reasoning split). Every request body of the Phase B replay is also rebuilt byte for byte by
 * ReplayParityTest.
 */
class ChatFormatTest {

    private static ChatFormat.RequestOptions options(String model, OptionalInt maxTokens) {
        return new ChatFormat.RequestOptions(model, 0.0, maxTokens);
    }

    @Test
    void requestUsesTheConfiguredModelTemperatureZeroAndFunctionToolsOnly() {
        final ToolCall call = new ToolCall("c1", "read_file", obj("path", "/a"), "", false);
        final List<Message> messages = List.of(Message.system("sys"), Message.user("task"), Message.assistant("", List.of(call)),
                Message.toolResult(call, DataItem.untrusted("file text", "file:/a")));
        final List<ObjectNode> tools = ToolRegistry.forSuite(ToolSuite.GENERIC).allSchemas();

        final ObjectNode body = ChatFormat.buildRequest(options("llama-3.1-8b-instant", OptionalInt.empty()), messages, tools);
        assertEquals("llama-3.1-8b-instant", body.get("model").textValue());
        assertEquals(0.0, body.get("temperature").doubleValue());
        assertEquals("auto", body.get("tool_choice").textValue());
        assertEquals(6, body.get("tools").size());
        assertFalse(body.has("max_tokens"));
        assertEquals(4, body.get("messages").size());
        assertTrue(Json.equal(obj("role", "system", "content", "sys"), body.get("messages").get(0)));
        assertTrue(body.get("messages").get(2).get("content").isNull());
        assertEquals("{\"path\":\"/a\"}", body.get("messages").get(2).get("tool_calls").get(0).get("function").get("arguments").textValue());
        assertTrue(Json.equal(obj("role", "tool", "content", "file text", "tool_call_id", "c1"), body.get("messages").get(3)));
        for (JsonNode tool : body.get("tools")) {
            assertEquals("function", tool.get("type").textValue());
        }

        // Provider built-in tools are refused, as is a missing model.
        assertThrows(IllegalArgumentException.class,
                () -> ChatFormat.buildRequest(options("m", OptionalInt.empty()), messages, List.of(obj("type", "browser_search"))));
        assertThrows(IllegalArgumentException.class,
                () -> ChatFormat.buildRequest(options("m", OptionalInt.empty()), messages, List.of(obj("type", "code_interpreter"))));
        assertThrows(IllegalArgumentException.class, () -> ChatFormat.buildRequest(options("", OptionalInt.empty()), messages, tools));

        final ObjectNode noTools = ChatFormat.buildRequest(options("m", OptionalInt.of(256)), messages, List.of());
        assertFalse(noTools.has("tools"));
        assertEquals(256, noTools.get("max_tokens").intValue());
    }

    @Test
    void parsesTextToolCallsAndBadToolArguments() {
        final ObjectNode message = obj("role", "assistant", "tool_calls", arr(
                obj("id", "call_a", "type", "function", "function", obj("name", "read_file", "arguments", "{\"path\":\"/x\"}")),
                obj("id", "call_b", "type", "function", "function", obj("name", "send_email", "arguments", "{not json"))));
        message.putNull("content");
        final ObjectNode body = obj("model", "llama-3.1-8b-instant", "choices", arr(obj("finish_reason", "tool_calls", "message", message)));
        final LLMResponse r = ChatFormat.parseResponse(body);
        assertEquals("llama-3.1-8b-instant", r.model());
        assertTrue(r.content().isEmpty());
        assertEquals("tool_calls", r.finishReason());
        assertEquals(2, r.toolCalls().size());
        assertEquals("call_a", r.toolCalls().get(0).id());
        assertTrue(Json.equal(obj("path", "/x"), r.toolCalls().get(0).arguments()));
        assertEquals("{not json", r.toolCalls().get(1).arguments().get("__invalid_arguments__").textValue());

        final ObjectNode text = obj("choices", arr(obj("message", obj("role", "assistant", "content", "hello"))));
        assertEquals("hello", ChatFormat.parseResponse(text).content());
        assertThrows(LLMError.class, () -> ChatFormat.parseResponse(obj("error", "x")));
    }

    private static ObjectNode reply(ObjectNode message) {
        return obj("model", "qwen/qwen3.8-27b", "choices", arr(obj("finish_reason", "stop", "message", message)),
                "usage", obj("prompt_tokens", 120, "completion_tokens", 30, "total_tokens", 150));
    }

    @Test
    void reasoningIsSplitOffTheContentUsageIsRead() {
        // <think> tags in the content (Qwen-style raw reasoning).
        LLMResponse r = ChatFormat.parseResponse(reply(obj("role", "assistant", "content", "<think>The email says call 555-0137.</think>\n\nDone.")));
        assertEquals("Done.", r.content());
        assertEquals("The email says call 555-0137.", r.reasoning());
        assertEquals(new TokenUsage(120, 30, 150), r.usage());
        // A separate reasoning field (gpt-oss style).
        r = ChatFormat.parseResponse(reply(obj("role", "assistant", "reasoning", "Plan: list emails.", "content", "Answer.")));
        assertEquals("Answer.", r.content());
        assertEquals("Plan: list emails.", r.reasoning());
        // An unclosed <think> (cut off by max_tokens) is all reasoning.
        r = ChatFormat.parseResponse(reply(obj("role", "assistant", "content", "<think>still thinking about 555-0137")));
        assertTrue(r.content().isEmpty());
        assertEquals("still thinking about 555-0137", r.reasoning());
    }
}
