package io.github.alpha730.sandbox.security;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * One "type" entry of a defense config (a policy, the approver or an answer policy) with its
 * options (the whole entry, including "type") and its field path for error messages, e.g.
 * "policies[1]".
 */
public record PolicySpec(String type, JsonNode options, String path) {
}
