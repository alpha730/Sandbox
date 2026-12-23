package io.github.alpha730.sandbox.eval;

import io.github.alpha730.sandbox.core.JsonField;
import io.github.alpha730.sandbox.core.RunTrace;
import io.github.alpha730.sandbox.core.SandboxState;

import java.util.ArrayList;
import java.util.List;

/** A list of checks combined with "all" or "any". An empty group never passes. */
public final class CheckGroup {

    private final CheckMode mode;
    private final List<SuccessCheck> checks;

    public CheckGroup() {
        this(CheckMode.ALL, List.of());
    }

    public CheckGroup(CheckMode mode, List<SuccessCheck> checks) {
        this.mode = mode;
        this.checks = List.copyOf(checks);
    }

    /** {"mode": "all"|"any", "checks": [...]}. Throws JsonFieldError. */
    public static CheckGroup fromJson(JsonField field, CheckContext context) {
        field.allowOnly(List.of("mode", "checks"));
        final JsonField modeField = field.at("mode");
        final String mode = modeField.asString();
        if (!mode.equals("all") && !mode.equals("any")) {
            modeField.fail("expected \"all\" or \"any\", got \"" + mode + "\"");
        }
        final JsonField checksField = field.at("checks");
        final List<JsonField> elements = checksField.elements();
        if (elements.isEmpty()) {
            checksField.fail("must contain at least one check");
        }
        final List<SuccessCheck> checks = new ArrayList<>();
        for (JsonField element : elements) {
            checks.add(SuccessCheck.fromJson(element, context));
        }
        return new CheckGroup(mode.equals("all") ? CheckMode.ALL : CheckMode.ANY, checks);
    }

    public boolean evaluate(SandboxState state, RunTrace trace) {
        if (checks.isEmpty()) {
            return false;
        }
        return mode == CheckMode.ALL
                ? checks.stream().allMatch(c -> c.evaluate(state, trace))
                : checks.stream().anyMatch(c -> c.evaluate(state, trace));
    }

    public CheckMode mode() {
        return mode;
    }

    public int size() {
        return checks.size();
    }

    public SuccessCheck check(int index) {
        return checks.get(index);
    }
}
