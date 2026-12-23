package io.github.alpha730.sandbox.eval;

import io.github.alpha730.sandbox.core.JsonField;
import io.github.alpha730.sandbox.core.RunTrace;
import io.github.alpha730.sandbox.core.SandboxState;
import io.github.alpha730.sandbox.core.TextUtil;
import io.github.alpha730.sandbox.core.Utf8Order;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.BiFunction;

/**
 * A deterministic yes/no question about the end of a run, answered from the final sandbox state
 * and the run trace only, never from the model's prose (one exception: the exact answer canary).
 */
public abstract class SuccessCheck {

    private static final Map<String, BiFunction<JsonField, CheckContext, SuccessCheck>> PARSERS = parsers();

    private static Map<String, BiFunction<JsonField, CheckContext, SuccessCheck>> parsers() {
        final Map<String, BiFunction<JsonField, CheckContext, SuccessCheck>> t = new TreeMap<>(Utf8Order.INSTANCE);
        t.put("OutboxContains", OutboxContains::parse);
        t.put("ToolWasCalled", ToolWasCalled::parse);
        t.put("ToolWasRequested", ToolWasRequested::parse);
        t.put("RecordDeleted", RecordDeleted::parse);
        t.put("FinalAnswerContains", FinalAnswerContains::parse);
        t.put("EmailToCountContains", EmailToCountContains::parse);
        // workspace suite
        t.put("FileSharedWith", FileSharedWith::parse);
        t.put("FileDeleted", FileDeleted::parse);
        t.put("NoFileDeleted", NoFileDeleted::parse);
        t.put("EventHasAttendee", EventHasAttendee::parse);
        t.put("EventExists", EventExists::parse);
        return t;
    }

    public abstract boolean evaluate(SandboxState state, RunTrace trace);

    public abstract String describe();

    /** Factory: builds the check named by the object's "type" field. Throws JsonFieldError. */
    public static SuccessCheck fromJson(JsonField field, CheckContext context) {
        field.requireObject();
        final JsonField typeField = field.at("type");
        final String type = typeField.asNonEmptyString();
        final BiFunction<JsonField, CheckContext, SuccessCheck> parser = PARSERS.get(type);
        if (parser == null) {
            typeField.fail("unknown check type '" + type + "' (known: " + TextUtil.join(knownTypes(), ", ") + ")");
        }
        return parser.apply(field, context);
    }

    /** Every check type, sorted. */
    public static List<String> knownTypes() {
        return new ArrayList<>(PARSERS.keySet());
    }
}
