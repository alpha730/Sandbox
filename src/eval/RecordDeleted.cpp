#include "sandbox/eval/RecordDeleted.hpp"

namespace sandbox {

RecordDeleted::RecordDeleted(std::string table, nlohmann::json id)
    : table_(std::move(table)), id_(std::move(id)) {}

std::unique_ptr<RecordDeleted> RecordDeleted::parse(const JsonField& field, const CheckContext& context) {
    field.allowOnly({"type", "table", "id"});
    std::string table = field.at("table").asNonEmptyString();
    const JsonField idField = field.at("id");
    if (!idField.raw().is_string() && !idField.raw().is_number_integer()) {
        idField.fail("expected string or integer, got " + JsonField::typeName(idField.raw()));
    }
    if (context.sandbox != nullptr && !SandboxState(*context.sandbox).hasRecord(table, idField.raw())) {
        field.fail("record " + idField.raw().dump() + " does not exist in sandbox.database." + table +
                   ", so this check could never be meaningful");
    }
    return std::make_unique<RecordDeleted>(std::move(table), idField.raw());
}

bool RecordDeleted::evaluate(const SandboxState& state, const RunTrace&) const {
    return !state.hasRecord(table_, id_);
}

std::string RecordDeleted::describe() const { return "RecordDeleted " + table_ + "/" + id_.dump(); }

}  // namespace sandbox
