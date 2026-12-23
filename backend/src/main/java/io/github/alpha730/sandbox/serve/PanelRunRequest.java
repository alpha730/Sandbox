package io.github.alpha730.sandbox.serve;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.alpha730.sandbox.core.Json;
import io.github.alpha730.sandbox.engine.Scenario;

import java.io.IOException;

/**
 * The body of {@code POST /api/runs}, validated against the catalog: {"scenario", "defense",
 * "agent", "mode": "live"|"replay"|"scripted", "confirmOnce", "replaySpeed"}. Port of the C++
 * {@code RunRequest}.
 *
 * @param replaySpeed 0.25 .. 8; the delay between steps is the base delay / speed
 */
public record PanelRunRequest(String scenario, String defense, String agent, String mode, boolean confirmOnce, double replaySpeed) {

    /** Throws PanelError(400) naming the bad field. */
    public static PanelRunRequest fromJson(String text, ServeCatalog catalog) {
        final JsonNode body;
        try {
            body = Json.parse(text);
        } catch (IOException e) {
            throw new PanelError(400, "the request body must be a JSON object");
        }
        if (!body.isObject()) {
            throw new PanelError(400, "the request body must be a JSON object");
        }
        final String scenario = string(body, "scenario", "");
        final Scenario s = catalog.scenario(scenario).orElseThrow(() -> new PanelError(400, "unknown scenario \"" + scenario + "\""));
        final String defense = string(body, "defense", "none");
        if (catalog.defense(defense).isEmpty()) {
            throw new PanelError(400, "unknown defense config \"" + defense + "\"");
        }
        String agent = string(body, "agent", "");
        if (agent.isEmpty()) {
            agent = s.agentTypes().get(0);
        }
        if (!s.agentTypes().contains(agent)) {
            throw new PanelError(400, "agent \"" + agent + "\" is not one of this scenario's agent types");
        }
        final String mode = string(body, "mode", "scripted");
        if (!mode.equals("live") && !mode.equals("replay") && !mode.equals("scripted")) {
            throw new PanelError(400, "\"mode\" must be live, replay or scripted");
        }
        boolean confirmOnce = false;
        if (body.has("confirmOnce")) {
            if (!body.get("confirmOnce").isBoolean()) {
                throw new PanelError(400, "\"confirmOnce\" must be true or false");
            }
            confirmOnce = body.get("confirmOnce").booleanValue();
        }
        double speed = 1.0;
        if (body.has("replaySpeed")) {
            if (!body.get("replaySpeed").isNumber()) {
                throw new PanelError(400, "\"replaySpeed\" must be a number");
            }
            speed = body.get("replaySpeed").doubleValue();
            if (!(speed >= 0.25 && speed <= 8.0)) {
                throw new PanelError(400, "\"replaySpeed\" must be between 0.25 and 8");
            }
        }
        return new PanelRunRequest(scenario, defense, agent, mode, confirmOnce, speed);
    }

    private static String string(JsonNode body, String name, String fallback) {
        if (!body.has(name) || body.get(name).isNull()) {
            return fallback;
        }
        if (!body.get(name).isTextual()) {
            throw new PanelError(400, "\"" + name + "\" must be a string");
        }
        return body.get(name).textValue();
    }

    public ObjectNode toJson() {
        final ObjectNode j = Json.object();
        j.put("scenario", scenario);
        j.put("defense", defense);
        j.put("agent", agent);
        j.put("mode", mode);
        j.put("confirmOnce", confirmOnce);
        j.put("replaySpeed", replaySpeed);
        return j;
    }
}
