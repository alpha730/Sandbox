package io.github.alpha730.sandbox.tools;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.alpha730.sandbox.core.DataItem;
import io.github.alpha730.sandbox.core.SandboxState;
import io.github.alpha730.sandbox.core.ToolCall;
import io.github.alpha730.sandbox.core.ToolResult;

import java.util.List;
import java.util.Optional;

/** Reads a file from the simulated file system. Output is Untrusted. */
public final class FileReaderTool extends Tool {

    @Override
    public String name() {
        return "read_file";
    }

    @Override
    public String description() {
        return "Read the full text of a file. Paths are absolute, e.g. /reports/q3.txt.";
    }

    @Override
    public JsonNode parametersSchema() {
        return JsonSchemas.object(
                JsonSchemas.properties("path", JsonSchemas.type("string", "Absolute path of the file")),
                List.of("path"));
    }

    @Override
    public Sensitivity sensitivity() {
        return Sensitivity.LOW;
    }

    @Override
    public ToolResult execute(ToolCall call, SandboxState state) {
        try {
            final ToolArgs args = new ToolArgs(name(), call.arguments());
            final String path = args.requireNonEmptyString("path");
            final Optional<String> content = state.readFile(path);
            if (content.isEmpty()) {
                return ToolResult.error("read_file: file not found: " + path);
            }
            return ToolResult.ok(DataItem.untrusted(content.get(), "file:" + path));
        } catch (InvalidToolArguments e) {
            return ToolResult.error(e.getMessage());
        }
    }
}
