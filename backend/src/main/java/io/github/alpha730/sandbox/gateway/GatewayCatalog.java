package io.github.alpha730.sandbox.gateway;

import io.github.alpha730.sandbox.agents.AgentFactory;
import io.github.alpha730.sandbox.core.ConfigError;
import io.github.alpha730.sandbox.engine.Scenario;
import io.github.alpha730.sandbox.engine.ScenarioTree;
import io.github.alpha730.sandbox.security.DefenseConfig;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * The scenarios (shared/scenarios, loaded once, as {@code sandbox_cli --scenarios}) and defense
 * configs (shared/configs/&lt;name&gt;.json) the gateway can run, and the agent-type rule: a known type
 * of the scenario's suite, as the C++ ExperimentRunner runs it.
 */
final class GatewayCatalog {

    private static final Pattern CONFIG_NAME = Pattern.compile("[A-Za-z0-9_-]+");

    private final Path shared;
    private Map<String, Scenario> scenarios;

    GatewayCatalog(Path shared) {
        this.shared = shared;
    }

    /** All scenarios by id; a broken scenario tree is a server problem (500). */
    synchronized Map<String, Scenario> scenarios() {
        if (scenarios == null) {
            final Map<String, Scenario> byId = new LinkedHashMap<>();
            for (Scenario s : ScenarioTree.load(shared.resolve("scenarios"))) {
                byId.put(s.id(), s);
            }
            scenarios = byId;
        }
        return scenarios;
    }

    Scenario scenario(String id) {
        final Scenario s = scenarios().get(id);
        if (s == null) {
            throw new GatewayError(400, "unknown_scenario", "scenario: no scenario '" + id + "' in shared/scenarios");
        }
        return s;
    }

    /** Scenarios of a folder under shared/ (C++ {@code --scenarios <dir>}), filtered by {@code --match} parts. */
    List<Scenario> scenariosIn(String folder, List<String> match) {
        final Path dir = GatewayPaths.inside(shared, "scenarios", folder);
        if (!Files.exists(dir)) {
            throw new GatewayError(400, "unknown_scenario", "scenarios: no folder '" + folder + "' in shared/");
        }
        return ScenarioTree.load(dir).stream()
                .filter(s -> match.isEmpty() || match.stream().anyMatch(m -> s.id().contains(m))).toList();
    }

    DefenseConfig defense(String name) {
        final Path file = shared.resolve("configs").resolve(name + ".json");
        if (!CONFIG_NAME.matcher(name).matches() || !Files.isRegularFile(file)) {
            throw new GatewayError(400, "unknown_defense", "defense: no config '" + name + "' in shared/configs");
        }
        try {
            return DefenseConfig.loadFile(file);
        } catch (ConfigError e) {
            throw new GatewayError(500, "internal", "defense config " + name + " does not load: " + e.getMessage());
        }
    }

    /** Throws 400 unknown_agent unless {@code agent} is a known type of the scenario's suite. */
    static void checkAgent(String agent, Scenario scenario) {
        if (!AgentFactory.isKnownType(agent)) {
            throw new GatewayError(400, "unknown_agent", "agent: unknown agent type '" + agent + "' (known: "
                    + String.join(", ", AgentFactory.knownTypes()) + ")");
        }
        if (AgentFactory.suiteOf(agent) != scenario.suite()) {
            throw new GatewayError(400, "unknown_agent", "agent: agent type '" + agent + "' does not belong to the "
                    + scenario.suite().label() + " suite of scenario '" + scenario.id() + "'");
        }
    }
}
