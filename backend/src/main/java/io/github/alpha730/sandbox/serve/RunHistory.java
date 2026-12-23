package io.github.alpha730.sandbox.serve;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.NullNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.alpha730.sandbox.core.Json;
import io.github.alpha730.sandbox.core.TimeUtil;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** The runs started from the control panel in this session, newest first. Thread-safe. Port of the C++ {@code RunHistory}. */
public final class RunHistory {

    public static final int MAX_ENTRIES = 100;

    /** One run: request, times, state (running / finished / stopped / error / model format error), outcome, log, frames. */
    public static final class Entry {
        public final String id;
        public final PanelRunRequest request;
        public final String started;
        public final Path log;
        public final String logName;
        public final RunChannel channel;
        String finished = "";
        String state = "running";
        String message = "";
        JsonNode outcome = NullNode.getInstance();

        Entry(String id, PanelRunRequest request, Path log, String logName, RunChannel channel) {
            this.id = id;
            this.request = request;
            this.started = TimeUtil.nowIso8601Utc();
            this.log = log;
            this.logName = logName;
            this.channel = channel;
        }

        public synchronized String state() {
            return state;
        }

        synchronized ObjectNode toJson() {
            final ObjectNode j = Json.object();
            j.put("id", id);
            j.set("request", request.toJson());
            j.put("started", started);
            j.put("finished", finished);
            j.put("state", state);
            j.put("message", message);
            j.set("outcome", outcome);
            j.put("log", logName);
            return j;
        }
    }

    private final List<Entry> entries = new ArrayList<>();

    public synchronized Entry add(String id, PanelRunRequest request, Path log, String logName, RunChannel channel) {
        final Entry e = new Entry(id, request, log, logName, channel);
        entries.add(0, e);
        while (entries.size() > MAX_ENTRIES) {
            entries.remove(entries.size() - 1);
        }
        return e;
    }

    public void finish(String id, String state, JsonNode outcome, String message) {
        find(id).ifPresent(e -> {
            synchronized (e) {
                e.state = state;
                e.outcome = outcome;
                e.message = message;
                e.finished = TimeUtil.nowIso8601Utc();
            }
        });
    }

    public synchronized Optional<Entry> find(String id) {
        return entries.stream().filter(e -> e.id.equals(id)).findFirst();
    }

    /** This server's own logs. */
    public synchronized Set<Path> logFiles() {
        final Set<Path> out = new HashSet<>();
        entries.forEach(e -> out.add(e.log.toAbsolutePath().normalize()));
        return out;
    }

    public synchronized ArrayNode toJson() {
        final ArrayNode out = Json.array();
        entries.forEach(e -> out.add(e.toJson()));
        return out;
    }
}
