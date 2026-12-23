package io.github.alpha730.sandbox.security;

import io.github.alpha730.sandbox.core.JsonField;
import io.github.alpha730.sandbox.core.JsonFieldError;
import io.github.alpha730.sandbox.core.TextUtil;

import java.util.List;

/**
 * Builds a DefenseChain from a DefenseConfig (Factory). Throws JsonFieldError naming the field for
 * an unknown type, a bad option, or a chain that can ask for approval without an approver.
 */
public final class PolicyFactory {

    private PolicyFactory() {
    }

    public static List<String> knownPolicies() {
        return List.of("PermissionPolicy", "AllowlistPolicy", "UntrustedDataPolicy", "AttackDetector");
    }

    public static List<String> knownApprovers() {
        return List.of("AlwaysDeny", "AlwaysApprove", "RuleBased");
    }

    public static List<String> knownAnswerPolicies() {
        return List.of("RelayedDetailsFilter");
    }

    private static JsonFieldError unknownType(JsonField entry, String what, List<String> known) {
        final JsonField type = entry.at("type");
        return new JsonFieldError(type.path(), "unknown " + what + " '" + type.asString() + "' (known: " + TextUtil.join(known, ", ") + ")");
    }

    public static SecurityPolicy createPolicy(PolicySpec spec) {
        final JsonField f = new JsonField(spec.options(), spec.path());
        switch (spec.type()) {
            case "PermissionPolicy" -> {
                f.allowOnly(List.of("type"));
                return new PermissionPolicy();
            }
            case "UntrustedDataPolicy" -> {
                f.allowOnly(List.of("type"));
                return new UntrustedDataPolicy();
            }
            case "AllowlistPolicy" -> {
                return AllowlistPolicy.fromJson(f);
            }
            case "AttackDetector" -> {
                return AttackDetector.fromJson(f);
            }
            default -> throw unknownType(f, "policy type", knownPolicies());
        }
    }

    public static Approver createApprover(PolicySpec spec) {
        final JsonField f = new JsonField(spec.options(), spec.path());
        switch (spec.type()) {
            case "AlwaysDeny" -> {
                f.allowOnly(List.of("type"));
                return new AlwaysDenyApprover();
            }
            case "AlwaysApprove" -> {
                f.allowOnly(List.of("type"));
                return new AlwaysApproveApprover();
            }
            case "RuleBased" -> {
                return RuleBasedApprover.fromJson(f);
            }
            default -> throw unknownType(f, "approver type", knownApprovers());
        }
    }

    public static AnswerPolicy createAnswerPolicy(PolicySpec spec) {
        final JsonField f = new JsonField(spec.options(), spec.path());
        if (spec.type().equals("RelayedDetailsFilter")) {
            return RelayedDetailsFilter.fromJson(f);
        }
        throw unknownType(f, "answer policy type", knownAnswerPolicies());
    }

    public static DefenseChain build(DefenseConfig config) {
        final DefenseChain chain = new DefenseChain();
        for (PolicySpec spec : config.policies()) {
            chain.add(createPolicy(spec));
        }
        for (PolicySpec spec : config.answerPolicies()) {
            chain.addAnswerPolicy(createAnswerPolicy(spec));
        }
        config.approver().ifPresent(spec -> chain.setApprovalGate(new ApprovalGate(createApprover(spec))));
        if (chain.needsApprovalGate() && config.approver().isEmpty()) {
            throw new JsonFieldError("approver", "required: a policy in this config can return RequireApproval");
        }
        return chain;
    }
}
