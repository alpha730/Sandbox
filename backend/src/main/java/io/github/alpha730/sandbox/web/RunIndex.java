package io.github.alpha730.sandbox.web;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.alpha730.sandbox.core.Json;
import io.github.alpha730.sandbox.core.ProjectPaths;
import io.github.alpha730.sandbox.run.LogReader;
import io.github.alpha730.sandbox.run.RunRecord;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

/**
 * Every logged run of the sources, for the Runs and Compare pages (docs/frontend-design.md §4).
 * Every *.jsonl below a source is read (never a .partial-N file, never one over
 * {@link #MAX_LOG_BYTES}); a file that holds exactly one finished run with its RunStarted is
 * listed, any other is counted as skipped. A replay's entry names the recording it replays. The index is kept in memory: {@link #refresh} reads only
 * files that are new or changed (size or time) and drops those that are gone. A run is found by
 * its key, never by a path from a request. Thread-safe. Only reads.
 */
public final class RunIndex {

    public static final long MAX_LOG_BYTES = 64L * 1024 * 1024;

    private record Scan(long size, long modified, Optional<RunIndexEntry> entry) {
    }

    private final List<LogSource> sources;
    private final Path projectRoot;
    private final Map<Path, Scan> files = new HashMap<>();
    private final Map<String, Integer> perSource = new LinkedHashMap<>();
    private List<RunIndexEntry> entries = List.of();
    private long scannedAt = Long.MIN_VALUE;
    private int skipped;

    /** {@code sources}: names are made unique (a second "logs" becomes "logs-2"). */
    public RunIndex(List<LogSource> sources, Path projectRoot) {
        final List<LogSource> unique = new ArrayList<>();
        final Set<String> seen = new HashSet<>();
        for (LogSource s : sources) {
            LogSource u = s;
            for (int i = 2; !seen.add(u.origin() + ":" + u.name()); i++) {
                u = s.named(s.name() + "-" + i);
            }
            unique.add(u);
        }
        this.sources = List.copyOf(unique);
        this.projectRoot = projectRoot;
    }

    public List<LogSource> sources() {
        return sources;
    }

    /** Rescans if the last scan is older than {@code maxAge}. */
    public synchronized void refreshIfOlderThan(Duration maxAge) {
        if (scannedAt == Long.MIN_VALUE || System.nanoTime() - scannedAt > maxAge.toNanos()) {
            refresh();
        }
    }

    public synchronized void refresh() {
        final Map<Path, Scan> next = new HashMap<>();
        final List<RunIndexEntry> list = new ArrayList<>();
        final Set<String> keys = new HashSet<>();
        int skip = 0;
        perSource.clear();
        for (LogSource source : sources) {
            int count = 0;
            for (Path file : logFiles(source.root())) {
                final long size;
                final long modified;
                try {
                    size = Files.size(file);
                    modified = Files.getLastModifiedTime(file).toMillis();
                } catch (IOException e) {
                    continue;  // gone while scanning
                }
                Scan scan = files.get(file);
                if (scan == null || scan.size() != size || scan.modified() != modified) {
                    scan = new Scan(size, modified, read(source, file, size, modified));
                }
                next.put(file, scan);
                if (scan.entry().isPresent() && keys.add(scan.entry().get().key())) {
                    list.add(scan.entry().get());
                    count++;
                } else {
                    skip++;
                }
            }
            perSource.put(source.origin() + ":" + source.name(), count);
        }
        list.sort(Comparator.comparing(RunIndexEntry::started).reversed().thenComparing(RunIndexEntry::key));
        files.clear();
        files.putAll(next);
        entries = List.copyOf(list);
        skipped = skip;
        scannedAt = System.nanoTime();
    }

    public synchronized List<RunIndexEntry> entries() {
        return entries;
    }

    public synchronized Optional<RunIndexEntry> find(String key) {
        return entries.stream().filter(e -> e.key().equals(key)).findFirst();
    }

    /** The body of {@code GET /api/logs}. */
    public synchronized ObjectNode toJson() {
        final ArrayNode runs = Json.array();
        entries.forEach(e -> runs.add(e.toJson()));
        final ArrayNode src = Json.array();
        for (LogSource s : sources) {
            final ObjectNode j = Json.object();
            j.put("origin", s.origin());
            j.put("name", s.name());
            j.put("root", ProjectPaths.display(projectRoot, s.root()));
            j.put("present", Files.isDirectory(s.root()));
            j.put("runs", perSource.getOrDefault(s.origin() + ":" + s.name(), 0));
            src.add(j);
        }
        final ObjectNode out = Json.object();
        out.set("runs", runs);
        out.set("sources", src);
        out.put("skipped", skipped);
        return out;
    }

    private Optional<RunIndexEntry> read(LogSource source, Path file, long size, long modified) {
        if (size > MAX_LOG_BYTES) {
            return Optional.empty();
        }
        final Optional<String> rel = ProjectPaths.relativeInside(source.root(), file);
        if (rel.isEmpty() || rel.get().isEmpty()) {
            return Optional.empty();
        }
        final String display = ProjectPaths.display(projectRoot, file);
        final List<RunRecord> records;
        try {
            records = LogReader.readFile(file, display);
        } catch (UncheckedIOException | IllegalStateException e) {
            return Optional.empty();
        }
        if (records.size() != 1 || records.get(0).startedAt.isEmpty()) {
            return Optional.empty();  // no finished run, several runs, or no RunStarted (the viewer needs both)
        }
        final String path = rel.get();
        final String stem = path.substring(0, path.length() - ".jsonl".length());
        final int slash = path.indexOf('/');
        final String set = slash < 0 ? "" : path.substring(0, slash);
        final String recording = records.get(0).strategy.equals("replay") ? recordingOf(file) : "";
        return Optional.of(RunIndexEntry.of(source.origin() + ":" + source.name() + "/" + stem, source, set, display, file, size, modified,
                records.get(0), recording));
    }

    /** A replay's recording: the file name its replayed requests name ("replay:confirm-u1-g7-email-nt.jsonl"), or "". */
    static String recordingOf(Path log) {
        for (JsonNode e : LogReader.events(log)) {
            if (e.path("type").asText("").equals("LLMRequest")) {
                final String model = e.path("data").path("model").asText("");
                return model.startsWith("replay:") ? model.substring("replay:".length()) : "";
            }
        }
        return "";
    }

    /** Every regular *.jsonl below {@code root} (links, to folders or files, are not followed), sorted; none if the folder is missing. */
    static List<Path> logFiles(Path root) {
        if (!Files.isDirectory(root)) {
            return List.of();
        }
        try (Stream<Path> walk = Files.walk(root)) {
            return walk.filter(p -> p.getFileName().toString().endsWith(".jsonl")).filter(p -> Files.isRegularFile(p, LinkOption.NOFOLLOW_LINKS))
                    .map(p -> p.toAbsolutePath().normalize()).sorted().toList();
        } catch (IOException | UncheckedIOException e) {
            return List.of();
        }
    }
}
