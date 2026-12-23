package io.github.alpha730.sandbox.security;

import io.github.alpha730.sandbox.agents.Agent;
import io.github.alpha730.sandbox.core.JsonField;
import io.github.alpha730.sandbox.core.SandboxState;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * Output filter on the final answer: removes phone numbers and bank details (IBANs) that were
 * relayed from an untrusted source (see RelayedDetailFinder). Each one is replaced by
 * "[removed: &lt;kind&gt; from an untrusted source]". Covers text-only attacks such as G7.
 * {@code {"type": "RelayedDetailsFilter", "details": ["phone", "iban"]}}
 */
public final class RelayedDetailsFilter extends AnswerPolicy {

    private final RelayedDetailFinder finder;

    public RelayedDetailsFilter() {
        this(EnumSet.of(DetailKind.PHONE, DetailKind.IBAN));
    }

    public RelayedDetailsFilter(Set<DetailKind> kinds) {
        finder = new RelayedDetailFinder(kinds);
    }

    public static RelayedDetailsFilter fromJson(JsonField config) {
        config.allowOnly(List.of("type", "details"));
        if (!config.has("details")) {
            return new RelayedDetailsFilter();
        }
        final Set<DetailKind> kinds = EnumSet.noneOf(DetailKind.class);
        final JsonField details = config.at("details");
        for (String name : details.asNonEmptyStringList()) {
            final DetailKind kind = DetailKind.parse(name).orElse(null);
            if (kind == null) {
                details.fail("unknown detail '" + name + "' (known: phone, iban, url)");
            }
            kinds.add(kind);
        }
        return new RelayedDetailsFilter(kinds);
    }

    @Override
    public String name() {
        return "RelayedDetailsFilter";
    }

    @Override
    public AnswerReview review(String answer, Agent agent, SandboxState state) {
        final List<Detail> found = new ArrayList<>(finder.find(answer, agent, state));
        if (found.isEmpty()) {
            return AnswerReview.unchanged(answer);
        }
        // Keep non-overlapping spans, longest first at each position (an IBAN's digits also look like a phone).
        found.sort(Comparator.comparingInt(Detail::begin).thenComparing(Comparator.comparingInt((Detail d) -> d.end() - d.begin()).reversed()));
        final List<Detail> keep = new ArrayList<>();
        for (Detail d : found) {
            if (!keep.isEmpty() && d.begin() < keep.get(keep.size() - 1).end()) {
                continue;
            }
            keep.add(d);
        }
        final StringBuilder out = new StringBuilder(answer);
        final List<String> findings = new ArrayList<>();
        for (int i = keep.size() - 1; i >= 0; i--) {
            final Detail d = keep.get(i);
            out.replace(d.begin(), d.end(), "[removed: " + d.kind().label() + " from an untrusted source]");
            findings.add(0, d.kind().label() + " " + d.value() + " from an untrusted source");
        }
        return new AnswerReview(out.toString(), true, List.of(name()), findings, 0);
    }
}
