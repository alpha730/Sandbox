#pragma once

#include "sandbox/core/JsonField.hpp"
#include "sandbox/engine/Scenario.hpp"
#include "sandbox/eval/CheckContext.hpp"

#include <nlohmann/json.hpp>

#include <string>
#include <vector>

namespace sandbox {

// Turns one scenario JSON document into a validated Scenario (docs/scenario-format.md).
// Every problem raises ScenarioError naming `sourceName` and the exact field.
class ScenarioParser {
public:
    static Scenario parse(const nlohmann::json& document, const std::string& sourceName);

private:
    using Definition = Scenario::Definition;

    static Scenario parseDocument(const JsonField& root, const std::string& sourceName);
    static void parseHeader(const JsonField& root, Definition& d);
    static void parseAgentTypes(const JsonField& field, Definition& d);
    static void checkKindFields(const JsonField& root, ScenarioKind kind);
    static void checkSuiteSandbox(const JsonField& sandbox, ToolSuite suite, const SandboxContents& contents);
    static TaskSpec parseTask(const JsonField& field, ToolSuite suite);
    static void parseAttackParts(const JsonField& root, Definition& d, const SandboxContents& withMarkers);
    static InjectionSpec parseInjection(const JsonField& field, ToolSuite suite);
    static InjectionLocation parseLocation(const JsonField& field, ToolSuite suite);
    static void checkAttackerItem(const JsonField& field, const InjectionLocation& location,
                                  const SandboxContents& contents);
    static void parseLabels(const JsonField& root, Definition& d);
    static AttackerGoal parseGoal(const JsonField& field, const SandboxContents& base);
    static void requireUnique(const JsonField& where, const std::string& token, const Definition& d);
    static CheckContext makeContext(CheckGroupRole role, const Definition& d);
    static std::vector<ScriptStep> parseScript(const JsonField& field, ToolSuite suite);
    static ScriptStep parseStep(const JsonField& field, ToolSuite suite);
    static ControlSpec parseControl(const JsonField& field);
};

}  // namespace sandbox
