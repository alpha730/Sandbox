package io.github.alpha730.sandbox.security;

import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.alpha730.sandbox.core.Json;

/** One link's verdict on one call, and how long the link took. */
public record PolicyOutcome(String policy, Decision decision, long timeNs) {

    /** {policy, decision, reason, time_ns}, as in the PolicyDecision event. */
    public ObjectNode toJson() {
        final ObjectNode out = Json.object();
        out.put("policy", policy);
        out.put("decision", decision.type().label());
        out.put("reason", decision.reason());
        out.put("time_ns", timeNs);
        return out;
    }
}
