package io.github.alpha730.sandbox.run;

import io.github.alpha730.sandbox.agents.ExecutionStrategy;
import io.github.alpha730.sandbox.audit.EventBus;
import io.github.alpha730.sandbox.engine.Scenario;

/**
 * Makes the ExecutionStrategy for each run of an experiment (Factory + Strategy). Port of the C++
 * {@code StrategyFactory}. The Java runner drives scripted batches in-process; live and replay
 * batches are driven by the Python agent through the gateway (design D6, §8.10).
 */
public interface StrategyFactory {

    /** scripted / llm / replay */
    String name();

    /** The strategy for one run; {@code bus} is the run's event bus. */
    ExecutionStrategy create(Scenario scenario, RunSpec spec, EventBus bus);

    /** Whether runs of this strategy cost tokens (the budget guard applies). */
    default boolean usesBudget() {
        return false;
    }

    /** The model id recorded with each run ("" for scripted). */
    default String model() {
        return "";
    }
}
