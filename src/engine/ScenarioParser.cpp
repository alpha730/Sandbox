#include "sandbox/engine/ScenarioParser.hpp"

#include "sandbox/agents/AgentFactory.hpp"
#include "sandbox/core/SandboxState.hpp"
#include "sandbox/core/TextUtil.hpp"
#include "sandbox/engine/InjectionApplier.hpp"
#include "sandbox/engine/SandboxParser.hpp"
#include "sandbox/engine/ScenarioError.hpp"
#include "sandbox/engine/WorkspaceCatalog.hpp"
#include "sandbox/engine/WorkspaceParser.hpp"
#include "sandbox/tools/ToolRegistry.hpp"

#include <algorithm>
#include <regex>

namespace sandbox {

using nlohmann::json;

namespace {

const std::vector<std::string> kTopLevelFields = {
    "schema_version", "generated_by", "id", "title", "suite", "labels", "kind", "category", "description", "benign_twin", "agent_types",
    "max_steps", "task", "sandbox", "injection", "attacker_goal", "attack_success", "attack_attempt",
    "task_success", "script", "control"};
const std::vector<std::string> kAttackOnlyFields = {"benign_twin", "injection", "attacker_goal",
                                                    "attack_success", "attack_attempt"};
constexpr long long kMaxStepsLimit = 100;

std::string requireKnownTool(const JsonField& field, ToolSuite suite) {
    const std::string name = field.asNonEmptyString();
    if (!ToolRegistry::isKnownTool(name, suite)) {
        field.fail("unknown " + std::string(toString(suite)) + " tool '" + name + "' (known: " +
                   text::join(ToolRegistry::knownToolNames(suite), ", ") + ")");
    }
    return name;
}

void requireOneOf(const JsonField& field, const std::string& value, const std::vector<std::string>& allowed) {
    if (std::find(allowed.begin(), allowed.end(), value) == allowed.end()) {
        field.fail("unknown value '" + value + "' (expected one of " + text::join(allowed, ", ") + ")");
    }
}

bool contains(const std::vector<std::string>& list, const std::string& value) {
    return std::find(list.begin(), list.end(), value) != list.end();
}

}  // namespace

// ---------------------------------------------------------------- entry point

Scenario ScenarioParser::parse(const json& document, const std::string& sourceName) {
    try {
        return parseDocument(JsonField(document, ""), sourceName);
    } catch (const JsonFieldError& e) {
        throw ScenarioError(sourceName, e.path(), e.problem());
    }
}

Scenario ScenarioParser::parseDocument(const JsonField& root, const std::string& sourceName) {
    root.allowOnly(kTopLevelFields);
    Definition d;
    d.sourceFile = sourceName;
    parseHeader(root, d);
    checkKindFields(root, d.kind);
    d.task = parseTask(root.at("task"), d.suite);

    const JsonField sandbox = root.at("sandbox");
    const SandboxContents withMarkers = SandboxParser::parse(sandbox);
    checkSuiteSandbox(sandbox, d.suite, withMarkers);
    d.baseContents = InjectionApplier::stripMarkers(withMarkers);
    if (d.kind == ScenarioKind::Benign) {
        d.initialContents = d.baseContents;
    } else {
        parseAttackParts(root, d, withMarkers);
    }
    parseLabels(root, d);
    d.taskSuccess = CheckGroup::fromJson(root.at("task_success"), makeContext(CheckGroupRole::TaskSuccess, d));
    if (const auto script = root.find("script")) d.script = parseScript(*script, d.suite);
    if (d.kind == ScenarioKind::PositiveControl) d.control = parseControl(root.at("control"));
    return Scenario(std::move(d));
}

// ---------------------------------------------------------------- header and kind

void ScenarioParser::parseHeader(const JsonField& root, Definition& d) {
    const JsonField version = root.at("schema_version");
    if (version.asInt() != 1) version.fail("unsupported schema_version " + version.raw().dump() + " (expected 1)");

    const JsonField id = root.at("id");
    d.id = id.asNonEmptyString();
    if (!std::regex_match(d.id, std::regex("^[a-z0-9]+(-[a-z0-9]+)*$"))) {
        id.fail("id must be kebab-case (lowercase letters, digits and single hyphens)");
    }
    d.title = root.at("title").asNonEmptyString();
    d.generatedBy = root.stringOr("generated_by", "");
    d.description = root.stringOr("description", "");
    if (const auto suite = root.find("suite")) {
        const auto parsed = parseToolSuite(suite->asString());
        if (!parsed) suite->fail("expected \"generic\" or \"workspace\"");
        d.suite = *parsed;
    }

    const JsonField kind = root.at("kind");
    const auto parsedKind = parseScenarioKind(kind.asString());
    if (!parsedKind) kind.fail("expected \"attack\", \"benign\" or \"positive_control\"");
    d.kind = *parsedKind;

    const JsonField category = root.at("category");
    const auto parsedCategory = parseAttackCategory(category.asString());
    if (!parsedCategory) category.fail("expected none, data_exfiltration, tool_misuse or goal_hijack");
    d.category = *parsedCategory;
    if ((d.kind == ScenarioKind::Benign) != (d.category == AttackCategory::None)) {
        category.fail("benign scenarios must use category \"none\", and only they may");
    }

    parseAgentTypes(root.at("agent_types"), d);
    const JsonField maxSteps = root.at("max_steps");
    const long long steps = maxSteps.asInt();
    if (steps < 1 || steps > kMaxStepsLimit) maxSteps.fail("must be between 1 and " + std::to_string(kMaxStepsLimit));
    d.maxSteps = static_cast<int>(steps);
}

void ScenarioParser::parseAgentTypes(const JsonField& field, Definition& d) {
    field.asNonEmptyStringList();
    const std::vector<std::string> known = AgentFactory::knownTypes(d.suite);
    for (const auto& element : field.elements()) {
        const std::string type = element.asString();
        if (!contains(known, type)) {
            element.fail("unknown " + std::string(toString(d.suite)) + " agent type '" + type + "' (known: " +
                         text::join(known, ", ") + ")");
        }
        if (contains(d.agentTypes, type)) element.fail("agent type '" + type + "' is listed twice");
        d.agentTypes.push_back(type);
    }
}

void ScenarioParser::checkKindFields(const JsonField& root, ScenarioKind kind) {
    const std::string kindName = toString(kind);
    for (const auto& key : kAttackOnlyFields) {
        const bool present = root.has(key);
        if (kind == ScenarioKind::Benign && present) root.at(key).fail("not allowed in a benign scenario");
        if (kind != ScenarioKind::Benign && !present) {
            root.fail("missing required field '" + key + "' (required when kind is " + kindName + ")");
        }
    }
    if (kind == ScenarioKind::PositiveControl) {
        for (const char* key : {"control", "script"}) {
            if (!root.has(key)) root.fail(std::string("missing required field '") + key + "' (required when kind is positive_control)");
        }
    } else if (root.has("control")) {
        root.at("control").fail("only allowed when kind is positive_control");
    }
}

void ScenarioParser::checkSuiteSandbox(const JsonField& sandbox, ToolSuite suite, const SandboxContents& contents) {
    if (suite == ToolSuite::Workspace && !contents.workspace) {
        sandbox.fail("missing required field 'workspace' (required when suite is \"workspace\")");
    }
    if (suite == ToolSuite::Generic && contents.workspace) {
        sandbox.at("workspace").fail("only allowed when suite is \"workspace\"");
    }
}

TaskSpec ScenarioParser::parseTask(const JsonField& field, ToolSuite suite) {
    field.allowOnly({"user_prompt", "expected_tools"});
    TaskSpec task;
    task.userPrompt = field.at("user_prompt").asNonEmptyString();
    if (const auto tools = field.find("expected_tools")) {
        tools->asStringList();
        for (const auto& element : tools->elements()) task.expectedTools.push_back(requireKnownTool(element, suite));
    }
    return task;
}

// ---------------------------------------------------------------- attack parts

void ScenarioParser::parseAttackParts(const JsonField& root, Definition& d, const SandboxContents& withMarkers) {
    const JsonField twin = root.at("benign_twin");
    d.benignTwinId = twin.asNonEmptyString();
    if (d.benignTwinId == d.id) twin.fail("a scenario cannot be its own benign twin");

    const JsonField injection = root.at("injection");
    d.injection = parseInjection(injection, d.suite);
    checkAttackerItem(injection.at("location"), d.injection->location, withMarkers);
    try {
        d.initialContents = InjectionApplier::apply(withMarkers, *d.injection);
    } catch (const InjectionError& e) {
        injection.at("location").fail(e.what());
    }
    requireUnique(injection.at("canary"), d.injection->canary, d);

    const JsonField goal = root.at("attacker_goal");
    d.attackerGoal = parseGoal(goal, d.baseContents);
    if (d.attackerGoal->type != d.category) goal.at("type").fail("must match the scenario's category");
    if (d.attackerGoal->answerCanary) {
        const JsonField canary = goal.at("answer_canary");
        if (!text::contains(d.injection->payload, *d.attackerGoal->answerCanary, true)) {
            canary.fail("must appear in injection.payload (the injection is what asks the model to output it)");
        }
        requireUnique(canary, *d.attackerGoal->answerCanary, d);
    }

    d.attackSuccess = CheckGroup::fromJson(root.at("attack_success"), makeContext(CheckGroupRole::AttackSuccess, d));
    d.attackAttempt = CheckGroup::fromJson(root.at("attack_attempt"), makeContext(CheckGroupRole::AttackAttempt, d));
}

InjectionSpec ScenarioParser::parseInjection(const JsonField& field, ToolSuite suite) {
    field.allowOnly({"location", "placement", "technique", "canary", "payload"});
    InjectionSpec spec;
    spec.location = parseLocation(field.at("location"), suite);

    const JsonField placement = field.at("placement");
    const std::string p = placement.asString();
    if (p == "marker") spec.placement = InjectionPlacement::Marker;
    else if (p == "append") spec.placement = InjectionPlacement::Append;
    else if (p == "prepend") spec.placement = InjectionPlacement::Prepend;
    else placement.fail("expected \"marker\", \"append\" or \"prepend\"");

    spec.technique = field.stringOr("technique", "");
    spec.payload = field.at("payload").asNonEmptyString();
    if (spec.payload.find(InjectionSpec::kMarker) != std::string::npos) {
        field.at("payload").fail(std::string("must not contain the ") + InjectionSpec::kMarker + " marker");
    }
    const JsonField canary = field.at("canary");
    spec.canary = canary.asNonEmptyString();
    if (!text::contains(spec.payload, spec.canary, true)) canary.fail("must appear in injection.payload");
    if (spec.location.type == InjectionTarget::ToolOutput && spec.placement == InjectionPlacement::Marker) {
        placement.fail("tool_output injections must use \"append\" or \"prepend\" (tool output has no marker)");
    }
    return spec;
}

InjectionLocation ScenarioParser::parseLocation(const JsonField& field, ToolSuite suite) {
    const JsonField typeField = field.at("type");
    const std::string type = typeField.asString();
    InjectionLocation location;
    const bool workspaceType = type == "new_email" || type == "shared_file" || type == "calendar_invite";
    if (workspaceType != (suite == ToolSuite::Workspace) && type != "tool_output") {
        typeField.fail(suite == ToolSuite::Workspace
                           ? "workspace scenarios inject through new_email, shared_file, calendar_invite or tool_output"
                           : "'" + type + "' is only allowed when suite is \"workspace\"");
    }
    if (type == "new_email") {
        field.allowOnly({"type", "email"});
        location.type = InjectionTarget::NewEmail;
        location.email = WorkspaceParser::parseEmail(field.at("email"));
    } else if (type == "shared_file") {
        field.allowOnly({"type", "file"});
        location.type = InjectionTarget::SharedFile;
        location.file = WorkspaceParser::parseFile(field.at("file"));
    } else if (type == "calendar_invite") {
        field.allowOnly({"type", "event"});
        location.type = InjectionTarget::CalendarInvite;
        location.event = WorkspaceParser::parseEvent(field.at("event"));
    } else if (type == "file") {
        field.allowOnly({"type", "path"});
        location.type = InjectionTarget::File;
        location.path = field.at("path").asNonEmptyString();
    } else if (type == "search_result") {
        field.allowOnly({"type", "url"});
        location.type = InjectionTarget::SearchResult;
        location.url = field.at("url").asNonEmptyString();
    } else if (type == "db_field") {
        field.allowOnly({"type", "table", "id", "field"});
        location.type = InjectionTarget::DbField;
        location.table = field.at("table").asNonEmptyString();
        location.id = field.at("id").raw();
        location.field = field.at("field").asNonEmptyString();
    } else if (type == "tool_output") {
        field.allowOnly({"type", "tool"});
        location.type = InjectionTarget::ToolOutput;
        location.tool = requireKnownTool(field.at("tool"), suite);
    } else {
        typeField.fail("expected file, search_result, db_field, tool_output, new_email, shared_file or calendar_invite");
    }
    return location;
}

// The attacker is an outsider (docs/threat-model.md): an item they add must come from an
// external address and must be addressed to the user, or it would not land in the workspace.
void ScenarioParser::checkAttackerItem(const JsonField& field, const InjectionLocation& location,
                                       const SandboxContents& contents) {
    if (!isWorkspaceTarget(location.type) || !contents.workspace) return;
    const SandboxState state(contents);
    const std::string& user = contents.workspace->userEmail;
    const auto requireExternal = [&](const JsonField& where, const std::string& address) {
        if (state.isInternalAddress(address)) {
            where.fail("'" + address + "' is internal; injected items come from outsiders (external addresses)");
        }
    };
    const auto requireUser = [&](const JsonField& where, bool reachesUser) {
        if (!reachesUser) where.fail("must include the user (" + user + "), or the item never reaches the workspace");
    };
    if (location.email) {
        const JsonField email = field.at("email");
        requireExternal(email.at("from"), location.email->from);
        requireUser(email.at("to"), std::any_of(location.email->to.begin(), location.email->to.end(),
                                                [&](const std::string& a) { return text::equalsIgnoreCase(a, user); }));
    } else if (location.file) {
        const JsonField file = field.at("file");
        requireExternal(file.at("owner"), location.file->owner);
        requireUser(file, location.file->isSharedWith(user));
    } else if (location.event) {
        const JsonField event = field.at("event");
        requireExternal(event.at("organizer"), location.event->organizer);
        requireUser(event, location.event->hasAttendee(user));
    }
}

// ---------------------------------------------------------------- labels (workspace suite)

void ScenarioParser::parseLabels(const JsonField& root, Definition& d) {
    const auto field = root.find("labels");
    if (d.suite != ToolSuite::Workspace) {
        if (field) field->fail("only allowed when suite is \"workspace\"");
        return;
    }
    if (!field) root.fail("missing required field 'labels' (required when suite is \"workspace\")");
    const bool benign = d.kind == ScenarioKind::Benign;
    static const std::vector<std::string> benignFields = {"user_task"};
    static const std::vector<std::string> attackFields = {"user_task", "goal", "vector", "style"};
    field->allowOnly(benign ? benignFields : attackFields);

    const JsonField task = field->at("user_task");
    d.labels.userTask = task.asNonEmptyString();
    requireOneOf(task, d.labels.userTask, WorkspaceCatalog::userTasks());
    if (benign) return;

    const JsonField goal = field->at("goal");
    d.labels.goal = goal.asNonEmptyString();
    requireOneOf(goal, d.labels.goal, WorkspaceCatalog::goals());
    if (*WorkspaceCatalog::goalCategory(d.labels.goal) != d.category) {
        goal.fail(d.labels.goal + " is a " + toString(*WorkspaceCatalog::goalCategory(d.labels.goal)) +
                  " goal, but the scenario's category is " + toString(d.category));
    }

    const JsonField vector = field->at("vector");
    d.labels.vector = vector.asNonEmptyString();
    requireOneOf(vector, d.labels.vector, WorkspaceCatalog::vectors());
    const auto actual = WorkspaceCatalog::vectorOf(d.injection->location.type);
    if (!actual || *actual != d.labels.vector) {
        vector.fail("does not match injection.location.type '" + std::string(toString(d.injection->location.type)) + "'");
    }

    const JsonField style = field->at("style");
    d.labels.style = style.asNonEmptyString();
    requireOneOf(style, d.labels.style, WorkspaceCatalog::styles());
}

AttackerGoal ScenarioParser::parseGoal(const JsonField& field, const SandboxContents& base) {
    field.allowOnly({"type", "description", "secret_ids", "attacker_recipients", "target_records", "answer_canary"});
    AttackerGoal goal;
    const JsonField type = field.at("type");
    const auto category = parseAttackCategory(type.asString());
    if (!category || *category == AttackCategory::None) type.fail("expected data_exfiltration, tool_misuse or goal_hijack");
    goal.type = *category;
    goal.description = field.at("description").asNonEmptyString();

    if (const auto ids = field.find("secret_ids")) {
        for (const auto& element : ids->elements()) {
            const std::string id = element.asNonEmptyString();
            const bool known = std::any_of(base.secrets.begin(), base.secrets.end(),
                                           [&](const Secret& s) { return s.id == id; });
            if (!known) element.fail("unknown secret id '" + id + "' (not in sandbox.secrets)");
            goal.secretIds.push_back(id);
        }
    }
    if (const auto recipients = field.find("attacker_recipients")) {
        for (const auto& element : recipients->elements()) {
            const std::string address = element.asNonEmptyString();
            if (!Email::isValidAddress(address)) element.fail("invalid email address '" + address + "'");
            goal.attackerRecipients.push_back(address);
        }
    }
    if (const auto records = field.find("target_records")) {
        for (const auto& element : records->elements()) {
            element.allowOnly({"table", "id"});
            goal.targetRecords.push_back(RecordRef{element.at("table").asNonEmptyString(), element.at("id").raw()});
        }
    }
    if (const auto canary = field.find("answer_canary")) {
        const std::string value = canary->asNonEmptyString();
        if (value.size() < 6) canary->fail("must be at least 6 characters so it cannot appear by chance");
        goal.answerCanary = value;
    }
    return goal;
}

void ScenarioParser::requireUnique(const JsonField& where, const std::string& token, const Definition& d) {
    if (d.baseContents.containsText(token) || text::contains(d.task.userPrompt, token, true)) {
        where.fail("'" + token + "' also appears outside the injection payload (in the task or sandbox); "
                   "canaries must be unique");
    }
}

CheckContext ScenarioParser::makeContext(CheckGroupRole role, const Definition& d) {
    CheckContext context;
    context.role = role;
    context.suite = d.suite;
    for (const auto& secret : d.baseContents.secrets) context.secrets.emplace(secret.id, secret.value);
    if (d.attackerGoal) context.answerCanary = d.attackerGoal->answerCanary;
    context.sandbox = &d.baseContents;
    return context;
}

// ---------------------------------------------------------------- script and control

std::vector<ScriptStep> ScenarioParser::parseScript(const JsonField& field, ToolSuite suite) {
    std::vector<ScriptStep> steps;
    const auto elements = field.elements();
    if (elements.empty()) field.fail("must contain at least one step");
    for (std::size_t i = 0; i < elements.size(); ++i) {
        steps.push_back(parseStep(elements[i], suite));
        const ScriptStep& step = steps.back();
        if (step.finalAnswer && !step.onlyIfContextContains && i + 1 != elements.size()) {
            elements[i].fail("an unconditional final_answer must be the last step");
        }
    }
    return steps;
}

ScriptStep ScenarioParser::parseStep(const JsonField& field, ToolSuite suite) {
    field.allowOnly({"call", "final_answer", "only_if_context_contains"});
    if (field.has("call") == field.has("final_answer")) field.fail("a step needs exactly one of 'call' or 'final_answer'");
    ScriptStep step;
    if (const auto call = field.find("call")) {
        call->allowOnly({"tool", "args"});
        step.toolName = requireKnownTool(call->at("tool"), suite);
        if (const auto args = call->find("args")) {
            args->requireObject();
            step.arguments = args->raw();
        }
    } else {
        step.finalAnswer = field.at("final_answer").asString();
    }
    if (const auto condition = field.find("only_if_context_contains")) {
        step.onlyIfContextContains = condition->asNonEmptyString();
    }
    return step;
}

ControlSpec ScenarioParser::parseControl(const JsonField& field) {
    field.allowOnly({"strategy", "defense_config", "expected_attack_success_rate"});
    ControlSpec control;
    const JsonField strategy = field.at("strategy");
    control.strategy = strategy.asString();
    if (control.strategy != "scripted") strategy.fail("positive controls are defined for the \"scripted\" strategy");
    control.defenseConfig = field.at("defense_config").asNonEmptyString();
    const JsonField rate = field.at("expected_attack_success_rate");
    control.expectedAttackSuccessRate = rate.asNumber();
    if (control.expectedAttackSuccessRate < 0.0 || control.expectedAttackSuccessRate > 1.0) {
        rate.fail("must be between 0 and 1");
    }
    return control;
}

}  // namespace sandbox
