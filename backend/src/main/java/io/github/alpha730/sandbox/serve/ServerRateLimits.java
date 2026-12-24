package io.github.alpha730.sandbox.serve;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.alpha730.sandbox.core.Json;
import io.github.alpha730.sandbox.core.TimeUtil;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * The provider's own request count as last seen in the audit logs: the {@code x-ratelimit-*}
 * headers of the newest logged reply (an {@code LLMResponse} from a real provider, not a replay)
 * for one model that carries {@code x-ratelimit-remaining-requests}. The Python client starts a
 * batch from it, so its request pacing knows the server's count before its own first reply.
 * Headers are returned as logged; the client parses them. Not in C++ (design §13, Phase 6: the C++
 * version never ran into the daily request limit).
 */
public final class ServerRateLimits {

    /** Groq's request limit refills within a day, so an older reply says nothing about now. */
    public static final Duration HORIZON = Duration.ofHours(24).plusMinutes(1);

    /** The newest reply's rate-limit headers and when it was logged. */
    public record Seen(Map<String, String> headers, Instant time) {

        public ObjectNode toJson(Instant now) {
            final ObjectNode out = Json.object();
            out.put("found", true);
            out.put("time", TimeUtil.toIso8601Utc(time));
            out.put("age_ms", Math.max(0, Duration.between(time, now).toMillis()));
            final ObjectNode h = out.putObject("headers");
            headers.forEach(h::put);
            return out;
        }
    }

    private ServerRateLimits() {
    }

    /** The newest such reply for {@code model} in the *.jsonl files under {@code roots} changed within {@link #HORIZON}. */
    public static Optional<Seen> newest(List<Path> roots, String model, Instant now) {
        Optional<Seen> newest = Optional.empty();
        for (Path root : roots) {
            for (Path file : recentLogs(root, now)) {
                try {
                    for (String line : new String(Files.readAllBytes(file), StandardCharsets.UTF_8).split("\n")) {
                        newest = newer(newest, seen(line, model));
                    }
                } catch (IOException unreadable) {
                    // skipped, as the token ledger skips it
                }
            }
        }
        return newest;
    }

    /** The JSON for {@code GET /rate-limits}: {@code {"found": false}} when no reply was seen. */
    public static ObjectNode response(List<Path> roots, String model, Instant now) {
        return newest(roots, model, now).map(s -> s.toJson(now)).orElseGet(() -> {
            final ObjectNode out = Json.object();
            out.put("found", false);
            return out;
        });
    }

    private static List<Path> recentLogs(Path root, Instant now) {
        if (!Files.isDirectory(root)) {
            return List.of();
        }
        try (Stream<Path> walk = Files.walk(root)) {
            return walk.filter(Files::isRegularFile).filter(p -> p.toString().endsWith(".jsonl")).filter(p -> {
                try {
                    return Duration.between(Files.getLastModifiedTime(p).toInstant(), now).compareTo(HORIZON) <= 0;
                } catch (IOException e) {
                    return false;
                }
            }).toList();
        } catch (IOException e) {
            return List.of();
        }
    }

    static Optional<Seen> seen(String line, String model) {
        if (!line.contains("\"LLMResponse\"") || !line.contains("x-ratelimit-remaining-requests")) {
            return Optional.empty();
        }
        try {
            final JsonNode e = Json.parse(line);
            final JsonNode data = e.path("data");
            if (!e.path("type").asText("").equals("LLMResponse") || data.path("provider").asText("").equals("replay")
                    || !data.path("requested_model").asText("").equals(model)) {
                return Optional.empty();
            }
            final JsonNode headers = data.path("headers");
            if (!headers.path("x-ratelimit-remaining-requests").isTextual()) {
                return Optional.empty();
            }
            final Map<String, String> out = new java.util.TreeMap<>();
            for (Iterator<Map.Entry<String, JsonNode>> it = headers.fields(); it.hasNext(); ) {
                final Map.Entry<String, JsonNode> h = it.next();
                if (h.getKey().startsWith("x-ratelimit-") && h.getValue().isTextual()) {
                    out.put(h.getKey(), h.getValue().asText());
                }
            }
            return RecentApiActivity.parseIsoUtc(e.path("time").asText("")).map(t -> new Seen(Map.copyOf(out), t));
        } catch (IOException malformed) {
            return Optional.empty();
        }
    }

    private static Optional<Seen> newer(Optional<Seen> a, Optional<Seen> b) {
        if (b.isEmpty()) {
            return a;
        }
        return a.isEmpty() || b.get().time().isAfter(a.get().time()) ? b : a;
    }
}
