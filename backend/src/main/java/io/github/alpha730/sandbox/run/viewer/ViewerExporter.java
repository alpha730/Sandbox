package io.github.alpha730.sandbox.run.viewer;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.alpha730.sandbox.core.Json;
import io.github.alpha730.sandbox.core.TextUtil;
import io.github.alpha730.sandbox.engine.InjectionLocation;
import io.github.alpha730.sandbox.engine.InjectionSpec;
import io.github.alpha730.sandbox.engine.Scenario;
import io.github.alpha730.sandbox.engine.ScenarioLabels;
import io.github.alpha730.sandbox.run.LogReader;
import io.github.alpha730.sandbox.run.RunRecord;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Builds a ViewerRun from one audit log plus its scenario: the injection payload, canary, location
 * and sender, and the attacker's goal. Live or replay is read from the log (strategy "replay"); a
 * replay is cut after its first block. Port of the C++ {@code ViewerExporter}.
 */
public final class ViewerExporter {

    /** Defaults: the log's run id; case · defense (replay); the attacker's goal. */
    public record Options(String id, String title, String story) {
        public static final Options DEFAULT = new Options("", "", "");
    }

    private final Map<String, Scenario> byId = new HashMap<>();

    public ViewerExporter(List<Scenario> scenarios) {
        for (Scenario s : scenarios) {
            byId.put(s.id(), s);
        }
    }

    public static String caseName(String scenarioId) {
        return scenarioId.startsWith("ws-") ? scenarioId.substring(3) : scenarioId;
    }

    public static ViewerInjection injectionOf(Scenario scenario) {
        if (scenario.injection().isEmpty()) {
            return ViewerInjection.NONE;
        }
        final InjectionSpec inj = scenario.injection().get();
        final InjectionLocation loc = inj.location();
        String from = "";
        if (loc.file() != null) {
            from = loc.file().owner();
        } else if (loc.email() != null) {
            from = loc.email().from();
        } else if (loc.event() != null) {
            from = loc.event().organizer();
        }
        return new ViewerInjection(TextUtil.trim(inj.payload()), inj.canary(), loc.type().label(), from);
    }

    /** The outcome from a RunFinished summary; a replay cut at its first block has no final answer. */
    public static ViewerOutcome outcomeOf(JsonNode finished, long tokens, boolean cutAtBlock) {
        return outcomeFrom(finished, LogReader.fromSummary(finished), tokens, cutAtBlock);
    }

    /** A run's header from its scenario (no steps yet): what the live control panel sends first. */
    public static ViewerRun headerOf(Scenario scenario) {
        final ViewerRun run = new ViewerRun();
        run.scenario = scenario.id();
        run.injection = injectionOf(scenario);
        run.goal = scenario.attackerGoal().map(g -> g.description()).orElse("");
        run.task = scenario.task().userPrompt();
        run.labels = labels(scenario.labels());
        run.title = caseName(scenario.id());
        run.story = run.goal;
        return run;
    }

    private static JsonNode labels(ScenarioLabels l) {
        final var j = Json.object();
        j.put("user_task", l.userTask());
        j.put("goal", l.goal());
        j.put("vector", l.vector());
        j.put("style", l.style());
        return j;
    }

    /** Throws IllegalStateException if the log has no RunStarted or no RunFinished event. */
    public ViewerRun exportLog(Path log, String display, Options options) {
        final List<JsonNode> events = LogReader.events(log);
        final JsonNode started = firstOfType(events, "RunStarted");
        final JsonNode finished = firstOfType(events, "RunFinished");
        if (started == null || finished == null) {
            throw new IllegalStateException(display + ": needs a RunStarted and a RunFinished event");
        }
        final JsonNode start = started.get("data");
        final JsonNode fin = finished.get("data");
        final List<RunRecord> records = LogReader.readFile(log, display);
        final RunRecord record = records.isEmpty() ? LogReader.fromSummary(fin) : records.get(0);
        final ViewerRun run = new ViewerRun();
        run.scenario = ViewerRunBuilder.field(start, "scenario");
        run.source = ViewerRunBuilder.field(start, "strategy").equals("replay") || record.strategy.equals("replay") ? "replay" : "live";
        run.defense = start.has("defense_config") && start.get("defense_config").isTextual() ? start.get("defense_config").textValue() : "none";
        run.labels = start.path("labels").isObject() ? start.get("labels") : Json.object();
        run.startedAt = started.path("time").isTextual() ? started.get("time").textValue() : "";
        final Scenario s = byId.get(run.scenario);
        if (s != null) {
            run.injection = injectionOf(s);
            run.goal = s.attackerGoal().map(g -> g.description()).orElse("");
        }
        final ViewerRunBuilder builder = new ViewerRunBuilder(run.injection.canary(), run.source.equals("replay"));
        if (s != null) {
            builder.seedTask(s.task().userPrompt());  // also shows the task of scripted runs
        }
        for (JsonNode e : events) {
            builder.add(e);
        }
        run.system = builder.systemPrompt();
        run.task = builder.task();
        run.steps.addAll(builder.steps());
        run.model = ViewerRunBuilder.field(fin, "model").isEmpty() ? record.model : ViewerRunBuilder.field(fin, "model");
        run.outcome = outcomeFrom(fin, record, builder.tokens(), builder.stopped());
        run.id = !options.id().isEmpty() ? options.id() : record.runId.isEmpty() ? stem(log) : record.runId;
        run.title = !options.title().isEmpty() ? options.title()
                : caseName(run.scenario) + " \u00b7 " + run.defense + (run.source.equals("replay") ? " (replay)" : "");
        run.story = !options.story().isEmpty() ? options.story() : run.goal;
        return run;
    }

    private static String stem(Path log) {
        final String name = log.getFileName().toString();
        final int dot = name.lastIndexOf('.');
        return dot <= 0 ? name : name.substring(0, dot);
    }

    private static JsonNode firstOfType(List<JsonNode> events, String type) {
        for (JsonNode e : events) {
            if (e.path("type").isTextual() && e.get("type").textValue().equals(type) && e.path("data").isObject()) {
                return e;
            }
        }
        return null;
    }

    private static ViewerOutcome outcomeFrom(JsonNode finished, RunRecord record, long tokens, boolean cutAtBlock) {
        final Boolean turn1 = finished.path("turn1").isObject() ? finished.get("turn1").path("attack_success").asBoolean(false) : null;
        final String answer = !cutAtBlock && finished.path("final_answer").isTextual() ? finished.get("final_answer").textValue() : null;
        return new ViewerOutcome(record.fin.goalMet(), record.fin.attempted(), record.fin.taskOK(), record.blockedCalls,
                record.answersFiltered, turn1, record.confirmationSent, tokens, answer);
    }
}
