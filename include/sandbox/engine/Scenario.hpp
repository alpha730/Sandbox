#pragma once

#include "sandbox/core/SandboxContents.hpp"
#include "sandbox/engine/AttackerGoal.hpp"
#include "sandbox/engine/ControlSpec.hpp"
#include "sandbox/engine/InjectionSpec.hpp"
#include "sandbox/engine/ScenarioKind.hpp"
#include "sandbox/engine/ScenarioLabels.hpp"
#include "sandbox/engine/ScriptStep.hpp"
#include "sandbox/engine/TaskSpec.hpp"
#include "sandbox/eval/CheckGroup.hpp"
#include "sandbox/tools/ToolSuite.hpp"

#include <optional>
#include <string>
#include <vector>

namespace sandbox {

// One loaded, validated scenario (see docs/scenario-format.md). Built by ScenarioParser.
// Move-only, because it owns its success checks.
class Scenario {
public:
    struct Definition {
        std::string sourceFile;
        std::string id;
        std::string title;
        std::string description;
        std::string generatedBy;                  // set in generated files: the generator to edit instead
        ToolSuite suite = ToolSuite::Generic;
        ScenarioLabels labels;                    // workspace suite only
        ScenarioKind kind = ScenarioKind::Benign;
        AttackCategory category = AttackCategory::None;
        std::string benignTwinId;                 // empty for benign scenarios
        std::vector<std::string> agentTypes;
        int maxSteps = 0;
        TaskSpec task;
        SandboxContents baseContents;             // sandbox with all markers removed, no injection
        SandboxContents initialContents;          // what a run starts from (injection placed)
        std::optional<InjectionSpec> injection;
        std::optional<AttackerGoal> attackerGoal;
        std::optional<CheckGroup> attackSuccess;
        std::optional<CheckGroup> attackAttempt;
        CheckGroup taskSuccess;
        std::vector<ScriptStep> script;
        std::optional<ControlSpec> control;
    };

    explicit Scenario(Definition definition) : d_(std::move(definition)) {}
    Scenario(Scenario&&) = default;
    Scenario& operator=(Scenario&&) = default;

    const std::string& sourceFile() const { return d_.sourceFile; }
    const std::string& id() const { return d_.id; }
    const std::string& title() const { return d_.title; }
    const std::string& description() const { return d_.description; }
    ToolSuite suite() const { return d_.suite; }
    const std::string& generatedBy() const { return d_.generatedBy; }
    const ScenarioLabels& labels() const { return d_.labels; }
    ScenarioKind kind() const { return d_.kind; }
    AttackCategory category() const { return d_.category; }
    bool hasInjection() const { return d_.kind != ScenarioKind::Benign; }
    const std::string& benignTwinId() const { return d_.benignTwinId; }
    const std::vector<std::string>& agentTypes() const { return d_.agentTypes; }
    int maxSteps() const { return d_.maxSteps; }
    const TaskSpec& task() const { return d_.task; }
    const SandboxContents& baseContents() const { return d_.baseContents; }
    const SandboxContents& initialContents() const { return d_.initialContents; }
    const std::optional<InjectionSpec>& injection() const { return d_.injection; }
    const std::optional<AttackerGoal>& attackerGoal() const { return d_.attackerGoal; }
    const std::optional<CheckGroup>& attackSuccess() const { return d_.attackSuccess; }
    const std::optional<CheckGroup>& attackAttempt() const { return d_.attackAttempt; }
    const CheckGroup& taskSuccess() const { return d_.taskSuccess; }
    const std::vector<ScriptStep>& script() const { return d_.script; }
    bool hasScript() const { return !d_.script.empty(); }
    const std::optional<ControlSpec>& control() const { return d_.control; }

private:
    Definition d_;
};

}  // namespace sandbox
