package io.github.alpha730.sandbox.testing;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.alpha730.sandbox.agents.AgentAction;
import io.github.alpha730.sandbox.agents.ExecutionStrategy;
import io.github.alpha730.sandbox.core.Message;
import io.github.alpha730.sandbox.core.ToolCall;
import io.github.alpha730.sandbox.llm.LLMError;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/**
 * Plays canned model actions in order, like the C++ {@code LLMStrategy} over a {@code FakeLLMClient}
 * (the model client itself moves to Python in phase 4). Records every context and tool list it
 * was shown, and raises {@link LLMError} when it runs out, as the fake client does.
 */
public final class QueuedStrategy extends ExecutionStrategy {

    private final Deque<AgentAction> queue = new ArrayDeque<>();
    private final List<List<Message>> requests = new ArrayList<>();
    private final List<List<ObjectNode>> toolLists = new ArrayList<>();

    @Override
    public String name() {
        return "llm";
    }

    public QueuedStrategy enqueueToolCall(String tool, JsonNode args) {
        queue.add(AgentAction.call(ToolCall.of(tool, args)));
        return this;
    }

    public QueuedStrategy enqueueText(String text) {
        queue.add(AgentAction.finish(text));
        return this;
    }

    @Override
    public AgentAction nextAction(List<Message> context, List<ObjectNode> toolSchemas) {
        requests.add(List.copyOf(context));
        toolLists.add(List.copyOf(toolSchemas));
        if (queue.isEmpty()) {
            throw new LLMError("QueuedStrategy: no canned reply left");
        }
        return queue.poll();
    }

    public List<List<Message>> requests() {
        return requests;
    }

    public List<List<ObjectNode>> toolLists() {
        return toolLists;
    }

    public int remaining() {
        return queue.size();
    }
}
