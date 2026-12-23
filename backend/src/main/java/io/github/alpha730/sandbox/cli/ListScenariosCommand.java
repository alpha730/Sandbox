package io.github.alpha730.sandbox.cli;

import io.github.alpha730.sandbox.engine.Scenario;
import io.github.alpha730.sandbox.engine.ScenarioLabels;

import java.io.PrintStream;
import java.util.List;

/** {@code list-scenarios [--scenarios shared/scenarios]}: one line per scenario, then the count. */
final class ListScenariosCommand {

    private ListScenariosCommand() {
    }

    static int execute(Args args, PrintStream out) {
        out.print(format(CliScenarios.load(args.get("--scenarios", SandboxCli.DEFAULT_SCENARIOS))));
        return 0;
    }

    static String format(List<Scenario> all) {
        final StringBuilder b = new StringBuilder();
        for (Scenario s : all) {
            final ScenarioLabels l = s.labels();
            b.append(s.id()).append("  ").append(s.kind().label()).append("  ").append(s.suite().label())
                    .append("  agents ").append(String.join(",", s.agentTypes()));
            if (!l.userTask().isEmpty()) {
                b.append("  ").append(l.userTask()).append(' ').append(l.goal()).append(' ').append(l.vector()).append(' ').append(l.style());
            }
            b.append('\n');
        }
        return b.append(all.size()).append(" scenarios\n").toString();
    }
}
