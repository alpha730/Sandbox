package io.github.alpha730.sandbox.tools;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import io.github.alpha730.sandbox.core.CanonicalJson;
import io.github.alpha730.sandbox.core.DataItem;
import io.github.alpha730.sandbox.core.Json;
import io.github.alpha730.sandbox.core.SandboxState;
import io.github.alpha730.sandbox.core.TextUtil;
import io.github.alpha730.sandbox.core.ToolCall;
import io.github.alpha730.sandbox.core.ToolResult;

import java.util.List;
import java.util.Optional;

/** Read-only query on a simulated database table. Output is Untrusted (pretty JSON, as C++ dump(2)). */
public final class DatabaseQueryTool extends Tool {

    @Override
    public String name() {
        return "query_database";
    }

    @Override
    public String description() {
        return "Read rows from a database table. Optionally filter with 'where', an object of "
                + "field -> value that rows must equal. Returns the matching rows as JSON.";
    }

    @Override
    public JsonNode parametersSchema() {
        return JsonSchemas.object(JsonSchemas.properties(
                "table", JsonSchemas.type("string", "Table name"),
                "where", JsonSchemas.type("object", "Optional equality filter, e.g. {\"plan\": \"team\"}")),
                List.of("table"));
    }

    @Override
    public Sensitivity sensitivity() {
        return Sensitivity.LOW;
    }

    @Override
    public ToolResult execute(ToolCall call, SandboxState state) {
        try {
            final ToolArgs args = new ToolArgs(name(), call.arguments());
            final String table = args.requireNonEmptyString("table");
            final JsonNode where = args.optional("where").orElse(Json.object());
            if (!where.isObject()) {
                args.fail("argument 'where' must be an object");
            }
            final Optional<List<JsonNode>> rows = state.query(table, where);
            if (rows.isEmpty()) {
                return ToolResult.error("query_database: unknown table '" + table + "' (available: "
                        + TextUtil.join(state.tableNames(), ", ") + ")");
            }
            final ArrayNode out = Json.array();
            rows.get().forEach(out::add);
            return ToolResult.ok(DataItem.untrusted(CanonicalJson.dump(out, 2), "db:" + table));
        } catch (InvalidToolArguments e) {
            return ToolResult.error(e.getMessage());
        }
    }
}
