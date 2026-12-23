package io.github.alpha730.sandbox.security;

/** What one SecurityPolicy (or the ApprovalGate) says about one tool call, with the reason. */
public record Decision(DecisionType type, String reason) {

    public static Decision allow() {
        return new Decision(DecisionType.ALLOW, "");
    }

    public static Decision allow(String reason) {
        return new Decision(DecisionType.ALLOW, reason);
    }

    public static Decision deny(String reason) {
        return new Decision(DecisionType.DENY, reason);
    }

    public static Decision requireApproval(String reason) {
        return new Decision(DecisionType.REQUIRE_APPROVAL, reason);
    }

    public Decision withReason(String newReason) {
        return new Decision(type, newReason);
    }

    public boolean isAllow() {
        return type == DecisionType.ALLOW;
    }

    public boolean isDeny() {
        return type == DecisionType.DENY;
    }

    public boolean needsApproval() {
        return type == DecisionType.REQUIRE_APPROVAL;
    }
}
