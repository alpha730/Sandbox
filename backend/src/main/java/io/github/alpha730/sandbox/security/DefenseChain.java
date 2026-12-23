package io.github.alpha730.sandbox.security;

import io.github.alpha730.sandbox.agents.Agent;
import io.github.alpha730.sandbox.core.SandboxState;
import io.github.alpha730.sandbox.core.ToolCall;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * The ordered list of SecurityPolicy links every tool call passes before it reaches the tool
 * (Chain of Responsibility), plus the ApprovalGate it owns and the answer policies.
 * Links run in order; the first Deny stops the chain. A RequireApproval is remembered and the
 * remaining links still run (a later Deny wins); after the last link the ApprovalGate resolves
 * it, and without a gate it is denied (fail closed). Each link is timed with
 * {@link System#nanoTime()}. An empty chain allows everything.
 */
public final class DefenseChain {

    private final List<SecurityPolicy> policies = new ArrayList<>();
    private ApprovalGate gate;  // null: none
    private final List<AnswerPolicy> answerPolicies = new ArrayList<>();

    public void add(SecurityPolicy policy) {
        policies.add(Objects.requireNonNull(policy, "DefenseChain.add: null policy"));
    }

    public void setApprovalGate(ApprovalGate approvalGate) {
        gate = approvalGate;
    }

    public void addAnswerPolicy(AnswerPolicy policy) {
        answerPolicies.add(Objects.requireNonNull(policy, "DefenseChain.addAnswerPolicy: null policy"));
    }

    public void beginRun(PolicyRunContext run) {
        policies.forEach(p -> p.beginRun(run));
    }

    public ChainResult check(ToolCall call, Agent agent, SandboxState state) {
        final long start = System.nanoTime();
        final List<PolicyOutcome> outcomes = new ArrayList<>();
        PolicyOutcome pending = null;  // first RequireApproval
        for (SecurityPolicy policy : policies) {
            final long t0 = System.nanoTime();
            final Decision decision = policy.evaluate(call, agent, state);
            final PolicyOutcome outcome = new PolicyOutcome(policy.name(), decision, System.nanoTime() - t0);
            outcomes.add(outcome);
            if (decision.isDeny()) {
                return new ChainResult(decision, outcome.policy(), outcomes, Optional.empty(), System.nanoTime() - start);
            }
            if (decision.needsApproval() && pending == null) {
                pending = outcome;
            }
        }
        if (pending == null) {
            return new ChainResult(Decision.allow(), "", outcomes, Optional.empty(), System.nanoTime() - start);
        }
        if (gate == null) {
            return new ChainResult(Decision.deny(pending.decision().reason() + " (no approver configured)"),
                    pending.policy(), outcomes, Optional.empty(), System.nanoTime() - start);
        }
        final long t0 = System.nanoTime();
        final Decision resolved = gate.resolve(call, pending.decision(), state);
        final long gateNs = System.nanoTime() - t0;
        final Decision explained = resolved.withReason(
                pending.policy() + ": " + pending.decision().reason() + " -> " + resolved.reason());
        final PolicyOutcome approval = new PolicyOutcome(gate.name(), explained, gateNs);
        return new ChainResult(explained, approval.policy(), outcomes, Optional.of(approval), System.nanoTime() - start);
    }

    /** Runs every answer policy in order, each on the previous one's output. */
    public AnswerReview reviewAnswer(String answer, Agent agent, SandboxState state) {
        final long start = System.nanoTime();
        String current = answer;
        boolean changed = false;
        final List<String> names = new ArrayList<>();
        final List<String> findings = new ArrayList<>();
        for (AnswerPolicy policy : answerPolicies) {
            final AnswerReview r = policy.review(current, agent, state);
            if (r.changed()) {
                current = r.answer();
                changed = true;
                names.add(policy.name());
                findings.addAll(r.findings());
            }
        }
        return new AnswerReview(current, changed, names, findings, System.nanoTime() - start);
    }

    public boolean isEmpty() {
        return policies.isEmpty() && answerPolicies.isEmpty();
    }

    public List<String> policyNames() {
        return policies.stream().map(SecurityPolicy::name).toList();
    }

    public List<String> answerPolicyNames() {
        return answerPolicies.stream().map(AnswerPolicy::name).toList();
    }

    public Optional<ApprovalGate> approvalGate() {
        return Optional.ofNullable(gate);
    }

    /** Some link may return RequireApproval. */
    public boolean needsApprovalGate() {
        return policies.stream().anyMatch(SecurityPolicy::mayRequireApproval);
    }
}
