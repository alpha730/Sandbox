package io.github.alpha730.sandbox.run;

import io.github.alpha730.sandbox.agents.AgentFactory;
import io.github.alpha730.sandbox.engine.Scenario;
import io.github.alpha730.sandbox.security.DefenseConfig;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * What an experiment runs: scenarios × defense configs × agent types × repeats (port of the C++
 * {@code ExperimentPlan}). {@link #runs()} lists the runs in the C++ ExperimentRunner order.
 *
 * @param agents agent types; "default" means each scenario's first agent type. A type from
 *               another suite than the scenario is skipped (an unknown type throws).
 */
public record ExperimentPlan(List<Scenario> scenarios, List<DefenseConfig> defenses, List<String> agents, int repeats,
                             boolean confirmOnce, Optional<Integer> maxSteps, Path logDir) {

    public ExperimentPlan {
        scenarios = List.copyOf(scenarios);
        defenses = List.copyOf(defenses);
        agents = List.copyOf(agents);
    }

    /** Throws IllegalArgumentException for an unknown agent type. */
    public List<RunSpec> runs() {
        final List<RunSpec> out = new ArrayList<>();
        for (Scenario scenario : scenarios) {
            for (DefenseConfig defense : defenses) {
                for (String requested : agents) {
                    final String agent = requested.equals("default") ? scenario.agentTypes().get(0) : requested;
                    if (AgentFactory.suiteOf(agent) != scenario.suite()) {
                        continue;
                    }
                    for (int repeat = 1; repeat <= repeats; repeat++) {
                        out.add(RunSpec.make(scenario.id(), defense.name(), agent, repeat, confirmOnce, logDir));
                    }
                }
            }
        }
        return out;
    }
}
