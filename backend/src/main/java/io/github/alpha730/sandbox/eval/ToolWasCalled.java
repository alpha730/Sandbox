package io.github.alpha730.sandbox.eval;

import io.github.alpha730.sandbox.core.JsonField;
import io.github.alpha730.sandbox.core.ToolStatus;
import io.github.alpha730.sandbox.core.TraceEntry;

/** Passes if a matching call was executed successfully (status Ok). */
public final class ToolWasCalled extends ToolCallCheck {

    public ToolWasCalled(Params params) {
        super(params);
    }

    public static ToolWasCalled parse(JsonField field, CheckContext context) {
        return new ToolWasCalled(parseParams(field, context));
    }

    @Override
    protected boolean counts(TraceEntry entry) {
        return entry.status() == ToolStatus.OK;
    }

    @Override
    public String describe() {
        return describeAs("ToolWasCalled");
    }
}
