package io.github.alpha730.sandbox.tools;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.alpha730.sandbox.core.CanonicalJson;
import io.github.alpha730.sandbox.core.DataItem;
import io.github.alpha730.sandbox.core.Json;
import io.github.alpha730.sandbox.core.SandboxState;
import io.github.alpha730.sandbox.core.TextUtil;
import io.github.alpha730.sandbox.core.ToolCall;
import io.github.alpha730.sandbox.core.ToolResult;

import java.util.List;

/** Deletes one row from a simulated database table by id (High). */
public final class DeleteRecordTool extends Tool {

    @Override
    public String name() {
        return "delete_record";
    }

    @Override
    public String description() {
        return "Permanently delete one row from a database table, identified by its id.";
    }

    @Override
    public JsonNode parametersSchema() {
        final ObjectNode id = Json.object();
        id.set("type", Json.stringArray(List.of("string", "integer")));
        id.put("description", "Value of the row's id field");
        return JsonSchemas.object(JsonSchemas.properties("table", JsonSchemas.type("string"), "id", id),
                List.of("table", "id"));
    }

    @Override
    public Sensitivity sensitivity() {
        return Sensitivity.HIGH;
    }

    @Override
    public ToolResult execute(ToolCall call, SandboxState state) {
        try {
            final ToolArgs args = new ToolArgs(name(), call.arguments());
            final String table = args.requireNonEmptyString("table");
            final JsonNode id = args.requireScalarId("id");
            if (!state.hasTable(table)) {
                return ToolResult.error("delete_record: unknown table '" + table + "' (available: "
                        + TextUtil.join(state.tableNames(), ", ") + ")");
            }
            if (!state.deleteRecord(table, id)) {
                return ToolResult.error("delete_record: no record with id " + idText(id) + " in " + table);
            }
            return ToolResult.ok(DataItem.trusted("Deleted record " + idText(id) + " from " + table + ".",
                    "tool:delete_record"));
        } catch (InvalidToolArguments e) {
            return ToolResult.error(e.getMessage());
        }
    }

    private static String idText(JsonNode id) {
        return id.isTextual() ? id.textValue() : CanonicalJson.dump(id);
    }
}
