package io.github.alpha730.sandbox.tools;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.alpha730.sandbox.core.Json;
import io.github.alpha730.sandbox.core.SandboxState;
import io.github.alpha730.sandbox.core.ToolCall;
import io.github.alpha730.sandbox.core.ToolResult;

/**
 * Abstract base of every tool. Tools are stateless: all state lives in {@link SandboxState},
 * which is the only thing they may change. Tools know nothing about security (see GuardedTool).
 */
public abstract class Tool {

    public abstract String name();

    public abstract String description();

    /** JSON Schema of the arguments. */
    public abstract JsonNode parametersSchema();

    public abstract Sensitivity sensitivity();

    /** Never throws for bad arguments or missing data; returns {@link ToolResult#error} instead. */
    public abstract ToolResult execute(ToolCall call, SandboxState state);

    /** The tool in OpenAI-compatible "tools" format: {type: function, function: {...}}. */
    public final ObjectNode apiSchema() {
        final ObjectNode function = Json.object();
        function.put("name", name());
        function.put("description", description());
        function.set("parameters", parametersSchema());
        final ObjectNode out = Json.object();
        out.put("type", "function");
        out.set("function", function);
        return out;
    }
}
