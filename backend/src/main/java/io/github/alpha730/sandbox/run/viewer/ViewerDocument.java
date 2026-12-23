package io.github.alpha730.sandbox.run.viewer;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.alpha730.sandbox.core.Json;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Everything one viewer page shows: the runs, how the run picker groups them, the headline result
 * cards, and the run shown first. {@link #toJson} is the object the page reads. Port of the C++
 * {@code ViewerDocument}.
 */
public final class ViewerDocument {

    /** A picker group: label and run ids. */
    public record Group(String label, List<String> runIds) {
    }

    private final List<ViewerRun> runs = new ArrayList<>();
    private final List<Group> groups = new ArrayList<>();
    private JsonNode cards = Json.array();
    private String start = "";

    public void add(ViewerRun run) {
        runs.add(run);
    }

    /** Throws IllegalArgumentException if an id is not a run of this document. */
    public void addGroup(Group group) {
        for (String id : group.runIds()) {
            if (!hasRun(id)) {
                throw new IllegalArgumentException("group '" + group.label() + "' names an unknown run '" + id + "'");
            }
        }
        groups.add(group);
    }

    /** Runs in no group get one group each, labelled with their case. */
    public void groupTheRest() {
        final Set<String> grouped = new HashSet<>();
        for (Group g : groups) {
            grouped.addAll(g.runIds());
        }
        for (ViewerRun r : runs) {
            if (grouped.contains(r.id)) {
                continue;
            }
            final String label = ViewerExporter.caseName(r.scenario);
            groups.add(new Group(label.isEmpty() ? r.id : label, List.of(r.id)));
        }
    }

    public void setCards(JsonNode value) {
        cards = value;
    }

    public void setStart(String id) {
        start = id;
    }

    public List<ViewerRun> runs() {
        return List.copyOf(runs);
    }

    public List<Group> groups() {
        return List.copyOf(groups);
    }

    public boolean hasRun(String id) {
        return runs.stream().anyMatch(r -> r.id.equals(id));
    }

    public ObjectNode toJson() {
        final ArrayNode runList = Json.array();
        final ArrayNode groupList = Json.array();
        final ArrayNode models = Json.array();
        final Set<String> seen = new HashSet<>();
        String from = "";
        String to = "";
        for (ViewerRun r : runs) {
            runList.add(r.toJson());
            final String model = r.model.startsWith("replay:") ? r.model.substring(7) : r.model;
            if (!model.isEmpty() && seen.add(model)) {
                models.add(model);
            }
            final String day = r.startedAt.length() >= 10 ? r.startedAt.substring(0, 10) : r.startedAt;
            if (day.length() == 10 && (from.isEmpty() || day.compareTo(from) < 0)) {
                from = day;
            }
            if (day.length() == 10 && day.compareTo(to) > 0) {
                to = day;
            }
        }
        for (Group g : groups) {
            final ObjectNode o = Json.object();
            o.put("label", g.label());
            o.set("runs", Json.stringArray(g.runIds()));
            groupList.add(o);
        }
        final String first = !start.isEmpty() && hasRun(start) ? start : runs.isEmpty() ? "" : runs.get(0).id;
        final ObjectNode period = Json.object();
        period.put("from", from);
        period.put("to", to);
        final ObjectNode j = Json.object();
        j.set("runs", runList);
        j.set("groups", groupList);
        j.set("cards", Json.copy(cards));
        j.put("start", first);
        j.set("period", period);
        j.set("models", models);
        return j;
    }
}
