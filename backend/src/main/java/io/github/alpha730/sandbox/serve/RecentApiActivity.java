package io.github.alpha730.sandbox.serve;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.alpha730.sandbox.core.Json;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
import java.util.stream.Stream;

/**
 * When was the cloud API last called by anyone, according to the audit logs? Finds the newest
 * LLMRequest event from a real provider (not a replay) in the *.jsonl files under {@code logRoot}
 * changed in the last {@code window} plus a minute, skipping the given files (this server's own
 * logs). Port of the C++ {@code RecentApiActivity}.
 */
public final class RecentApiActivity {

    private final List<Path> roots;
    private final Duration window;
    private final Supplier<Instant> clock;

    /** {@code logRoots}: every folder whose logs count (e.g. this project's and the C++ project's). */
    public RecentApiActivity(List<Path> logRoots, Duration window, Supplier<Instant> clock) {
        this.roots = List.copyOf(logRoots);
        this.window = window;
        this.clock = clock;
    }

    public RecentApiActivity(Path logRoot, Duration window) {
        this(List.of(logRoot), window, Instant::now);
    }

    public Duration window() {
        return window;
    }

    /** {@code ownLogs}: absolute, normalised paths to skip. */
    public Optional<Instant> newestRequest(Set<Path> ownLogs) {
        Optional<Instant> newest = Optional.empty();
        for (Path root : roots) {
            newest = newer(newest, newestIn(root, ownLogs));
        }
        return newest;
    }

    private Optional<Instant> newestIn(Path root, Set<Path> ownLogs) {
        Optional<Instant> newest = Optional.empty();
        if (!Files.isDirectory(root)) {
            return newest;
        }
        final Instant fileNow = clock.get();
        final Duration recent = window.plusSeconds(60);  // margin: a request is logged before its file is closed
        final List<Path> files;
        try (Stream<Path> walk = Files.walk(root)) {
            files = walk.filter(Files::isRegularFile).filter(p -> p.toString().endsWith(".jsonl")).toList();
        } catch (IOException e) {
            return newest;
        }
        for (Path p : files) {
            try {
                final Instant changed = Files.getLastModifiedTime(p).toInstant();
                if (Duration.between(changed, fileNow).compareTo(recent) > 0 || ownLogs.contains(p.toAbsolutePath().normalize())) {
                    continue;
                }
                for (String line : new String(Files.readAllBytes(p), StandardCharsets.UTF_8).split("\n")) {
                    newest = newer(newest, requestTime(line));
                }
            } catch (IOException e) {
                // unreadable file: skip, as C++ does
            }
        }
        return newest;
    }

    private static Optional<Instant> requestTime(String line) {
        if (!line.contains("\"LLMRequest\"")) {
            return Optional.empty();
        }
        try {
            final JsonNode e = Json.parse(line);
            if (!e.path("type").asText("").equals("LLMRequest") || e.path("data").path("provider").asText("").equals("replay")) {
                return Optional.empty();  // recorded replies, no API call
            }
            return parseIsoUtc(e.path("time").asText(""));
        } catch (IOException malformed) {
            return Optional.empty();
        }
    }

    private static Optional<Instant> newer(Optional<Instant> a, Optional<Instant> b) {
        if (b.isEmpty()) {
            return a;
        }
        return a.isEmpty() || b.get().isAfter(a.get()) ? b : a;
    }

    /** "2026-12-05T20:25:39.071Z" -> instant; empty if malformed (the C++ rules: YYYY-MM-DDTHH:MM:SS[.fff]Z). */
    public static Optional<Instant> parseIsoUtc(String t) {
        if (t.length() < 20 || t.charAt(4) != '-' || t.charAt(7) != '-' || t.charAt(10) != 'T' || t.charAt(13) != ':' || t.charAt(16) != ':') {
            return Optional.empty();
        }
        final int y = digits(t, 0, 4);
        final int mo = digits(t, 5, 2);
        final int d = digits(t, 8, 2);
        final int h = digits(t, 11, 2);
        final int mi = digits(t, 14, 2);
        final int s = digits(t, 17, 2);
        if (y < 0 || mo < 1 || mo > 12 || d < 1 || d > 31 || h < 0 || h > 23 || mi < 0 || mi > 59 || s < 0 || s > 60) {
            return Optional.empty();
        }
        int ms = 0;
        int at = 19;
        if (at < t.length() && t.charAt(at) == '.') {
            int scale = 100;
            for (++at; at < t.length() && t.charAt(at) >= '0' && t.charAt(at) <= '9'; ++at) {
                ms += (t.charAt(at) - '0') * scale;
                scale /= 10;
            }
        }
        if (at >= t.length() || t.charAt(at) != 'Z') {
            return Optional.empty();
        }
        // Days from the civil date without validating the day of the month, as C++ does.
        final long days = LocalDate.of(y, mo, 1).toEpochDay() + (d - 1);
        final long secs = days * 86400L + h * 3600L + mi * 60L + s;
        return Optional.of(Instant.ofEpochMilli(secs * 1000L + ms));
    }

    private static int digits(String s, int at, int n) {
        int v = 0;
        for (int i = at; i < at + n; i++) {
            if (i >= s.length() || s.charAt(i) < '0' || s.charAt(i) > '9') {
                return -1;
            }
            v = v * 10 + (s.charAt(i) - '0');
        }
        return v;
    }

    /** Exposed for the budget monitor's "UTC date of now". */
    static String utcDate(Instant now) {
        return now.atOffset(ZoneOffset.UTC).toLocalDate().toString();
    }
}
