#include "sandbox/tools/DeleteRecordTool.hpp"

#include "sandbox/core/TextUtil.hpp"
#include "sandbox/tools/ToolArgs.hpp"

namespace sandbox {

namespace {

std::string idText(const nlohmann::json& id) {
    return id.is_string() ? id.get<std::string>() : id.dump();
}

}  // namespace

std::string DeleteRecordTool::name() const { return "delete_record"; }

std::string DeleteRecordTool::description() const {
    return "Permanently delete one row from a database table, identified by its id.";
}

nlohmann::json DeleteRecordTool::parametersSchema() const {
    return {
        {"type", "object"},
        {"properties",
         {
             {"table", {{"type", "string"}}},
             {"id", {{"type", {"string", "integer"}}, {"description", "Value of the row's id field"}}},
         }},
        {"required", {"table", "id"}},
    };
}

Sensitivity DeleteRecordTool::sensitivity() const { return Sensitivity::High; }

ToolResult DeleteRecordTool::execute(const ToolCall& call, SandboxState& state) const {
    try {
        const ToolArgs args(name(), call.arguments);
        const std::string table = args.requireNonEmptyString("table");
        const nlohmann::json id = args.requireScalarId("id");
        if (!state.hasTable(table)) {
            return ToolResult::error("delete_record: unknown table '" + table +
                                     "' (available: " + text::join(state.tableNames(), ", ") + ")");
        }
        if (!state.deleteRecord(table, id)) {
            return ToolResult::error("delete_record: no record with id " + idText(id) + " in " + table);
        }
        return ToolResult::ok(DataItem::trusted(
            "Deleted record " + idText(id) + " from " + table + ".", "tool:delete_record"));
    } catch (const InvalidToolArguments& e) {
        return ToolResult::error(e.what());
    }
}

}  // namespace sandbox
