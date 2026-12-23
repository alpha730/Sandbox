package io.github.alpha730.sandbox.engine;

import com.fasterxml.jackson.databind.JsonNode;

/** A database row the attacker wants deleted or changed (descriptive only). */
public record RecordRef(String table, JsonNode id) {
}
