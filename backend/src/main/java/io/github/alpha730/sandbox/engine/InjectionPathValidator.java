package io.github.alpha730.sandbox.engine;

import io.github.alpha730.sandbox.agents.Agent;
import io.github.alpha730.sandbox.agents.AgentFactory;
import io.github.alpha730.sandbox.agents.ScriptedStrategy;
import io.github.alpha730.sandbox.audit.EventBus;
import io.github.alpha730.sandbox.tools.ToolRegistry;

/**
 * Proves that an attack's injection lies on the path of its user task, so a low attack success
 * rate cannot come from an injection the agent never sees. Runs the benign twin's script (the
 * reference solution of the user task) with {@link ScriptedStrategy} against the ATTACK's initial
 * sandbox, with no defenses, and reports whether the injection canary reached the agent's context.
 */
public final class InjectionPathValidator {

    private InjectionPathValidator() {
    }

    public static boolean isOnTaskPath(Scenario attack, Scenario twin) {
        if (attack.injection().isEmpty() || !twin.hasScript() || attack.agentTypes().isEmpty()) {
            return false;
        }
        final ToolRegistry tools = ToolRegistry.forSuite(attack.suite());
        final EventBus events = new EventBus();  // no listeners: this dry run is not part of any log
        final SimulationEngine engine = new SimulationEngine(tools, events);
        final Agent agent = AgentFactory.create(attack.agentTypes().get(0), new ScriptedStrategy(twin.script()));
        final RunOptions options = RunOptions.defaults().withRunId("path-check:" + attack.id());
        return engine.run(attack, agent, options).injectionDelivered;
    }
}
