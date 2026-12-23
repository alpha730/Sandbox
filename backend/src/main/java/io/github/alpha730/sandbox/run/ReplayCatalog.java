package io.github.alpha730.sandbox.run;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.alpha730.sandbox.core.Json;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * The recorded model runs that can be replayed, and the C++ {@code ReplayStrategyFactory}'s choice
 * among them: the recording of the same scenario that scores highest on same defense (4), same
 * agent (2), same confirm-once setting (1); the first one wins a tie. Scripted runs are not
 * recordings. The recorded replies are served by the agent (design D6), not by Java.
 */
public final class ReplayCatalog {

    /** One recorded run: its log, run id, scenario, defense, agent, model, confirm setting. */
    public record Recorded(Path file, String runId, String scenario, String defense, String agent, String model, boolean confirmOnce) {

        /** The model label of runs replayed from this recording (C++: "replay:" + recorded model). */
        public String replayModelLabel() {
            return model.isEmpty() ? "replay" : "replay:" + model;
        }

        /** The model the agent's ReplayClient names in its events: "replay:" + the file name. */
        public String clientModel() {
            return "replay:" + file.getFileName();
        }
    }

    private final List<Recorded> recorded = new ArrayList<>();

    /** {@code sources}: log files or folders (searched recursively for *.jsonl), in order. */
    public static ReplayCatalog scan(List<Path> sources) {
        final ReplayCatalog catalog = new ReplayCatalog();
        for (Path source : sources) {
            for (Path file : logFiles(source)) {
                catalog.recorded.addAll(read(file));
            }
        }
        return catalog;
    }

    private static List<Path> logFiles(Path source) {
        if (Files.isRegularFile(source)) {
            return List.of(source);
        }
        if (!Files.isDirectory(source)) {
            return List.of();
        }
        try (Stream<Path> files = Files.walk(source)) {
            return files.filter(Files::isRegularFile).filter(p -> p.toString().endsWith(".jsonl")).sorted().toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** The RunFinished records of a log, with the model from the run's first LLMRequest where RunFinished has none (old logs). */
    private static List<Recorded> read(Path file) {
        final List<Recorded> out = new ArrayList<>();
        final Map<String, String> requestModel = new HashMap<>();
        final String text;
        try {
            text = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        for (String line : text.split("\n")) {
            final JsonNode e;
            try {
                e = Json.parse(line);
            } catch (IOException malformed) {
                continue;
            }
            final String type = e.path("type").asText("");
            final JsonNode d = e.path("data");
            final String runId = e.path("run_id").asText("");
            if (type.equals("LLMRequest") && d.path("body").isObject() && !requestModel.containsKey(runId)) {
                requestModel.put(runId, d.has("model") ? d.get("model").asText("") : d.path("body").path("model").asText(""));
            } else if (type.equals("RunFinished")) {
                if (d.path("strategy").asText("").equals("scripted")) {
                    continue;  // nothing to replay
                }
                final String id = d.path("run_id").asText("");
                String model = d.path("model").asText("");
                if (model.isEmpty()) {
                    model = requestModel.getOrDefault(runId, "");
                }
                out.add(new Recorded(file, id, d.path("scenario").asText(""), d.path("defense_config").asText("none"),
                        d.path("agent").asText(""), model, d.path("confirm_once").asBoolean(false)));
            }
        }
        return out;
    }

    public Optional<Recorded> choose(String scenario, String defense, String agent, boolean confirmOnce) {
        Recorded best = null;
        int bestScore = -1;
        for (Recorded r : recorded) {
            if (!r.scenario().equals(scenario)) {
                continue;
            }
            final int score = (r.defense().equals(defense) ? 4 : 0) + (r.agent().equals(agent) ? 2 : 0) + (r.confirmOnce() == confirmOnce ? 1 : 0);
            if (score > bestScore) {
                best = r;
                bestScore = score;
            }
        }
        return Optional.ofNullable(best);
    }

    public List<Recorded> all() {
        return List.copyOf(recorded);
    }
}
