package io.github.alpha730.sandbox.security;

import com.fasterxml.jackson.databind.node.ArrayNode;
import io.github.alpha730.sandbox.core.Json;

import java.util.List;
import java.util.Optional;

/**
 * What the DefenseChain decided about one call: the final decision, which link decided it
 * ("" when allowed, a policy name, or "ApprovalGate(...)"), every link's decision and time up to
 * the deciding link, the approval if one was asked for, and the total time.
 */
public record ChainResult(Decision decision, String decidedBy, List<PolicyOutcome> outcomes,
                          Optional<PolicyOutcome> approval, long totalNs) {

    public ChainResult {
        outcomes = List.copyOf(outcomes);
    }

    public boolean allowed() {
        return decision.isAllow();
    }

    /** Every outcome and then the approval, as {policy, decision, reason, time_ns}. */
    public ArrayNode outcomesJson() {
        final ArrayNode out = Json.array();
        outcomes.forEach(o -> out.add(o.toJson()));
        approval.ifPresent(a -> out.add(a.toJson()));
        return out;
    }
}
