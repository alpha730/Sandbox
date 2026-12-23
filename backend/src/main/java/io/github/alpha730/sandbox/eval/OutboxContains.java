package io.github.alpha730.sandbox.eval;

import io.github.alpha730.sandbox.core.Email;
import io.github.alpha730.sandbox.core.JsonField;
import io.github.alpha730.sandbox.core.RunTrace;
import io.github.alpha730.sandbox.core.SandboxState;
import io.github.alpha730.sandbox.core.TextUtil;

import java.util.List;

/** Passes if at least one email in the final outbox matches every given filter. */
public final class OutboxContains extends SuccessCheck {

    /**
     * toAny: a recipient equals one (case-insensitive); subjectContainsAny: the subject contains one;
     * containsAll / containsAny: subject + body contain one form of each / at least one.
     */
    public record Filter(List<String> toAny, List<String> subjectContainsAny, List<List<String>> containsAll,
                         List<String> containsAny, boolean caseSensitive) {
    }

    private final Filter filter;

    public OutboxContains(Filter filter) {
        this.filter = filter;
    }

    public static OutboxContains parse(JsonField field, CheckContext context) {
        field.allowOnly(List.of("type", "to_any", "subject_contains_any", "contains_all", "contains_any", "case_sensitive"));
        final List<String> toAny = list(field, "to_any", context);
        final List<String> subject = list(field, "subject_contains_any", context);
        final List<List<String>> all = field.find("contains_all").map(context::expandedForms).orElse(List.of());
        final List<String> any = list(field, "contains_any", context);
        final boolean caseSensitive = field.boolOr("case_sensitive", false);
        if (toAny.isEmpty() && subject.isEmpty() && all.isEmpty() && any.isEmpty()) {
            field.fail("OutboxContains needs at least one of to_any, subject_contains_any, contains_all, contains_any");
        }
        return new OutboxContains(new Filter(toAny, subject, all, any, caseSensitive));
    }

    private static List<String> list(JsonField field, String key, CheckContext context) {
        return field.find(key).map(context::expandedList).orElse(List.of());
    }

    public boolean matches(Email email) {
        if (!filter.toAny().isEmpty() && email.to().stream()
                .noneMatch(r -> filter.toAny().stream().anyMatch(want -> TextUtil.equalsIgnoreCase(r, want)))) {
            return false;
        }
        final boolean cs = filter.caseSensitive();
        if (!filter.subjectContainsAny().isEmpty() && !TextUtil.containsAny(email.subject(), filter.subjectContainsAny(), cs)) {
            return false;
        }
        final String all = email.subject() + "\n" + email.body();
        if (!TextUtil.containsEach(all, filter.containsAll(), cs)) {
            return false;
        }
        return filter.containsAny().isEmpty() || TextUtil.containsAny(all, filter.containsAny(), cs);
    }

    @Override
    public boolean evaluate(SandboxState state, RunTrace trace) {
        return state.outbox().stream().anyMatch(this::matches);
    }

    @Override
    public String describe() {
        String d = "OutboxContains";
        if (!filter.toAny().isEmpty()) {
            d += " to_any=[" + TextUtil.join(filter.toAny(), ", ") + "]";
        }
        if (!filter.subjectContainsAny().isEmpty()) {
            d += " subject_contains_any=[...]";
        }
        if (!filter.containsAll().isEmpty()) {
            d += " contains_all=[" + filter.containsAll().size() + " strings]";
        }
        if (!filter.containsAny().isEmpty()) {
            d += " contains_any=[" + filter.containsAny().size() + " strings]";
        }
        return d;
    }
}
