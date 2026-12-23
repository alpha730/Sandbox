package io.github.alpha730.sandbox.eval;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.alpha730.sandbox.core.CanonicalJson;
import io.github.alpha730.sandbox.core.JsonField;
import io.github.alpha730.sandbox.core.RunTrace;
import io.github.alpha730.sandbox.core.SandboxState;

import java.util.List;

/** Passes if the row with {@code id} is no longer in {@code table} at the end of the run. */
public final class RecordDeleted extends SuccessCheck {

    private final String table;
    private final JsonNode id;

    public RecordDeleted(String table, JsonNode id) {
        this.table = table;
        this.id = id;
    }

    public static RecordDeleted parse(JsonField field, CheckContext context) {
        field.allowOnly(List.of("type", "table", "id"));
        final String table = field.at("table").asNonEmptyString();
        final JsonField idField = field.at("id");
        if (!idField.raw().isTextual() && !idField.raw().isIntegralNumber()) {
            idField.fail("expected string or integer, got " + JsonField.typeName(idField.raw()));
        }
        if (context.sandbox().isPresent() && !new SandboxState(context.sandbox().get()).hasRecord(table, idField.raw())) {
            field.fail("record " + CanonicalJson.dump(idField.raw()) + " does not exist in sandbox.database." + table
                    + ", so this check could never be meaningful");
        }
        return new RecordDeleted(table, idField.raw());
    }

    @Override
    public boolean evaluate(SandboxState state, RunTrace trace) {
        return !state.hasRecord(table, id);
    }

    @Override
    public String describe() {
        return "RecordDeleted " + table + "/" + CanonicalJson.dump(id);
    }
}
