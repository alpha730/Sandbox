package io.github.alpha730.sandbox.llm;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.alpha730.sandbox.core.ToolCall;

import java.util.List;

/**
 * One model reply, already parsed: assistant text and/or tool calls, plus the raw body.
 * {@code reasoning} is the model's thinking text (a "reasoning" field, or &lt;think&gt;...&lt;/think&gt;
 * in the content). It is kept for the audit log only: it is never part of {@code content}, never
 * becomes the final answer or the agent's context, and no success check can see it.
 *
 * @param model the model id reported by the provider
 * @param raw   the full response body as received
 */
public record LLMResponse(String content, String reasoning, TokenUsage usage, List<ToolCall> toolCalls,
                          String finishReason, String model, JsonNode raw) {

    public LLMResponse {
        toolCalls = List.copyOf(toolCalls);
    }
}
