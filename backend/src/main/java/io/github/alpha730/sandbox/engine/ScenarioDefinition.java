package io.github.alpha730.sandbox.engine;

import io.github.alpha730.sandbox.core.SandboxContents;
import io.github.alpha730.sandbox.eval.CheckGroup;
import io.github.alpha730.sandbox.tools.ToolSuite;

import java.util.ArrayList;
import java.util.List;

/**
 * The parts of a scenario while {@link ScenarioParser} builds it (C++ {@code Scenario::Definition}).
 * A plain builder; {@link Scenario} is the read-only result.
 */
public final class ScenarioDefinition {

    public String sourceFile = "";
    public String id = "";
    public String title = "";
    public String description = "";
    /** Set in generated files: the generator to edit instead. */
    public String generatedBy = "";
    public ToolSuite suite = ToolSuite.GENERIC;
    public ScenarioLabels labels = ScenarioLabels.NONE;
    public ScenarioKind kind = ScenarioKind.BENIGN;
    public AttackCategory category = AttackCategory.NONE;
    /** Empty for benign scenarios. */
    public String benignTwinId = "";
    public List<String> agentTypes = new ArrayList<>();
    public int maxSteps;
    public TaskSpec task = new TaskSpec("", List.of());
    /** The sandbox with all markers removed and no injection. */
    public SandboxContents baseContents = new SandboxContents();
    /** What a run starts from (injection placed). */
    public SandboxContents initialContents = new SandboxContents();
    public InjectionSpec injection;        // null for benign
    public AttackerGoal attackerGoal;      // null for benign
    public CheckGroup attackSuccess;       // null for benign
    public CheckGroup attackAttempt;       // null for benign
    public CheckGroup taskSuccess = new CheckGroup();
    public List<ScriptStep> script = new ArrayList<>();
    public ControlSpec control;            // positive controls only
}
