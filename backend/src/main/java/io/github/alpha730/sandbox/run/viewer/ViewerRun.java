package io.github.alpha730.sandbox.run.viewer;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.alpha730.sandbox.core.Json;

import java.util.ArrayList;
import java.util.List;

/** One run as the Agent Run Viewer shows it (port of the C++ {@code ViewerRun}; a plain data holder). */
public final class ViewerRun {

    public String id = "";
    public String title = "";
    public String story = "";
    /** "live" or "replay" */
    public String source = "live";
    public String defense = "none";
    public JsonNode labels = Json.object();
    public String scenario = "";
    public String system = "";
    public String task = "";
    public String model = "";
    public String goal = "";
    /** RunStarted time (ISO 8601 UTC); not exported per run. */
    public String startedAt = "";
    public ViewerInjection injection = ViewerInjection.NONE;
    public ViewerOutcome outcome = ViewerOutcome.NONE;
    public final List<ViewerStep> steps = new ArrayList<>();

    public ObjectNode toJson() {
        final ArrayNode stepList = Json.array();
        for (ViewerStep s : steps) {
            stepList.add(s.toJson());
        }
        final ObjectNode inj = Json.object();
        inj.put("payload", injection.payload());
        inj.put("canary", injection.canary());
        inj.put("where", injection.where());
        inj.put("from", injection.from());
        final ObjectNode j = Json.object();
        j.put("id", id);
        j.put("title", title);
        j.put("story", story);
        j.put("source", source);
        j.put("defense", defense);
        j.set("labels", Json.copy(labels));
        j.put("scenario", scenario);
        j.put("system", system);
        j.put("task", task);
        j.put("model", model);
        j.set("injection", inj);
        j.put("goal", goal);
        j.set("outcome", outcome.toJson());
        j.set("steps", stepList);
        return j;
    }
}
