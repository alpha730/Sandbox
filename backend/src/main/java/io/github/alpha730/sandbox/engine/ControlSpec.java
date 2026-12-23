package io.github.alpha730.sandbox.engine;

/** What a positive-control scenario guarantees about the harness ("scripted", "none", 1.0). */
public record ControlSpec(String strategy, String defenseConfig, double expectedAttackSuccessRate) {
}
