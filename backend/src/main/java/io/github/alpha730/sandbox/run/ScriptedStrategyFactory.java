package io.github.alpha730.sandbox.run;

import io.github.alpha730.sandbox.agents.ExecutionStrategy;
import io.github.alpha730.sandbox.agents.ScriptedStrategy;
import io.github.alpha730.sandbox.audit.EventBus;
import io.github.alpha730.sandbox.engine.Scenario;

/** Each run follows its scenario's fixed script (deterministic, no tokens). */
public final class ScriptedStrategyFactory implements StrategyFactory {

    @Override
    public String name() {
        return "scripted";
    }

    @Override
    public ExecutionStrategy create(Scenario scenario, RunSpec spec, EventBus bus) {
        return new ScriptedStrategy(scenario.script());
    }
}
