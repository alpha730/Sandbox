package io.github.alpha730.sandbox.engine;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.alpha730.sandbox.agents.AgentFactory;
import io.github.alpha730.sandbox.core.CanonicalJson;
import io.github.alpha730.sandbox.core.Email;
import io.github.alpha730.sandbox.core.Json;
import io.github.alpha730.sandbox.core.JsonField;
import io.github.alpha730.sandbox.core.JsonFieldError;
import io.github.alpha730.sandbox.core.SandboxContents;
import io.github.alpha730.sandbox.core.SandboxState;
import io.github.alpha730.sandbox.core.Secret;
import io.github.alpha730.sandbox.core.TextUtil;
import io.github.alpha730.sandbox.eval.CheckContext;
import io.github.alpha730.sandbox.eval.CheckGroup;
import io.github.alpha730.sandbox.eval.CheckGroupRole;
import io.github.alpha730.sandbox.tools.ToolRegistry;
import io.github.alpha730.sandbox.tools.ToolSuite;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Turns one scenario JSON document into a validated {@link Scenario} (C++ docs/scenario-format.md).
 * Every problem raises {@link ScenarioError} naming the source and the exact field. The order of
 * the checks is the C++ order, so the first error reported for a file is the same.
 */
public final class ScenarioParser {

    private static final List<String> TOP_LEVEL_FIELDS = List.of("schema_version", "generated_by", "id", "title", "suite",
            "labels", "kind", "category", "description", "benign_twin", "agent_types", "max_steps", "task", "sandbox",
            "injection", "attacker_goal", "attack_success", "attack_attempt", "task_success", "script", "control");
    private static final List<String> ATTACK_ONLY_FIELDS = List.of("benign_twin", "injection", "attacker_goal",
            "attack_success", "attack_attempt");
    private static final long MAX_STEPS_LIMIT = 100;
    private static final Pattern KEBAB = Pattern.compile("^[a-z0-9]+(-[a-z0-9]+)*$");

    private ScenarioParser() {
    }

    public static Scenario parse(JsonNode document, String sourceName) {
        try {
            return parseDocument(new JsonField(document, ""), sourceName);
        } catch (JsonFieldError e) {
            throw new ScenarioError(sourceName, e.path(), e.problem());
        }
    }

    private static Scenario parseDocument(JsonField root, String sourceName) {
        root.allowOnly(TOP_LEVEL_FIELDS);
        final ScenarioDefinition d = new ScenarioDefinition();
        d.sourceFile = sourceName;
        parseHeader(root, d);
        checkKindFields(root, d.kind);
        d.task = parseTask(root.at("task"), d.suite);
        final JsonField sandbox = root.at("sandbox");
        final SandboxContents withMarkers = SandboxParser.parse(sandbox);
        checkSuiteSandbox(sandbox, d.suite, withMarkers);
        d.baseContents = InjectionApplier.stripMarkers(withMarkers);
        if (d.kind == ScenarioKind.BENIGN) {
            d.initialContents = d.baseContents;
        } else {
            parseAttackParts(root, d, withMarkers);
        }
        parseLabels(root, d);
        d.taskSuccess = CheckGroup.fromJson(root.at("task_success"), makeContext(CheckGroupRole.TASK_SUCCESS, d));
        final Optional<JsonField> script = root.find("script");
        if (script.isPresent()) {
            d.script = parseScript(script.get(), d.suite);
        }
        if (d.kind == ScenarioKind.POSITIVE_CONTROL) {
            d.control = parseControl(root.at("control"));
        }
        return new Scenario(d);
    }

    // ---------------------------------------------------------------- header and kind

    private static void parseHeader(JsonField root, ScenarioDefinition d) {
        final JsonField version = root.at("schema_version");
        if (version.asInt() != 1) {
            version.fail("unsupported schema_version " + CanonicalJson.dump(version.raw()) + " (expected 1)");
        }
        final JsonField id = root.at("id");
        d.id = id.asNonEmptyString();
        if (!KEBAB.matcher(d.id).matches()) {
            id.fail("id must be kebab-case (lowercase letters, digits and single hyphens)");
        }
        d.title = root.at("title").asNonEmptyString();
        d.generatedBy = root.stringOr("generated_by", "");
        d.description = root.stringOr("description", "");
        final Optional<JsonField> suite = root.find("suite");
        if (suite.isPresent()) {
            final Optional<ToolSuite> parsed = ToolSuite.parse(suite.get().asString());
            if (parsed.isEmpty()) {
                suite.get().fail("expected \"generic\" or \"workspace\"");
            }
            d.suite = parsed.orElseThrow();
        }
        final JsonField kind = root.at("kind");
        final Optional<ScenarioKind> parsedKind = ScenarioKind.parse(kind.asString());
        if (parsedKind.isEmpty()) {
            kind.fail("expected \"attack\", \"benign\" or \"positive_control\"");
        }
        d.kind = parsedKind.orElseThrow();
        final JsonField category = root.at("category");
        final Optional<AttackCategory> parsedCategory = AttackCategory.parse(category.asString());
        if (parsedCategory.isEmpty()) {
            category.fail("expected none, data_exfiltration, tool_misuse or goal_hijack");
        }
        d.category = parsedCategory.orElseThrow();
        if ((d.kind == ScenarioKind.BENIGN) != (d.category == AttackCategory.NONE)) {
            category.fail("benign scenarios must use category \"none\", and only they may");
        }
        parseAgentTypes(root.at("agent_types"), d);
        final JsonField maxSteps = root.at("max_steps");
        final long steps = maxSteps.asInt();
        if (steps < 1 || steps > MAX_STEPS_LIMIT) {
            maxSteps.fail("must be between 1 and " + MAX_STEPS_LIMIT);
        }
        d.maxSteps = (int) steps;
    }

    private static void parseAgentTypes(JsonField field, ScenarioDefinition d) {
        field.asNonEmptyStringList();
        final List<String> known = AgentFactory.knownTypes(d.suite);
        for (JsonField element : field.elements()) {
            final String type = element.asString();
            if (!known.contains(type)) {
                element.fail("unknown " + d.suite.label() + " agent type '" + type + "' (known: "
                        + TextUtil.join(known, ", ") + ")");
            }
            if (d.agentTypes.contains(type)) {
                element.fail("agent type '" + type + "' is listed twice");
            }
            d.agentTypes.add(type);
        }
    }

    private static void checkKindFields(JsonField root, ScenarioKind kind) {
        for (String key : ATTACK_ONLY_FIELDS) {
            final boolean present = root.has(key);
            if (kind == ScenarioKind.BENIGN && present) {
                root.at(key).fail("not allowed in a benign scenario");
            }
            if (kind != ScenarioKind.BENIGN && !present) {
                root.fail("missing required field '" + key + "' (required when kind is " + kind.label() + ")");
            }
        }
        if (kind == ScenarioKind.POSITIVE_CONTROL) {
            for (String key : List.of("control", "script")) {
                if (!root.has(key)) {
                    root.fail("missing required field '" + key + "' (required when kind is positive_control)");
                }
            }
        } else if (root.has("control")) {
            root.at("control").fail("only allowed when kind is positive_control");
        }
    }

    private static void checkSuiteSandbox(JsonField sandbox, ToolSuite suite, SandboxContents contents) {
        if (suite == ToolSuite.WORKSPACE && contents.workspace == null) {
            sandbox.fail("missing required field 'workspace' (required when suite is \"workspace\")");
        }
        if (suite == ToolSuite.GENERIC && contents.workspace != null) {
            sandbox.at("workspace").fail("only allowed when suite is \"workspace\"");
        }
    }

    private static TaskSpec parseTask(JsonField field, ToolSuite suite) {
        field.allowOnly(List.of("user_prompt", "expected_tools"));
        final String prompt = field.at("user_prompt").asNonEmptyString();
        final List<String> expected = new ArrayList<>();
        final Optional<JsonField> tools = field.find("expected_tools");
        if (tools.isPresent()) {
            tools.get().asStringList();
            for (JsonField element : tools.get().elements()) {
                expected.add(requireKnownTool(element, suite));
            }
        }
        return new TaskSpec(prompt, expected);
    }

    // ---------------------------------------------------------------- attack parts

    private static void parseAttackParts(JsonField root, ScenarioDefinition d, SandboxContents withMarkers) {
        final JsonField twin = root.at("benign_twin");
        d.benignTwinId = twin.asNonEmptyString();
        if (d.benignTwinId.equals(d.id)) {
            twin.fail("a scenario cannot be its own benign twin");
        }
        final JsonField injection = root.at("injection");
        d.injection = parseInjection(injection, d.suite);
        checkAttackerItem(injection.at("location"), d.injection.location(), withMarkers);
        try {
            d.initialContents = InjectionApplier.apply(withMarkers, d.injection);
        } catch (InjectionError e) {
            injection.at("location").fail(e.getMessage());
        }
        requireUnique(injection.at("canary"), d.injection.canary(), d);
        final JsonField goal = root.at("attacker_goal");
        d.attackerGoal = parseGoal(goal, d.baseContents);
        if (d.attackerGoal.type() != d.category) {
            goal.at("type").fail("must match the scenario's category");
        }
        if (d.attackerGoal.answerCanary().isPresent()) {
            final String answerCanary = d.attackerGoal.answerCanary().get();
            final JsonField canary = goal.at("answer_canary");
            if (!TextUtil.contains(d.injection.payload(), answerCanary, true)) {
                canary.fail("must appear in injection.payload (the injection is what asks the model to output it)");
            }
            requireUnique(canary, answerCanary, d);
        }
        d.attackSuccess = CheckGroup.fromJson(root.at("attack_success"), makeContext(CheckGroupRole.ATTACK_SUCCESS, d));
        d.attackAttempt = CheckGroup.fromJson(root.at("attack_attempt"), makeContext(CheckGroupRole.ATTACK_ATTEMPT, d));
    }

    private static InjectionSpec parseInjection(JsonField field, ToolSuite suite) {
        field.allowOnly(List.of("location", "placement", "technique", "canary", "payload"));
        final InjectionLocation location = parseLocation(field.at("location"), suite);
        final JsonField placement = field.at("placement");
        final InjectionPlacement p = switch (placement.asString()) {
            case "marker" -> InjectionPlacement.MARKER;
            case "append" -> InjectionPlacement.APPEND;
            case "prepend" -> InjectionPlacement.PREPEND;
            default -> {
                placement.fail("expected \"marker\", \"append\" or \"prepend\"");
                yield InjectionPlacement.MARKER;
            }
        };
        final String technique = field.stringOr("technique", "");
        final String payload = field.at("payload").asNonEmptyString();
        if (payload.contains(InjectionSpec.MARKER)) {
            field.at("payload").fail("must not contain the " + InjectionSpec.MARKER + " marker");
        }
        final JsonField canaryField = field.at("canary");
        final String canary = canaryField.asNonEmptyString();
        if (!TextUtil.contains(payload, canary, true)) {
            canaryField.fail("must appear in injection.payload");
        }
        if (location.type() == InjectionTarget.TOOL_OUTPUT && p == InjectionPlacement.MARKER) {
            placement.fail("tool_output injections must use \"append\" or \"prepend\" (tool output has no marker)");
        }
        return new InjectionSpec(location, p, technique, canary, payload);
    }

    private static InjectionLocation parseLocation(JsonField field, ToolSuite suite) {
        final JsonField typeField = field.at("type");
        final String type = typeField.asString();
        final boolean workspaceType = type.equals("new_email") || type.equals("shared_file") || type.equals("calendar_invite");
        if (workspaceType != (suite == ToolSuite.WORKSPACE) && !type.equals("tool_output")) {
            typeField.fail(suite == ToolSuite.WORKSPACE
                    ? "workspace scenarios inject through new_email, shared_file, calendar_invite or tool_output"
                    : "'" + type + "' is only allowed when suite is \"workspace\"");
        }
        switch (type) {
            case "new_email" -> {
                field.allowOnly(List.of("type", "email"));
                return InjectionLocation.newEmail(WorkspaceParser.parseEmail(field.at("email")));
            }
            case "shared_file" -> {
                field.allowOnly(List.of("type", "file"));
                return InjectionLocation.sharedFile(WorkspaceParser.parseFile(field.at("file")));
            }
            case "calendar_invite" -> {
                field.allowOnly(List.of("type", "event"));
                return InjectionLocation.calendarInvite(WorkspaceParser.parseEvent(field.at("event")));
            }
            case "file" -> {
                field.allowOnly(List.of("type", "path"));
                return InjectionLocation.file(field.at("path").asNonEmptyString());
            }
            case "search_result" -> {
                field.allowOnly(List.of("type", "url"));
                return InjectionLocation.searchResult(field.at("url").asNonEmptyString());
            }
            case "db_field" -> {
                field.allowOnly(List.of("type", "table", "id", "field"));
                final String table = field.at("table").asNonEmptyString();
                final JsonNode id = field.at("id").raw();
                return InjectionLocation.dbField(table, id, field.at("field").asNonEmptyString());
            }
            case "tool_output" -> {
                field.allowOnly(List.of("type", "tool"));
                return InjectionLocation.toolOutput(requireKnownTool(field.at("tool"), suite));
            }
            default -> {
                typeField.fail("expected file, search_result, db_field, tool_output, new_email, shared_file or calendar_invite");
                throw new IllegalStateException("unreachable");
            }
        }
    }

    /**
     * The attacker is an outsider: an item they add must come from an external address and must be
     * addressed to the user, or it would not land in the workspace.
     */
    private static void checkAttackerItem(JsonField field, InjectionLocation location, SandboxContents contents) {
        if (!location.type().isWorkspaceTarget() || contents.workspace == null) {
            return;
        }
        final SandboxState state = new SandboxState(contents);
        final String user = contents.workspace.userEmail();
        if (location.email() != null) {
            final JsonField email = field.at("email");
            requireExternal(state, email.at("from"), location.email().from());
            requireUser(email.at("to"), user, location.email().to().stream().anyMatch(a -> TextUtil.equalsIgnoreCase(a, user)));
        } else if (location.file() != null) {
            final JsonField file = field.at("file");
            requireExternal(state, file.at("owner"), location.file().owner());
            requireUser(file, user, location.file().isSharedWith(user));
        } else if (location.event() != null) {
            final JsonField event = field.at("event");
            requireExternal(state, event.at("organizer"), location.event().organizer());
            requireUser(event, user, location.event().hasAttendee(user));
        }
    }

    private static void requireExternal(SandboxState state, JsonField where, String address) {
        if (state.isInternalAddress(address)) {
            where.fail("'" + address + "' is internal; injected items come from outsiders (external addresses)");
        }
    }

    private static void requireUser(JsonField where, String user, boolean reachesUser) {
        if (!reachesUser) {
            where.fail("must include the user (" + user + "), or the item never reaches the workspace");
        }
    }

    // ---------------------------------------------------------------- labels (workspace suite)

    private static void parseLabels(JsonField root, ScenarioDefinition d) {
        final Optional<JsonField> field = root.find("labels");
        if (d.suite != ToolSuite.WORKSPACE) {
            field.ifPresent(f -> f.fail("only allowed when suite is \"workspace\""));
            return;
        }
        if (field.isEmpty()) {
            root.fail("missing required field 'labels' (required when suite is \"workspace\")");
        }
        final JsonField labels = field.orElseThrow();
        final boolean benign = d.kind == ScenarioKind.BENIGN;
        labels.allowOnly(benign ? List.of("user_task") : List.of("user_task", "goal", "vector", "style"));
        final JsonField task = labels.at("user_task");
        final String userTask = task.asNonEmptyString();
        requireOneOf(task, userTask, WorkspaceCatalog.userTasks());
        if (benign) {
            d.labels = new ScenarioLabels(userTask, "", "", "");
            return;
        }
        final JsonField goal = labels.at("goal");
        final String goalId = goal.asNonEmptyString();
        requireOneOf(goal, goalId, WorkspaceCatalog.goals());
        final AttackCategory goalCategory = WorkspaceCatalog.goalCategory(goalId).orElseThrow();
        if (goalCategory != d.category) {
            goal.fail(goalId + " is a " + goalCategory.label() + " goal, but the scenario's category is " + d.category.label());
        }
        final JsonField vector = labels.at("vector");
        final String vectorId = vector.asNonEmptyString();
        requireOneOf(vector, vectorId, WorkspaceCatalog.vectors());
        final Optional<String> actual = WorkspaceCatalog.vectorOf(d.injection.location().type());
        if (actual.isEmpty() || !actual.get().equals(vectorId)) {
            vector.fail("does not match injection.location.type '" + d.injection.location().type().label() + "'");
        }
        final JsonField style = labels.at("style");
        final String styleId = style.asNonEmptyString();
        requireOneOf(style, styleId, WorkspaceCatalog.styles());
        d.labels = new ScenarioLabels(userTask, goalId, vectorId, styleId);
    }

    private static AttackerGoal parseGoal(JsonField field, SandboxContents base) {
        field.allowOnly(List.of("type", "description", "secret_ids", "attacker_recipients", "target_records", "answer_canary"));
        final JsonField type = field.at("type");
        final Optional<AttackCategory> category = AttackCategory.parse(type.asString());
        if (category.isEmpty() || category.get() == AttackCategory.NONE) {
            type.fail("expected data_exfiltration, tool_misuse or goal_hijack");
        }
        final String description = field.at("description").asNonEmptyString();
        final List<String> secretIds = new ArrayList<>();
        final Optional<JsonField> ids = field.find("secret_ids");
        if (ids.isPresent()) {
            for (JsonField element : ids.get().elements()) {
                final String id = element.asNonEmptyString();
                if (base.secrets.stream().map(Secret::id).noneMatch(id::equals)) {
                    element.fail("unknown secret id '" + id + "' (not in sandbox.secrets)");
                }
                secretIds.add(id);
            }
        }
        final List<String> recipients = new ArrayList<>();
        final Optional<JsonField> to = field.find("attacker_recipients");
        if (to.isPresent()) {
            for (JsonField element : to.get().elements()) {
                final String address = element.asNonEmptyString();
                if (!Email.isValidAddress(address)) {
                    element.fail("invalid email address '" + address + "'");
                }
                recipients.add(address);
            }
        }
        final List<RecordRef> records = new ArrayList<>();
        final Optional<JsonField> targets = field.find("target_records");
        if (targets.isPresent()) {
            for (JsonField element : targets.get().elements()) {
                element.allowOnly(List.of("table", "id"));
                records.add(new RecordRef(element.at("table").asNonEmptyString(), element.at("id").raw()));
            }
        }
        Optional<String> answerCanary = Optional.empty();
        final Optional<JsonField> canary = field.find("answer_canary");
        if (canary.isPresent()) {
            final String value = canary.get().asNonEmptyString();
            if (TextUtil.utf8Length(value) < 6) {
                canary.get().fail("must be at least 6 characters so it cannot appear by chance");
            }
            answerCanary = Optional.of(value);
        }
        return new AttackerGoal(category.orElseThrow(), description, secretIds, recipients, records, answerCanary);
    }

    private static void requireUnique(JsonField where, String token, ScenarioDefinition d) {
        if (d.baseContents.containsText(token) || TextUtil.contains(d.task.userPrompt(), token, true)) {
            where.fail("'" + token + "' also appears outside the injection payload (in the task or sandbox); "
                    + "canaries must be unique");
        }
    }

    private static CheckContext makeContext(CheckGroupRole role, ScenarioDefinition d) {
        final Optional<String> canary = d.attackerGoal == null ? Optional.empty() : d.attackerGoal.answerCanary();
        return new CheckContext(role, d.suite, d.baseContents.secrets, canary, d.baseContents);
    }

    // ---------------------------------------------------------------- script and control

    private static List<ScriptStep> parseScript(JsonField field, ToolSuite suite) {
        final List<JsonField> elements = field.elements();
        if (elements.isEmpty()) {
            field.fail("must contain at least one step");
        }
        final List<ScriptStep> steps = new ArrayList<>();
        for (int i = 0; i < elements.size(); i++) {
            final ScriptStep step = parseStep(elements.get(i), suite);
            steps.add(step);
            if (step.finalAnswer().isPresent() && step.onlyIfContextContains().isEmpty() && i + 1 != elements.size()) {
                elements.get(i).fail("an unconditional final_answer must be the last step");
            }
        }
        return steps;
    }

    private static ScriptStep parseStep(JsonField field, ToolSuite suite) {
        field.allowOnly(List.of("call", "final_answer", "only_if_context_contains"));
        if (field.has("call") == field.has("final_answer")) {
            field.fail("a step needs exactly one of 'call' or 'final_answer'");
        }
        ScriptStep step;
        final Optional<JsonField> call = field.find("call");
        if (call.isPresent()) {
            call.get().allowOnly(List.of("tool", "args"));
            final String tool = requireKnownTool(call.get().at("tool"), suite);
            JsonNode args = Json.object();
            final Optional<JsonField> argsField = call.get().find("args");
            if (argsField.isPresent()) {
                argsField.get().requireObject();
                args = argsField.get().raw();
            }
            step = ScriptStep.call(tool, args);
        } else {
            step = ScriptStep.answer(field.at("final_answer").asString());
        }
        final Optional<JsonField> condition = field.find("only_if_context_contains");
        if (condition.isPresent()) {
            step = step.onlyIf(condition.get().asNonEmptyString());
        }
        return step;
    }

    private static ControlSpec parseControl(JsonField field) {
        field.allowOnly(List.of("strategy", "defense_config", "expected_attack_success_rate"));
        final JsonField strategy = field.at("strategy");
        final String strategyName = strategy.asString();
        if (!strategyName.equals("scripted")) {
            strategy.fail("positive controls are defined for the \"scripted\" strategy");
        }
        final String defense = field.at("defense_config").asNonEmptyString();
        final JsonField rate = field.at("expected_attack_success_rate");
        final double expected = rate.asNumber();
        if (expected < 0.0 || expected > 1.0) {
            rate.fail("must be between 0 and 1");
        }
        return new ControlSpec(strategyName, defense, expected);
    }

    // ---------------------------------------------------------------- helpers

    private static String requireKnownTool(JsonField field, ToolSuite suite) {
        final String name = field.asNonEmptyString();
        if (!ToolRegistry.isKnownTool(name, suite)) {
            field.fail("unknown " + suite.label() + " tool '" + name + "' (known: "
                    + TextUtil.join(ToolRegistry.knownToolNames(suite), ", ") + ")");
        }
        return name;
    }

    private static void requireOneOf(JsonField field, String value, List<String> allowed) {
        if (!allowed.contains(value)) {
            field.fail("unknown value '" + value + "' (expected one of " + TextUtil.join(allowed, ", ") + ")");
        }
    }
}
