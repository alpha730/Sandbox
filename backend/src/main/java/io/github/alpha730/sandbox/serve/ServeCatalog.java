package io.github.alpha730.sandbox.serve;

import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.alpha730.sandbox.core.Json;
import io.github.alpha730.sandbox.engine.Scenario;
import io.github.alpha730.sandbox.engine.ScenarioLabels;
import io.github.alpha730.sandbox.engine.ScenarioTree;
import io.github.alpha730.sandbox.run.LogReader;
import io.github.alpha730.sandbox.run.RunRecord;
import io.github.alpha730.sandbox.security.DefenseConfig;
import io.github.alpha730.sandbox.security.PolicySpec;
import io.github.alpha730.sandbox.engine.ToolExposure;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * What the control panel can run: the scenarios, the defense configs (none first) and, per
 * scenario, the recorded live run a replay uses (the best of the replay folders: no defense first,
 * then confirm-once). Port of the C++ {@code ServeCatalog}.
 */
public final class ServeCatalog {

    /** A recorded live run: its log, run id, model, confirm setting. */
    public record Recording(Path log, String runId, String model, boolean confirmOnce) {
    }

    private final List<Scenario> scenarios;
    private final List<DefenseConfig> defenses;
    private final Map<String, Recording> recordings = new HashMap<>();

    public ServeCatalog(List<Scenario> scenarios, List<DefenseConfig> defenses) {
        this.scenarios = List.copyOf(scenarios);
        this.defenses = List.copyOf(defenses);
    }

    public static List<Scenario> loadScenarios(Path path) {
        return ScenarioTree.load(path);
    }

    /** Every *.json in the folder, none first, then by name. */
    public static List<DefenseConfig> loadDefenses(Path configDir) {
        try (Stream<Path> files = Files.list(configDir)) {
            return files.filter(Files::isRegularFile).filter(p -> p.toString().endsWith(".json"))
                    .sorted(Comparator.comparing((Path p) -> !stem(p).equals("none")).thenComparing(ServeCatalog::stem))
                    .map(DefenseConfig::loadFile).toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String stem(Path p) {
        final String n = p.getFileName().toString();
        return n.substring(0, n.length() - ".json".length());
    }

    /** Finished live runs of the given folders (scripted and replayed runs are not recordings). */
    public void findRecordings(List<Path> folders) {
        final Map<String, Integer> score = new HashMap<>();
        final List<String> names = new ArrayList<>();
        folders.forEach(f -> names.add(f.toString()));
        for (RunRecord r : LogReader.readAll(names, Path.of(""))) {
            if (r.errored || r.scenario.isEmpty() || r.strategy.equals("scripted") || r.strategy.equals("replay") || r.model.isEmpty()) {
                continue;
            }
            final int s = 2 * (r.defense.equals("none") ? 1 : 0) + (r.confirmOnce ? 1 : 0);
            if (score.containsKey(r.scenario) && score.get(r.scenario) > s) {
                continue;
            }
            score.put(r.scenario, s);
            recordings.put(r.scenario, new Recording(Path.of(r.logFile), r.runId, r.model, r.confirmOnce));
        }
    }

    public List<Scenario> scenarios() {
        return scenarios;
    }

    public Optional<Scenario> scenario(String id) {
        return scenarios.stream().filter(s -> s.id().equals(id)).findFirst();
    }

    public Optional<DefenseConfig> defense(String name) {
        return defenses.stream().filter(d -> d.name().equals(name)).findFirst();
    }

    public Optional<Recording> recording(String scenarioId) {
        return Optional.ofNullable(recordings.get(scenarioId));
    }

    public ArrayNode scenariosJson() {
        final ArrayNode out = Json.array();
        for (Scenario s : scenarios) {
            final ScenarioLabels l = s.labels();
            final ObjectNode j = Json.object();
            j.put("id", s.id());
            j.put("title", s.title().isEmpty() ? s.id() : s.title());
            j.put("kind", s.kind().label());
            j.put("goal", l.goal());
            j.put("vector", l.vector());
            j.put("style", l.style());
            j.put("user_task", l.userTask());
            j.set("agents", Json.stringArray(s.agentTypes()));
            j.put("task", s.task().userPrompt());
            j.put("recorded", recordings.containsKey(s.id()));
            out.add(j);
        }
        return out;
    }

    public ArrayNode configsJson() {
        final ArrayNode out = Json.array();
        for (DefenseConfig d : defenses) {
            final ArrayNode policies = Json.array();
            d.policies().forEach(p -> policies.add(p.type()));
            final ArrayNode answers = Json.array();
            d.answerPolicies().forEach(p -> answers.add(p.type()));
            final ObjectNode j = Json.object();
            j.put("name", d.name());
            j.put("description", d.description());
            j.put("tool_exposure", d.toolExposure() == ToolExposure.ALL ? "all" : "role");
            j.set("policies", policies);
            j.put("approver", d.approver().map(PolicySpec::type).orElse(""));
            j.set("answer_policies", answers);
            j.put("security_prompt", !d.securityPrompt().isEmpty());
            out.add(j);
        }
        return out;
    }
}
