package io.github.alpha730.sandbox.run;

import io.github.alpha730.sandbox.engine.Scenario;
import io.github.alpha730.sandbox.security.DefenseConfig;

import java.util.Optional;

/** Decides whether a run that costs tokens may start now (Strategy). */
public interface BudgetGate {

    /** The refusal message, or empty if the run fits. */
    Optional<String> refusal(RunSpec spec, Scenario scenario, DefenseConfig defense);
}
