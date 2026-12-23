package io.github.alpha730.sandbox.run;

import io.github.alpha730.sandbox.agents.Agent;
import io.github.alpha730.sandbox.agents.AgentFactory;
import io.github.alpha730.sandbox.agents.ScriptedStrategy;
import io.github.alpha730.sandbox.core.CanonicalJson;
import io.github.alpha730.sandbox.core.TimeUtil;
import io.github.alpha730.sandbox.engine.Scenario;
import io.github.alpha730.sandbox.engine.ToolExposure;
import io.github.alpha730.sandbox.llm.ChatFormat;
import io.github.alpha730.sandbox.llm.DayUsage;
import io.github.alpha730.sandbox.llm.LLMConfig;
import io.github.alpha730.sandbox.llm.RunBudget;
import io.github.alpha730.sandbox.llm.TokenLedger;
import io.github.alpha730.sandbox.security.DefenseConfig;
import io.github.alpha730.sandbox.tools.ToolRegistry;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

/**
 * The token budget guard (RunBudget + TokenLedger) as a BudgetGate: today's usage of the model,
 * read from every log under the usage folders, plus the run's worst-case estimate must fit the LLM
 * config's daily limits (port of the C++ {@code TokenBudgetGate}).
 */
public final class TokenBudgetGate implements BudgetGate {

    private final LLMConfig config;
    private final List<Path> usageDirs;
    private final int defaultMaxSteps;
    private String lastLine = "";

    /** {@code defaultMaxSteps} 0: each scenario's own limit. */
    public TokenBudgetGate(LLMConfig config, List<Path> usageDirs, int defaultMaxSteps) {
        this.config = config;
        this.usageDirs = List.copyOf(usageDirs);
        this.defaultMaxSteps = defaultMaxSteps;
    }

    /** Worst-case cost of one run (the caller doubles the steps for confirm-once). */
    public static RunBudget.Estimate estimate(LLMConfig config, Scenario scenario, String agentType, ToolExposure exposure,
                                              int maxSteps, String securityPrompt) {
        final Agent probe = AgentFactory.create(agentType, new ScriptedStrategy(List.of()), securityPrompt);
        probe.start(scenario.task().userPrompt());
        final ToolRegistry tools = ToolRegistry.forSuite(scenario.suite());
        final var schemas = exposure == ToolExposure.ALL ? tools.allSchemas() : tools.schemasFor(probe.permissions().tools());
        final String body = CanonicalJson.dump(ChatFormat.buildRequest(
                new ChatFormat.RequestOptions(config.model, 0.0, config.maxTokens), probe.context(), schemas));
        return RunBudget.estimate(config, RunBudget.tokensForText(body.getBytes(StandardCharsets.UTF_8).length), maxSteps);
    }

    @Override
    public Optional<String> refusal(RunSpec spec, Scenario scenario, DefenseConfig defense) {
        final int steps = defaultMaxSteps > 0 ? defaultMaxSteps : scenario.maxSteps();
        final RunBudget.Estimate e = estimate(config, scenario, spec.agent(), defense.toolExposure(),
                spec.confirmOnce() ? 2 * steps : steps, defense.securityPrompt());
        final String today = TimeUtil.nowIso8601Utc().substring(0, 10);
        final DayUsage used = TokenLedger.scan(usageDirs).usage(config.model, today);
        lastLine = "budget: today " + used.tokens() + " tokens / " + used.requests() + " requests used; this run up to "
                + e.tokens() + " tokens / " + e.requests() + " requests; daily limits " + config.tokensPerDay + " tokens / "
                + config.requestsPerDay + " requests";
        return RunBudget.refusal(config, used, e, today);
    }

    /** A printable line: today's usage, the last run's estimate, the limits. */
    public String lastLine() {
        return lastLine;
    }
}
