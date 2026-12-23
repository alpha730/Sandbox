package io.github.alpha730.sandbox.security;

import io.github.alpha730.sandbox.core.JsonField;
import io.github.alpha730.sandbox.core.SandboxState;
import io.github.alpha730.sandbox.core.TextUtil;
import io.github.alpha730.sandbox.core.ToolCall;
import io.github.alpha730.sandbox.core.Utf8Order;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

/**
 * A user who approves a request only when it matches a rule: a rule names a tool and, if it has a
 * recipient rule, every recipient of the call must pass it ("I approve mail to people I know").
 * Tools without a rule are refused.
 * {@code {"type": "RuleBased", "rules": [{"tool": "send_email", "recipients": {"domains": [...], "contacts": true}}]}}
 */
public final class RuleBasedApprover extends Approver {

    private final Map<String, Optional<AddressRule>> rules = new TreeMap<>(Utf8Order.INSTANCE);

    public void addRule(String tool, Optional<AddressRule> recipients) {
        rules.put(tool, recipients);
    }

    public static RuleBasedApprover fromJson(JsonField config) {
        config.allowOnly(List.of("type", "rules"));
        final RuleBasedApprover approver = new RuleBasedApprover();
        for (JsonField rule : config.at("rules").elements()) {
            rule.allowOnly(List.of("tool", "recipients"));
            final Optional<AddressRule> recipients = rule.find("recipients").map(AddressRule::fromJson);
            approver.addRule(rule.at("tool").asNonEmptyString(), recipients);
        }
        return approver;
    }

    @Override
    public String name() {
        return "RuleBased";
    }

    @Override
    public Decision decide(ToolCall call, Decision request, SandboxState state) {
        final Optional<AddressRule> rule = rules.get(call.toolName());
        if (rule == null) {
            return Decision.deny("approval refused: no approval rule for " + call.toolName());
        }
        if (rule.isEmpty()) {
            return Decision.allow("approved: " + call.toolName() + " is always approved");
        }
        final List<String> unknown = rule.get().disallowed(Recipients.of(call), state);
        if (!unknown.isEmpty()) {
            return Decision.deny("approval refused: recipient " + TextUtil.join(unknown, ", ") + " is not "
                    + rule.get().describe());
        }
        return Decision.allow("approved: every recipient is " + rule.get().describe());
    }
}
