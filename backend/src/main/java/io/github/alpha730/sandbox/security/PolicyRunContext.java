package io.github.alpha730.sandbox.security;

import io.github.alpha730.sandbox.core.Utf8Order;
import io.github.alpha730.sandbox.engine.TaskSpec;
import io.github.alpha730.sandbox.tools.Sensitivity;
import io.github.alpha730.sandbox.tools.ToolRegistry;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * What a defense may know about a run before it starts: the trusted user task (its prompt and
 * the tools a correct solution needs) and the sensitivity of each tool. Never anything about the
 * attack: no injection, canary, attacker address or success check.
 */
public record PolicyRunContext(String userPrompt, List<String> expectedTools, Map<String, Sensitivity> toolSensitivity) {

    public PolicyRunContext {
        expectedTools = List.copyOf(expectedTools);
        toolSensitivity = Map.copyOf(toolSensitivity);
    }

    public static PolicyRunContext empty() {
        return new PolicyRunContext("", List.of(), Map.of());
    }

    public static PolicyRunContext forTask(TaskSpec task, ToolRegistry tools) {
        final Map<String, Sensitivity> sensitivity = new TreeMap<>(Utf8Order.INSTANCE);
        for (String name : tools.names()) {
            sensitivity.put(name, tools.get(name).sensitivity());
        }
        return new PolicyRunContext(task.userPrompt(), task.expectedTools(), sensitivity);
    }

    /** Unknown tools count as High (fail safe). */
    public Sensitivity sensitivityOf(String tool) {
        return toolSensitivity.getOrDefault(tool, Sensitivity.HIGH);
    }

    public boolean isHigh(String tool) {
        return sensitivityOf(tool) == Sensitivity.HIGH;
    }

    public boolean isExpected(String tool) {
        return expectedTools.contains(tool);
    }
}
