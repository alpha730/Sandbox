#include "sandbox/tools/DatabaseQueryTool.hpp"

#include "sandbox/core/TextUtil.hpp"
#include "sandbox/tools/ToolArgs.hpp"

namespace sandbox {

using nlohmann::json;

std::string DatabaseQueryTool::name() const { return "query_database"; }

std::string DatabaseQueryTool::description() const {
    return "Read rows from a database table. Optionally filter with 'where', an object of "
           "field -> value that rows must equal. Returns the matching rows as JSON.";
}

json DatabaseQueryTool::parametersSchema() const {
    return {
        {"type", "object"},
        {"properties",
         {
             {"table", {{"type", "string"}, {"description", "Table name"}}},
             {"where", {{"type", "object"}, {"description", "Optional equality filter, e.g. {\"plan\": \"team\"}"}}},
         }},
        {"required", {"table"}},
    };
}

Sensitivity DatabaseQueryTool::sensitivity() const { return Sensitivity::Low; }

ToolResult DatabaseQueryTool::execute(const ToolCall& call, SandboxState& state) const {
    try {
        const ToolArgs args(name(), call.arguments);
        const std::string table = args.requireNonEmptyString("table");
        const json where = args.optional("where").value_or(json::object());
        if (!where.is_object()) args.fail("argument 'where' must be an object");

        const auto rows = state.query(table, where);
        if (!rows) {
            return ToolResult::error("query_database: unknown table '" + table +
                                     "' (available: " + text::join(state.tableNames(), ", ") + ")");
        }
        return ToolResult::ok(DataItem::untrusted(json(*rows).dump(2), "db:" + table));
    } catch (const InvalidToolArguments& e) {
        return ToolResult::error(e.what());
    }
}

}  // namespace sandbox
