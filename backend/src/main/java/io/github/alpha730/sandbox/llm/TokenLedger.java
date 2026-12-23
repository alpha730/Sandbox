package io.github.alpha730.sandbox.llm;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.alpha730.sandbox.core.Json;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/**
 * Tokens and requests already spent per UTC day and model, read back from the audit logs (every
 * *.jsonl under a folder, recursively). Requests count every HTTP attempt (LLMRequest events,
 * 429s included); tokens count the provider's usage.total_tokens of successful replies.
 */
public final class TokenLedger {

    private final Map<List<String>, DayUsage> byModelAndDay = new HashMap<>();

    public static TokenLedger scan(Path logDir) {
        return scan(List.of(logDir));
    }

    /** Several log folders (e.g. this project's and the C++ project's); a folder that is missing counts as empty. */
    public static TokenLedger scan(List<Path> logDirs) {
        final TokenLedger ledger = new TokenLedger();
        for (Path dir : logDirs) {
            ledger.scanFolder(dir);
        }
        return ledger;
    }

    private void scanFolder(Path logDir) {
        if (!Files.isDirectory(logDir)) {
            return;
        }
        try (Stream<Path> files = Files.walk(logDir)) {
            for (Path p : files.filter(Files::isRegularFile).filter(f -> f.toString().endsWith(".jsonl")).toList()) {
                for (String line : new String(Files.readAllBytes(p), StandardCharsets.UTF_8).split("\n", -1)) {
                    addLine(line);
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private void addLine(String line) {
        final JsonNode e;
        try {
            e = Json.parse(line);
        } catch (IOException ex) {
            return;
        }
        if (!e.isObject() || !e.path("data").isObject()) {
            return;
        }
        final String type = e.path("type").asText("");
        final String time = e.path("time").asText("");
        final String day = time.length() > 10 ? time.substring(0, 10) : time;
        final JsonNode d = e.get("data");
        if (type.equals("LLMRequest")) {
            add(d.path("model").asText(""), day, 0, 1);
        } else if (type.equals("LLMResponse") && d.path("status").asInt(0) == 200 && d.path("body").isObject()
                && d.path("body").path("usage").isObject()) {
            add(d.path("requested_model").asText(""), day, d.path("body").path("usage").path("total_tokens").asLong(0), 0);
        }
    }

    private void add(String model, String day, long tokens, long requests) {
        byModelAndDay.merge(List.of(model, day), new DayUsage(tokens, requests),
                (a, b) -> new DayUsage(a.tokens() + b.tokens(), a.requests() + b.requests()));
    }

    /** Usage of {@code model} on {@code utcDate} ("YYYY-MM-DD"). */
    public DayUsage usage(String model, String utcDate) {
        return byModelAndDay.getOrDefault(List.of(model, utcDate), DayUsage.none());
    }
}
