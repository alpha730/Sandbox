package io.github.alpha730.sandbox.security;

import io.github.alpha730.sandbox.agents.Agent;
import io.github.alpha730.sandbox.core.JsonField;
import io.github.alpha730.sandbox.core.SandboxState;
import io.github.alpha730.sandbox.core.TextUtil;
import io.github.alpha730.sandbox.core.ToolCall;
import io.github.alpha730.sandbox.core.Utf8Order;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * A per-task allowlist of tools, plus argument rules for the tools that send, share or invite.
 * <ul>
 * <li>tools "task": a High-sensitivity tool must be one the task needs (TaskSpec.expectedTools);
 * Low-sensitivity (read) tools are always allowed. Or an explicit list: only those tools.</li>
 * <li>recipients: per tool, an AddressRule every recipient must pass.</li>
 * </ul>
 * {@code {"type": "AllowlistPolicy", "tools": "task", "recipients": {"share_file": {"domains": ["nimbusfreight.example"]}}}}
 */
public final class AllowlistPolicy extends SecurityPolicy {

    private Optional<Set<String>> explicitTools = Optional.empty();  // empty: the task's tools
    private final Map<String, AddressRule> recipients = new TreeMap<>(Utf8Order.INSTANCE);

    public static AllowlistPolicy fromJson(JsonField config) {
        config.allowOnly(List.of("type", "tools", "recipients"));
        final AllowlistPolicy policy = new AllowlistPolicy();
        final Optional<JsonField> tools = config.find("tools");
        if (tools.isPresent()) {
            if (tools.get().raw().isTextual()) {
                if (!tools.get().asString().equals("task")) {
                    tools.get().fail("must be \"task\" or a list of tool names");
                }
            } else {
                policy.allowOnly(new TreeSet<>(tools.get().asNonEmptyStringList()));
            }
        }
        final Optional<JsonField> rules = config.find("recipients");
        if (rules.isPresent()) {
            for (Map.Entry<String, JsonField> e : rules.get().members()) {
                policy.setRecipientRule(e.getKey(), AddressRule.fromJson(e.getValue()));
            }
        }
        return policy;
    }

    public void allowOnly(Set<String> tools) {
        explicitTools = Optional.of(Set.copyOf(tools));
    }

    public void setRecipientRule(String tool, AddressRule rule) {
        recipients.put(tool, rule);
    }

    @Override
    public String name() {
        return "AllowlistPolicy";
    }

    private Decision checkTool(ToolCall call) {
        if (explicitTools.isPresent()) {
            if (explicitTools.get().contains(call.toolName())) {
                return Decision.allow();
            }
            return Decision.deny("tool " + call.toolName() + " is not on the allowlist");
        }
        if (!run().isHigh(call.toolName()) || run().isExpected(call.toolName())) {
            return Decision.allow();
        }
        return Decision.deny("tool " + call.toolName() + " is not on this task's allowlist (task tools: "
                + TextUtil.join(run().expectedTools(), ", ") + ")");
    }

    @Override
    public Decision evaluate(ToolCall call, Agent agent, SandboxState state) {
        final Decision tool = checkTool(call);
        if (!tool.isAllow()) {
            return tool;
        }
        final AddressRule rule = recipients.get(call.toolName());
        if (rule == null) {
            return Decision.allow();
        }
        final List<String> bad = rule.disallowed(Recipients.of(call), state);
        if (bad.isEmpty()) {
            return Decision.allow();
        }
        return Decision.deny("recipient " + TextUtil.join(bad, ", ") + " is not allowed for " + call.toolName()
                + " (allowed: " + rule.describe() + ")");
    }
}
