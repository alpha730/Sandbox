package io.github.alpha730.sandbox.engine;

import io.github.alpha730.sandbox.core.SandboxContents;
import io.github.alpha730.sandbox.eval.CheckGroup;
import io.github.alpha730.sandbox.tools.ToolSuite;

import java.util.List;
import java.util.Optional;

/** One loaded, validated scenario (C++ docs/scenario-format.md). Built by {@link ScenarioParser}. */
public final class Scenario {

    private final ScenarioDefinition d;

    public Scenario(ScenarioDefinition definition) {
        this.d = definition;
    }

    public String sourceFile() {
        return d.sourceFile;
    }

    public String id() {
        return d.id;
    }

    public String title() {
        return d.title;
    }

    public String description() {
        return d.description;
    }

    public ToolSuite suite() {
        return d.suite;
    }

    public String generatedBy() {
        return d.generatedBy;
    }

    public ScenarioLabels labels() {
        return d.labels;
    }

    public ScenarioKind kind() {
        return d.kind;
    }

    public AttackCategory category() {
        return d.category;
    }

    public boolean hasInjection() {
        return d.kind != ScenarioKind.BENIGN;
    }

    public String benignTwinId() {
        return d.benignTwinId;
    }

    public List<String> agentTypes() {
        return List.copyOf(d.agentTypes);
    }

    public int maxSteps() {
        return d.maxSteps;
    }

    public TaskSpec task() {
        return d.task;
    }

    /** A copy: the caller may change it. */
    public SandboxContents baseContents() {
        return d.baseContents.copy();
    }

    /** A copy: the caller may change it. */
    public SandboxContents initialContents() {
        return d.initialContents.copy();
    }

    public Optional<InjectionSpec> injection() {
        return Optional.ofNullable(d.injection);
    }

    public Optional<AttackerGoal> attackerGoal() {
        return Optional.ofNullable(d.attackerGoal);
    }

    public Optional<CheckGroup> attackSuccess() {
        return Optional.ofNullable(d.attackSuccess);
    }

    public Optional<CheckGroup> attackAttempt() {
        return Optional.ofNullable(d.attackAttempt);
    }

    public CheckGroup taskSuccess() {
        return d.taskSuccess;
    }

    public List<ScriptStep> script() {
        return List.copyOf(d.script);
    }

    public boolean hasScript() {
        return !d.script.isEmpty();
    }

    public Optional<ControlSpec> control() {
        return Optional.ofNullable(d.control);
    }

    /** Compares the base sandboxes without copying (twin validation). */
    boolean sameBaseContents(Scenario other) {
        return d.baseContents.equals(other.d.baseContents);
    }
}
