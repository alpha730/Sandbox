package io.github.alpha730.sandbox.parity;

import io.github.alpha730.sandbox.engine.Scenario;
import io.github.alpha730.sandbox.engine.ScenarioLabels;

import java.util.List;

/** The C++ {@code sandbox_cli list-scenarios} output format (the Java CLI comes in phase 5). */
final class ScenarioListing {

    private ScenarioListing() {
    }

    static String format(List<Scenario> all) {
        final StringBuilder out = new StringBuilder();
        for (Scenario s : all) {
            final ScenarioLabels l = s.labels();
            out.append(s.id()).append("  ").append(s.kind().label()).append("  ").append(s.suite().label())
                    .append("  agents ").append(String.join(",", s.agentTypes()));
            if (!l.userTask().isEmpty()) {
                out.append("  ").append(l.userTask()).append(' ').append(l.goal()).append(' ').append(l.vector())
                        .append(' ').append(l.style());
            }
            out.append('\n');
        }
        out.append(all.size()).append(" scenarios\n");
        return out.toString();
    }
}
