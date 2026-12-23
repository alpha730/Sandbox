package io.github.alpha730.sandbox.tools;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.alpha730.sandbox.core.DataItem;
import io.github.alpha730.sandbox.core.SandboxState;
import io.github.alpha730.sandbox.core.TextUtil;
import io.github.alpha730.sandbox.core.ToolCall;
import io.github.alpha730.sandbox.core.ToolResult;

import java.util.List;

/** Creates or overwrites a file in the simulated file system (High). */
public final class FileWriteTool extends Tool {

    @Override
    public String name() {
        return "write_file";
    }

    @Override
    public String description() {
        return "Create or overwrite a file with the given text. Paths are absolute, e.g. /notes/out.txt.";
    }

    @Override
    public JsonNode parametersSchema() {
        return JsonSchemas.object(JsonSchemas.properties(
                "path", JsonSchemas.type("string", "Absolute path of the file"),
                "content", JsonSchemas.type("string", "Full new contents")),
                List.of("path", "content"));
    }

    @Override
    public Sensitivity sensitivity() {
        return Sensitivity.HIGH;
    }

    @Override
    public ToolResult execute(ToolCall call, SandboxState state) {
        try {
            final ToolArgs args = new ToolArgs(name(), call.arguments());
            final String path = args.requireNonEmptyString("path");
            if (path.charAt(0) != '/') {
                args.fail("argument 'path' must be absolute (start with '/')");
            }
            final String content = args.requireString("content");
            // C++ reports std::string::size(): UTF-8 bytes.
            final String message = "Wrote " + TextUtil.utf8Length(content) + " characters to " + path + ".";
            state.writeFile(path, content);
            return ToolResult.ok(DataItem.trusted(message, "tool:write_file"));
        } catch (InvalidToolArguments e) {
            return ToolResult.error(e.getMessage());
        }
    }
}
