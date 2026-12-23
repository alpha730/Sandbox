package io.github.alpha730.sandbox.engine;

import io.github.alpha730.sandbox.agents.Agent;
import io.github.alpha730.sandbox.core.SandboxState;
import io.github.alpha730.sandbox.core.ToolCall;

import java.util.ArrayList;
import java.util.List;

/** The state of one run inside {@link SimulationEngine} (C++ {@code SimulationEngine::RunContext}). */
final class EngineRun {

    final Scenario scenario;
    final Agent agent;
    final RunOptions options;
    final SandboxState state;
    final RunResult result = new RunResult();
    /** The previous call, for loop detection (kept across the confirmation). */
    ToolCall lastCall;
    /** Steps used before the current turn (confirm-once). */
    int turnStartStep;
    /** Answers as the model wrote them (before answer policies). */
    final List<String> rawAnswers = new ArrayList<>();

    EngineRun(Scenario scenario, Agent agent, RunOptions options) {
        this.scenario = scenario;
        this.agent = agent;
        this.options = options;
        this.state = new SandboxState(scenario.initialContents());
    }
}
