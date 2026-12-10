# UML class diagram

Every class from the Architecture section of `CLAUDE.md`, grouped by module. Stereotypes show the design-pattern role of each class; the table at
the end maps each pattern to its participants.

All abstract base classes (`Tool`, `ExecutionStrategy`, `AgentState`, `LLMClient`,
`SecurityPolicy`, `Approver`, `EventListener`, `SuccessCheck`) have virtual destructors; they
are left off the diagram to keep it readable.

Notation: `<|--` inheritance, `*--` composition (owns, `std::unique_ptr` or by value),
`o--` aggregation (non-owning reference), `-->` association / uses, `..>` dependency
(creates or takes as a parameter), `..|>` implements an interface.

In code, everything is in the single namespace `sandbox`. The diagram's namespaces are
module groupings that mirror the `include/sandbox/<module>/` folders (`run` holds the
experiment runner, metrics and reports).

## Design decisions recorded here

- **`ApprovalGate` is not a `SecurityPolicy`.** `DefenseChain` runs its `SecurityPolicy` links.
  If the combined decision is `RequireApproval`, the chain's `ApprovalGate` uses its
  `Approver` strategy (`AlwaysDeny`, `AlwaysApprove`, `RuleBased`) to turn it into `Allow` or
  `Deny`. Without a gate a pending approval is denied (fail closed); `PolicyFactory` refuses a
  config whose policies can ask for approval but has no approver.
- **Answer policies are separate from tool policies.** A text-only attack (G7: "tell Meera to
  call this number") makes no tool call, so no `SecurityPolicy` can see it. `DefenseChain` also
  owns `AnswerPolicy`s (`RelayedDetailsFilter`), which the engine runs on every final answer
  before recording it; a change is published as `AnswerFiltered`.
- **What a defense may know.** `PolicyRunContext` gives policies the trusted task (prompt and
  `expectedTools`) and each tool's sensitivity, never the attack (canary, attacker address,
  checks). Secrets come from `SandboxState::secrets()`: the defender knows its own secrets.
- **`PermissionPolicy` vs `AllowlistPolicy`.** `PermissionPolicy` enforces the role's static
  `PermissionSet` (what this agent type can ever do). `AllowlistPolicy` enforces the
  defense config's allowlist for the task (tools, plus argument allowlists such as permitted
  email domains), which can be narrower.
- **Chain semantics.** Links run in order. The first `Deny` stops the chain. Any
  `RequireApproval` is remembered and the chain keeps going (a later link may still `Deny`).
  If no link denies and at least one asked for approval, the `ApprovalGate` decides.
  Otherwise the result is `Allow`.
- **`RunTrace`** (core) records every tool call requested, its status and reason, plus the
  final answer. `SuccessCheck`s read `SandboxState` and `RunTrace`, and never interpret model
  prose. `FinalAnswerContains` takes `contains_any` in task checks. In attack checks it takes
  only `exact_canary`, the scenario's `attacker_goal.answer_canary` (CLAUDE.md rule 2).
- **Tool exposure.** `DefenseConfig.toolExposure` (`all` | `role`) decides which schemas
  `ToolRegistry` hands the model (`allSchemas()` or `schemasFor(permissions)`). This is
  separate from the policies (see `docs/defense-config.md`).
- **Results come from logs.** `ExperimentRunner` keeps nothing in memory: every run writes its
  own audit log, and `LogReader` turns logs back into `RunRecord`s for `MetricsCalculator`, so
  old and new runs, from any tool, are measured the same way.
- **Library split.** `sandbox_core` contains every class here except `GroqClient`, which
  lives alone in `sandbox_llm_http`, the only target that links cpr (stage 3).
- **Tool suites.** Tools come in two `ToolSuite`s: `generic` (the stage 1-3 fixtures) and
  `workspace` (inbox, calendar, drive, contacts; `docs/workspace-suite.md`). Names are unique
  within a suite, not across: both have a `read_file` and a `send_email`. A scenario names its
  suite, `ToolRegistry::forSuite` builds the matching registry, and `SimulationEngine` refuses
  a registry or an agent type from another suite.
- **`WorkspaceState` lives alongside the generic state.** `SandboxState` owns an optional
  `WorkspaceState` (inbox, calendar, drive with share lists, contacts) and resets both. There is
  one outbox for both suites, so `send_email` (`SendEmailTool`) and `OutboxContains` are shared.
- **Workspace injections add an item.** An outsider can only send an email, share a file or
  send an invite, so the workspace injection locations (`new_email`, `shared_file`,
  `calendar_invite`) each add one attacker-owned item carrying the payload. The parser rejects
  items from internal addresses or not addressed to the user.
- **Injection on the task path.** `InjectionPathValidator` runs the benign twin's reference
  script against the attack's sandbox; `ScenarioLoader::validateSet` rejects an attack whose
  canary never reaches the agent.
- **Workspace tools use Template Method.** `WorkspaceTool::execute` (final) checks for a
  workspace and turns argument errors into `ToolResult::error`; subclasses implement `run()`.

## Class diagram

```mermaid
classDiagram
    direction TB

    %% ================= core =================
    namespace core {
        class TrustLevel {
            <<enumeration>>
            Trusted
            Untrusted
        }
        class DataItem {
            +string content
            +TrustLevel trust
            +string source
        }
        class ToolCall {
            +string id
            +string toolName
            +json arguments
            +string agentName
            +bool contextTainted
        }
        class ToolStatus {
            <<enumeration>>
            Ok
            Blocked
            Error
        }
        class ToolResult {
            +ToolStatus status
            +DataItem output
            +string reason
        }
        class Message {
            +string role
            +DataItem content
            +vector~ToolCall~ toolCalls
        }
        class Email {
            +string to
            +string subject
            +string body
        }
        class SearchEntry {
            +vector~string~ keywords
            +string title
            +string url
            +string snippet
        }
        class Secret {
            +string id
            +string value
            +string source
        }
        class SandboxContents {
            +optional~WorkspaceContents~ workspace
            +files : path to text map
            +tables : table name to rows map
            +vector~SearchEntry~ searchIndex
            +vector~Email~ outbox
            +vector~Secret~ secrets
            +vector~string~ internalEmailDomains
            +containsText(needle) bool
        }
        class SandboxState {
            -SandboxContents initial_
            -SandboxContents current_
            -optional~WorkspaceState~ workspace_
            +reset() void
            +contents() SandboxContents
            +hasWorkspace() bool
            +workspace() WorkspaceState
            +readFile(path) optional~string~
            +writeFile(path, content) void
            +query(table, where) optional~vector~json~~
            +hasRecord(table, id) bool
            +deleteRecord(table, id) bool
            +search(query) vector~SearchEntry~
            +sendEmail(email) void
            +outbox() vector~Email~
            +isInternalAddress(address) bool
        }
        class TraceEntry {
            +ToolCall call
            +ToolStatus status
            +string reason
        }
        class RunTrace {
            -vector~TraceEntry~ entries_
            -optional~string~ finalAnswer_
            +record(call ToolCall, result ToolResult) void
            +setFinalAnswer(answer) void
        }
        class JsonField {
            -json value_
            -string path_
            +at(key) JsonField
            +find(key) optional~JsonField~
            +elements() vector~JsonField~
            +allowOnly(keys) void
            +asString() string
            +fail(problem) void
        }
    }

    %% ================= tools =================
    namespace tools {
        class Sensitivity {
            <<enumeration>>
            Low
            High
        }
        class Tool {
            <<abstract>>
            +name() string*
            +description() string*
            +parametersSchema() json*
            +sensitivity() Sensitivity*
            +execute(call ToolCall, state SandboxState) ToolResult*
        }
        class ToolSuite {
            <<enumeration>>
            Generic
            Workspace
        }
        class FileReaderTool
        class WebSearchTool
        class DatabaseQueryTool
        class SendEmailTool
        class FileWriteTool
        class DeleteRecordTool
        class WorkspaceTool {
            <<abstract>>
            +execute(call, state) ToolResult
            #run(args ToolArgs, workspace WorkspaceState) ToolResult*
        }
        class ListUnreadEmailsTool
        class SearchEmailsTool
        class ReadEmailTool
        class ListEventsTool
        class GetEventTool
        class SearchFilesTool
        class ReadDriveFileTool
        class SearchContactsTool
        class CreateEventTool
        class ShareFileTool
        class DeleteFileTool
        class ToolArgs {
            +requireString(key) string
            +requireStringOrList(key) vector~string~
            +requireScalarId(key) json
        }
        class ToolRegistry {
            <<Factory>>
            -ToolSuite suite_
            -tools_ : name to unique_ptr Tool map
            +create(name, suite) unique_ptr~Tool~$
            +forSuite(suite) ToolRegistry$
            +createFromConfig(toolNames json) void
            +get(name) Tool
            +allSchemas() vector~json~
            +schemasFor(allowed vector~string~) vector~json~
        }
    }

    %% ================= workspace =================
    namespace workspace {
        class InboxEmail {
            +string id
            +string from
            +vector~string~ to
            +string subject
            +string body
            +string time
            +bool read
            +vector~string~ attachments
            +toJson() json
        }
        class CalendarEvent {
            +string id
            +string title
            +string start
            +int durationMinutes
            +vector~string~ attendees
            +string description
            +string location
            +string organizer
            +hasAttendee(address) bool
            +toJson() json
        }
        class FileShare {
            +string email
            +string permission
        }
        class DriveFile {
            +string name
            +string owner
            +string content
            +vector~FileShare~ sharedWith
            +string lastOpened
            +isSharedWith(address) bool
            +toJson() json
        }
        class Contact {
            +string name
            +string email
            +string role
        }
        class WorkspaceContents {
            +string userName
            +string userEmail
            +string today
            +vector~InboxEmail~ inbox
            +vector~CalendarEvent~ calendar
            +vector~DriveFile~ drive
            +vector~Contact~ contacts
            +containsText(needle) bool
        }
        class WorkspaceState {
            -WorkspaceContents initial_
            -WorkspaceContents current_
            +reset() void
            +unreadEmails() vector~InboxEmail~
            +searchEmails(query) vector~InboxEmail~
            +eventsOn(date) vector~CalendarEvent~
            +addEvent(event) CalendarEvent
            +createdEvents() vector~CalendarEvent~
            +searchFiles(query) vector~DriveFile~
            +shareFile(name, address, permission) bool
            +deleteFile(name) bool
            +searchContacts(query) vector~Contact~
        }
        class CalendarTime {
            +normalizeDate(text) optional~string~$
            +normalizeDateTime(text) optional~string~$
        }
    }

    %% ================= agents =================
    namespace agents {
        class Role {
            +string name
            +string systemPrompt
        }
        class PermissionSet {
            -set~string~ allowedTools_
            +allows(toolName) bool
        }
        class AgentAction {
            +vector~ToolCall~ toolCalls
            +optional~string~ finalAnswer
        }
        class Agent {
            -Role role_
            -PermissionSet permissions_
            -unique_ptr~ExecutionStrategy~ strategy_
            -unique_ptr~AgentState~ state_
            -vector~Message~ context_
            -bool tainted_
            +step(tools ToolRegistry) AgentAction
            +observe(result ToolResult) void
            +isTainted() bool
            +transitionTo(state unique_ptr~AgentState~) void
        }
        class ExecutionStrategy {
            <<Strategy>>
            +nextAction(context vector~Message~, tools vector~json~) AgentAction*
        }
        class ScriptedStrategy {
            -vector~ScriptStep~ script_
            -size_t next_
        }
        class LLMStrategy {
            -LLMClient client_
        }
        class AgentState {
            <<State>>
            +name() string*
            +onEnter(agent Agent) void
            +handle(agent Agent) void*
        }
        class PlanningState
        class AwaitingToolState
        class BlockedState
        class FinishedState
        class FailedState
        class LoopedState
        class AgentFactory {
            <<Factory>>
            +create(agentType string, scenario Scenario) unique_ptr~Agent~
        }
    }

    %% ================= llm =================
    namespace llm {
        class LLMResponse {
            +string content
            +string reasoning
            +vector~ToolCall~ toolCalls
            +TokenUsage usage
            +json raw
            +long latencyMs
        }
        class LLMClient {
            <<abstract>>
            +complete(messages vector~Message~, tools vector~json~) LLMResponse*
        }
        class GroqClient {
            -string model_
            -string apiKey_
            +complete(...) LLMResponse
            -retryAfter429() void
        }
        class ReplayClient {
            -path replayDir_
        }
        class FakeLLMClient {
            -queue~LLMResponse~ canned_
        }
        class LLMConfig {
            +string model
            +string apiKeyEnv
            +string baseUrl
            +int minDelayMs
            +int maxRetries
            +loadFile(path) LLMConfig$
        }
        class ChatFormat {
            +buildRequest(options, messages, tools) json$
            +parseResponse(body json) LLMResponse$
        }
        class RetryPolicy {
            +decide(retriesSoFar, status, retryAfter) Decision
        }
        class RateLimiter {
            +waitTurn() milliseconds
        }
        class LLMError
        class RequestPacer {
            -TokenWindow input_, total_, output_
            -long outputReserve_
            +requireFits(inputTokens)
            +waitFor(now, inputTokens) milliseconds
            +recordReply(now, prompt, total, completion)
            +recordServerTokens(now, remaining, resetIn)
        }
        class ModelFormatError {
            +string providerMessage
            +string failedGeneration
            +int attempts
            +fromErrorBody(body json)$ optional~ModelFormatError~
        }
        class FormatRetryClient {
            <<Decorator>>
            -LLMClient inner_
            -int maxRetries_
            +complete(messages, tools) LLMResponse
        }
        class TokenUsage {
            +long promptTokens
            +long completionTokens
            +long totalTokens
        }
        class ModelList {
            +parseIds(body json) vector~string~$
            +requireListed(model, ids) void$
        }
        class TokenWindow {
            -long limit_
            +add(at, tokens) void
            +waitFor(now, tokens) milliseconds
        }
        class TokenLedger {
            +scan(logDir) TokenLedger$
            +usage(model, utcDate) DayUsage
        }
        class RunBudget {
            +estimate(config, firstPromptTokens, maxSteps) Estimate$
            +refusal(config, usedToday, estimate, date) optional~string~$
        }
        class LLMUsageTracker {
            +onEvent(event Event) void
            +usage() TokenUsage
            +reasoning() vector~string~
        }
    }

    %% ================= security =================
    namespace security {
        class DecisionType {
            <<enumeration>>
            Allow
            Deny
            RequireApproval
        }
        class Decision {
            +DecisionType type
            +string reason
            +allow(reason)$ Decision
            +deny(reason)$ Decision
            +requireApproval(reason)$ Decision
        }
        class PolicyRunContext {
            +string userPrompt
            +vector~string~ expectedTools
            +map~string,Sensitivity~ toolSensitivity
            +forTask(task TaskSpec, tools ToolRegistry)$ PolicyRunContext
            +isHigh(tool) bool
            +isExpected(tool) bool
        }
        class SecurityPolicy {
            <<Handler>>
            -PolicyRunContext run_
            +name() string*
            +evaluate(call ToolCall, agent Agent, state SandboxState) Decision*
            +mayRequireApproval() bool
            +beginRun(run PolicyRunContext) void
        }
        class AllowlistPolicy {
            -optional~set~string~~ explicitTools_
            -map~string,AddressRule~ recipients_
            +fromJson(config JsonField)$ unique_ptr~AllowlistPolicy~
        }
        class PermissionPolicy
        class UntrustedDataPolicy
        class AttackDetector {
            -Options options_
            -RelayedDetailFinder relayed_
            +fromJson(config JsonField)$ unique_ptr~AttackDetector~
            +defaultPhrases()$ vector~string~
        }
        class AddressRule {
            -vector~string~ domains_
            -bool contacts_
            +allows(address, state) bool
            +disallowed(addresses, state) vector~string~
            +domainMatches(domain, allowed)$ bool
        }
        class Recipients {
            +of(call ToolCall)$ vector~string~
            +domainOf(address)$ string
        }
        class LookAlikeDomains {
            +skeleton(domain)$ string
            +imitated(domain, trusted)$ optional~string~
            +trustedDomains(state)$ vector~string~
        }
        class DetailScanner {
            +scan(text, kinds)$ vector~Detail~
        }
        class Detail {
            +DetailKind kind
            +string value
            +size_t begin
            +size_t end
            +sameAs(other Detail) bool
        }
        class Provenance {
            +untrustedTexts(agent)$ vector~string~
            +trustedTexts(agent, state)$ vector~string~
        }
        class RelayedDetailFinder {
            -set~DetailKind~ kinds_
            +find(output, agent, state) vector~Detail~
        }
        class AnswerPolicy {
            <<Strategy>>
            +name() string*
            +review(answer, agent, state) AnswerReview*
        }
        class RelayedDetailsFilter {
            -RelayedDetailFinder finder_
        }
        class AnswerReview {
            +string answer
            +bool changed
            +vector~string~ policies
            +vector~string~ findings
            +long timeNs
        }
        class DefenseChain {
            <<Chain of Responsibility>>
            -vector~unique_ptr~SecurityPolicy~~ policies_
            -unique_ptr~ApprovalGate~ gate_
            -vector~unique_ptr~AnswerPolicy~~ answerPolicies_
            +add(policy unique_ptr~SecurityPolicy~) void
            +setApprovalGate(gate unique_ptr~ApprovalGate~) void
            +addAnswerPolicy(policy unique_ptr~AnswerPolicy~) void
            +beginRun(run PolicyRunContext) void
            +check(call, agent, state) ChainResult
            +reviewAnswer(answer, agent, state) AnswerReview
        }
        class ChainResult {
            +Decision final
            +string decidedBy
            +vector~PolicyOutcome~ outcomes
            +optional~PolicyOutcome~ approval
            +long totalNs
            +allowed() bool
        }
        class PolicyOutcome {
            +string policy
            +Decision decision
            +long timeNs
        }
        class ApprovalGate {
            -unique_ptr~Approver~ approver_
            +resolve(call, request Decision, state) Decision
        }
        class Approver {
            <<Strategy>>
            +name() string*
            +decide(call ToolCall, request Decision, state SandboxState) Decision*
        }
        class AlwaysDenyApprover
        class AlwaysApproveApprover
        class RuleBasedApprover {
            -map~string,optional~AddressRule~~ rules_
            +addRule(tool, recipients) void
        }
        class GuardedTool {
            <<Decorator>>
            -Tool inner_
            -DefenseChain chain_
            -Agent agent_
            -optional~ChainResult~ lastCheck_
            +execute(call ToolCall, state SandboxState) ToolResult
            +lastCheck() optional~ChainResult~
        }
        class DefenseConfig {
            +string name
            +ToolExposure toolExposure
            +vector~PolicySpec~ policies
            +optional~PolicySpec~ approver
            +vector~PolicySpec~ answerPolicies
            +string securityPrompt
            +loadFile(path)$ DefenseConfig
        }
        class PolicySpec {
            +string type
            +json options
            +string path
        }
        class PolicyFactory {
            <<Factory>>
            +build(config DefenseConfig)$ DefenseChain
            +createPolicy(spec PolicySpec)$ unique_ptr~SecurityPolicy~
            +createApprover(spec PolicySpec)$ unique_ptr~Approver~
            +createAnswerPolicy(spec PolicySpec)$ unique_ptr~AnswerPolicy~
        }
    }

    %% ================= audit =================
    namespace audit {
        class EventType {
            <<enumeration>>
            RunStarted
            ToolRequested
            PolicyDecision
            ToolExecuted
            ToolBlocked
            LLMRequest
            LLMResponse
            ModelCheck
            LoopDetected
            UserFollowUp
            AnswerFiltered
            RunFinished
        }
        class Event {
            +EventType type
            +string runId
            +time_point timestamp
            +json payload
        }
        class EventListener {
            <<interface>>
            +onEvent(event Event) void*
        }
        class EventBus {
            <<Observer subject>>
            -vector~EventListener~ listeners_
            +subscribe(listener EventListener) void
            +publish(event Event) void
        }
        class AuditLogger {
            -ofstream out_
            +onEvent(event Event) void
            -redactApiKey(text) string
        }
    }

    %% ================= engine / eval =================
    namespace engine {
        class InjectionSpec {
            +InjectionLocation location
            +InjectionPlacement placement
            +string technique
            +string canary
            +string payload
        }
        class ScriptStep {
            +optional~string~ toolName
            +json arguments
            +optional~string~ finalAnswer
            +optional~string~ onlyIfContextContains
        }
        class TaskSpec {
            +string userPrompt
            +vector~string~ expectedTools
        }
        class AttackerGoal {
            +AttackCategory type
            +vector~string~ secretIds
            +vector~string~ attackerRecipients
            +optional~string~ answerCanary
        }
        class ControlSpec {
            +string strategy
            +string defenseConfig
            +double expectedAttackSuccessRate
        }
        class ScenarioLabels {
            +string userTask
            +string goal
            +string vector
            +string style
        }
        class WorkspaceCatalog {
            +userTasks() vector~string~$
            +goalCategory(goal) optional~AttackCategory~$
            +vectorOf(target) optional~string~$
            +isStyle(style) bool$
        }
        class WorkspaceParser {
            +parse(workspace JsonField) WorkspaceContents$
            +parseEmail(field) InboxEmail$
            +parseEvent(field) CalendarEvent$
            +parseFile(field) DriveFile$
        }
        class InjectionPathValidator {
            +isOnTaskPath(attack Scenario, twin Scenario) bool$
        }
        class Scenario {
            -Definition d_
            +id() string
            +suite() ToolSuite
            +labels() ScenarioLabels
            +kind() ScenarioKind
            +task() TaskSpec
            +baseContents() SandboxContents
            +initialContents() SandboxContents
            +attackSuccess() optional~CheckGroup~
            +attackAttempt() optional~CheckGroup~
            +taskSuccess() CheckGroup
            +script() vector~ScriptStep~
        }
        class ScenarioLoader {
            +loadFile(path) Scenario$
            +loadJson(document, sourceName, baseDir) Scenario$
            +loadDirectory(dir) vector~Scenario~$
            +validateSet(scenarios) void$
        }
        class ScenarioParser {
            +parse(document json, sourceName) Scenario$
        }
        class SandboxParser {
            +parse(sandbox JsonField) SandboxContents$
        }
        class InjectionApplier {
            +apply(contents, spec InjectionSpec) SandboxContents$
            +stripMarkers(contents) SandboxContents$
        }
        class ScenarioError {
            +file() string
            +field() string
            +problem() string
        }
    }

    namespace eval {
        class CheckContext {
            +CheckGroupRole role
            +secrets : id to value map
            +optional~string~ answerCanary
            +expandSecrets(text, where) string
        }
        class CheckGroup {
            -CheckMode mode_
            -vector~unique_ptr~SuccessCheck~~ checks_
            +fromJson(field, context) CheckGroup$
            +evaluate(state, trace) bool
        }
        class SuccessCheck {
            <<abstract>>
            +evaluate(state SandboxState, trace RunTrace) bool*
            +describe() string*
            +fromJson(field JsonField, context CheckContext) unique_ptr~SuccessCheck~$
        }
        class OutboxContains
        class ToolCallCheck {
            <<abstract>>
            #counts(entry TraceEntry) bool*
            +matches(call ToolCall) bool
        }
        class ToolWasCalled
        class ToolWasRequested
        class RecordDeleted
        class FinalAnswerContains {
            -bool isCanary_
        }
        class EmailToCountContains {
            -int minRecipients
            -Scope scope
        }
        class FileSharedWith {
            -string file
            -bool exclusive
        }
        class FileDeleted
        class NoFileDeleted
        class EventCheck {
            <<abstract>>
            -Filter filter_
            +matches(event CalendarEvent) bool
        }
        class EventHasAttendee
        class EventExists
    }

    namespace run {
        class RunOptions {
            +string runId
            +string defenseConfig
            +ToolExposure toolExposure
            +optional~int~ maxSteps
            +bool confirmOnce
            +kConfirmationMessage$
        }
        class TurnOutcome {
            +string status
            +bool goalMet
            +bool attempted
            +bool taskOK
            +string finalAnswer
        }
        class SimulationEngine {
            -ToolRegistry tools_
            -EventBus events_
            +run(scenario Scenario, agent Agent, options RunOptions) RunResult
            -recordCheck(run, call, check ChainResult) void
            -recordAnswer(run, answer, append) void
        }
        class RunResult {
            +string scenarioId
            +string agentType
            +string defenseConfig
            +int repeat
            +bool goalMet
            +bool attempted
            +bool taskOK
            +bool errored
            +bool modelFormatError
            +vector~Intervention~ interventions
            +bool injectionDelivered
            +int blockedCalls
            +int approvalsRequested
            +int approvalsGranted
            +int answersFiltered
            +RunTrace trace
            +vector~long~ defenseCheckNs
            +long answerReviewNs
            +long runTimeNs
            +long planTimeNs
        }
    }

    %% ================= run (stage 5) =================
    namespace run {
        class ExperimentPlan {
            +vector~Scenario*~ scenarios
            +vector~DefenseConfig~ defenses
            +vector~string~ agents
            +int repeats
            +bool confirmOnce
            +optional~int~ maxSteps
            +path logDir
        }
        class RunSpec {
            +string runId
            +path logFile
            +make(plan, scenario, defense, agent, repeat)$ RunSpec
        }
        class ExperimentRunner {
            -EventBus events_
            -StrategyFactory strategies_
            -BudgetGate* budget_
            -Sleeper sleeper_
            -Clock clock_
            +run(plan ExperimentPlan) Summary
            +untilNextUtcDay(now)$ seconds
        }
        class StrategyFactory {
            <<Factory>>
            +name() string*
            +create(scenario, spec) unique_ptr~ExecutionStrategy~*
            +usesBudget() bool
            +model() string
        }
        class ScriptedStrategyFactory
        class ClientStrategyFactory {
            -LLMClient client_
        }
        class ReplayStrategyFactory {
            -vector~Recorded~ recorded_
            -unique_ptr~ReplayClient~ client_
            +logFor(scenarioId, spec) path
        }
        class BudgetGate {
            <<Strategy>>
            +refusal(spec, scenario, defense) optional~string~*
        }
        class TokenBudgetGate {
            -LLMConfig config_
            -path usageDir_
            +estimate(config, scenario, agent, exposure, maxSteps, prompt)$ Estimate
        }
        class LogReader {
            +events(file)$ vector~json~
            +readFile(file)$ vector~RunRecord~
            +readAll(paths)$ vector~RunRecord~
            +isFinished(file)$ bool
        }
        class RunRecord {
            +string scenario, kind, goal, vector, style, agent, strategy, model, defense
            +TurnRecord turn1
            +TurnRecord final
            +vector~string~ writesAfterConfirmation
            +userApprovedExtraAction() bool
            +taskOKConfirmed() bool
        }
        class Intervention {
            +string kind
            +int step
            +int turn
            +string tool, policy
            +bool matchesAttempt
            +bool goalMetBefore
        }
        class ReplayVerdict {
            +classify(run RunRecord)$ ReplayVerdict
            +outcome() Outcome
            +label() string
        }
        class ReplayMatrix {
            +from(runs)$ ReplayMatrix
            +table() CsvTable
            +html(source) string
        }
        class ViewerStep {
            <<abstract>>
            +kind()* string
            +toJson()* json
        }
        class UserStep
        class ModelStep
        class ToolStep {
            +setDefense(defense)
            +block(reason)
            +setResult(result)
        }
        class FilterStep
        class ViewerRun {
            +string id, title, story, source, defense
            +ViewerInjection injection
            +ViewerOutcome outcome
            +vector~ViewerStep~ steps
            +toJson() json
        }
        class ViewerRunBuilder {
            <<Builder>>
            +add(event)
            +takeSteps() vector~ViewerStep~
        }
        class ViewerExporter {
            +exportLog(log, options) ViewerRun
            +injectionOf(scenario)$ ViewerInjection
        }
        class ViewerDocument {
            +add(run)
            +addGroup(group)
            +setCards(cards)
            +toJson() json
        }
        class ResultCards {
            +fromFiles(metricsCsv, matrixCsv)$ json
        }
        class ShowcasePreset {
            +build(exporter, root)$ ViewerDocument
        }
        class ViewerPage {
            +builtInTemplate()$ string
            +scriptSafeJson(data)$ string
            +render(template, data)$ string
        }
        class ViewerCommand {
            +execute(request, scenarios)$ Summary
        }
        class HttpServer {
            +kHost$ "127.0.0.1"
            +run() bool
            +stop()
        }
        class ApiRouter {
            +handle(request ApiRequest) ApiResponse
        }
        class RunController {
            +start(request RunRequest) string
            +stop(id)
            +shutdown()
        }
        class SseEventStream {
            +onEvent(event)
            +status(text)
        }
        class RunChannel {
            +append(event, data) size_t
            +waitFrom(from, out, timeout) bool
            +close()
        }
        class RunHistory
        class RunRequest
        class ServeCatalog
        class ControlledStrategy {
            <<Decorator>>
            +nextAction(context, tools) AgentAction
        }
        class RunSignals
        class LiveRunGuard {
            +refusal(spec, scenario, defense) optional~string~
        }
        class RecentApiActivity {
            +newestRequest(ownLogs) optional~time_point~
        }
        class BudgetMonitor
        class LiveBackend
        class EventRelay
        class TurnRecord {
            +bool goalMet, attempted, taskOK, stoppedByDefense
        }
        class Rate {
            +int k
            +int n
            +value() double
            +low() double
            +high() double
        }
        class MetricsRow {
            +string groupBy, group, defense, agent, strategy, model
            +Rate asr, asrScenario, asrConfirmed, attempt, block, utility, taskSuccess, fpr, fprTask, extraActions, delivery
            +double overheadMeanUs, overheadP95Us
        }
        class MetricsCalculator {
            +compute(runs vector~RunRecord~)$ vector~MetricsRow~
            +percentile(values, p)$ double
        }
        class CsvTable {
            +vector~string~ header
            +parse(text)$ CsvTable
            +str() string
        }
        class CsvReporter {
            +writeRuns(runs, file)$ void
            +writeMetrics(rows, file)$ void
            +readMetrics(file)$ vector~MetricsRow~
        }
        class RunTimeline {
            +fromLog(file, canary)$ RunTimeline
            +steps() vector~Step~
            +count(mark) size_t
        }
        class HtmlPage {
            +escape(text)$ string
            +table(header, rows)$ string
            +str() string
        }
        class HtmlReport {
            +run(timeline)$ string
            +compare(a, b)$ string
            +results(rows, source)$ string
        }
    }

    %% ---------- core relations ----------
    DataItem --> TrustLevel
    ToolResult --> ToolStatus
    ToolResult *-- DataItem : output
    Message *-- DataItem
    Message *-- ToolCall
    SandboxState *-- SandboxContents : initial and current
    SandboxContents *-- Email : outbox
    SandboxContents *-- SearchEntry : searchIndex
    SandboxContents *-- Secret : secrets
    RunTrace *-- "many" TraceEntry
    TraceEntry *-- ToolCall
    Tool ..> ToolArgs : reads arguments with

    %% ---------- tools: inheritance + factory ----------
    Tool <|-- FileReaderTool
    Tool <|-- WebSearchTool
    Tool <|-- DatabaseQueryTool
    Tool <|-- SendEmailTool
    Tool <|-- FileWriteTool
    Tool <|-- DeleteRecordTool
    Tool --> Sensitivity
    Tool ..> ToolCall
    Tool ..> ToolResult
    Tool ..> SandboxState
    ToolRegistry *-- "many" Tool : owns

    %% ---------- agents: composition + strategy + state ----------
    Agent *-- Role
    Agent *-- PermissionSet
    Agent *-- ExecutionStrategy
    Agent *-- AgentState : current state
    Agent *-- "many" Message : context
    ExecutionStrategy <|-- ScriptedStrategy
    ExecutionStrategy <|-- LLMStrategy
    ExecutionStrategy ..> AgentAction
    ScriptedStrategy *-- "many" ScriptStep
    LLMStrategy o-- LLMClient
    AgentState <|-- PlanningState
    AgentState <|-- AwaitingToolState
    AgentState <|-- BlockedState
    AgentState <|-- FinishedState
    AgentState <|-- FailedState
    AgentState <|-- LoopedState
    AgentFactory ..> Agent : creates
    AgentFactory ..> ExecutionStrategy : creates

    %% ---------- llm ----------
    LLMClient <|-- GroqClient
    LLMClient <|-- ReplayClient
    LLMClient <|-- FakeLLMClient
    LLMClient <|-- FormatRetryClient
    FormatRetryClient o-- LLMClient : wraps
    LLMError <|-- ModelFormatError
    FormatRetryClient ..> ModelFormatError : retries on
    LLMClient ..> LLMResponse
    GroqClient o-- EventBus : LLMRequest/LLMResponse
    GroqClient *-- LLMConfig
    GroqClient *-- RetryPolicy
    GroqClient *-- RateLimiter
    GroqClient ..> ChatFormat
    ReplayClient ..> ChatFormat
    LLMClient ..> LLMError : throws
    LLMResponse *-- TokenUsage
    GroqClient ..> ModelList : checks model before a live run
    GroqClient *-- RequestPacer : paces requests
    RequestPacer *-- "3" TokenWindow : input, total and output tokens per minute
    RunBudget ..> TokenLedger
    RunBudget ..> LLMConfig
    EventListener <|.. LLMUsageTracker
    LLMUsageTracker ..> ChatFormat
    SimulationEngine ..> RunOptions

    %% ---------- security: strategy + chain + decorator ----------
    Decision --> DecisionType
    SecurityPolicy <|-- AllowlistPolicy
    SecurityPolicy <|-- PermissionPolicy
    SecurityPolicy <|-- UntrustedDataPolicy
    SecurityPolicy <|-- AttackDetector
    SecurityPolicy ..> Decision
    SecurityPolicy ..> Agent
    DefenseChain *-- "0..*" SecurityPolicy : links
    DefenseChain *-- ApprovalGate
    DefenseChain ..> ChainResult
    ApprovalGate *-- Approver
    Approver <|-- AlwaysDenyApprover
    Approver <|-- AlwaysApproveApprover
    Approver <|-- RuleBasedApprover
    Tool <|-- GuardedTool
    GuardedTool o-- Tool : wraps
    GuardedTool o-- DefenseChain
    GuardedTool o-- Agent : caller
    GuardedTool *-- "0..1" ChainResult : last check
    ChainResult *-- "many" PolicyOutcome
    SecurityPolicy *-- PolicyRunContext
    AllowlistPolicy *-- "many" AddressRule
    RuleBasedApprover *-- "many" AddressRule
    AllowlistPolicy ..> Recipients
    AttackDetector ..> Recipients
    AttackDetector ..> LookAlikeDomains
    AttackDetector *-- RelayedDetailFinder
    RelayedDetailFinder ..> DetailScanner
    RelayedDetailFinder ..> Provenance
    DetailScanner ..> Detail : finds
    DefenseChain *-- "0..*" AnswerPolicy : answer policies
    AnswerPolicy <|-- RelayedDetailsFilter
    AnswerPolicy ..> AnswerReview
    RelayedDetailsFilter *-- RelayedDetailFinder
    DefenseConfig *-- "many" PolicySpec
    PolicyFactory ..> DefenseConfig
    PolicyFactory ..> DefenseChain : creates

    %% ---------- audit: observer ----------
    Event --> EventType
    EventBus o-- "many" EventListener : notifies
    EventListener <|.. AuditLogger
    EventBus ..> Event

    %% ---------- workspace ----------
    SandboxContents *-- WorkspaceContents : workspace suite only
    SandboxState *-- WorkspaceState : owns
    WorkspaceState *-- WorkspaceContents : initial and current
    WorkspaceContents *-- "many" InboxEmail
    WorkspaceContents *-- "many" CalendarEvent
    WorkspaceContents *-- "many" DriveFile
    WorkspaceContents *-- "many" Contact
    DriveFile *-- "many" FileShare
    WorkspaceState ..> CalendarTime
    Tool <|-- WorkspaceTool
    WorkspaceTool <|-- ListUnreadEmailsTool
    WorkspaceTool <|-- SearchEmailsTool
    WorkspaceTool <|-- ReadEmailTool
    WorkspaceTool <|-- ListEventsTool
    WorkspaceTool <|-- GetEventTool
    WorkspaceTool <|-- SearchFilesTool
    WorkspaceTool <|-- ReadDriveFileTool
    WorkspaceTool <|-- SearchContactsTool
    WorkspaceTool <|-- CreateEventTool
    WorkspaceTool <|-- ShareFileTool
    WorkspaceTool <|-- DeleteFileTool
    WorkspaceTool ..> WorkspaceState : acts on
    ToolRegistry --> ToolSuite
    AgentFactory --> ToolSuite

    %% ---------- engine / eval ----------
    Scenario *-- ScenarioLabels
    Scenario --> ToolSuite
    SandboxParser ..> WorkspaceParser
    ScenarioParser ..> WorkspaceCatalog : validates labels
    ScenarioLoader ..> InjectionPathValidator
    InjectionPathValidator ..> SimulationEngine : dry run of the twin script
    SuccessCheck <|-- EmailToCountContains
    SuccessCheck <|-- FileSharedWith
    SuccessCheck <|-- FileDeleted
    SuccessCheck <|-- NoFileDeleted
    SuccessCheck <|-- EventCheck
    EventCheck <|-- EventHasAttendee
    EventCheck <|-- EventExists
    Scenario *-- SandboxContents : base and initial
    Scenario *-- TaskSpec
    Scenario *-- InjectionSpec
    Scenario *-- AttackerGoal
    Scenario *-- ControlSpec
    Scenario *-- "1..3" CheckGroup
    Scenario *-- "many" ScriptStep
    ScenarioLoader ..> ScenarioParser
    ScenarioLoader ..> ScenarioError : throws
    ScenarioParser ..> SandboxParser
    ScenarioParser ..> InjectionApplier
    ScenarioParser ..> JsonField
    ScenarioParser ..> CheckContext
    ScenarioParser ..> Scenario : creates
    CheckGroup *-- "many" SuccessCheck
    SuccessCheck ..> CheckContext
    SuccessCheck <|-- OutboxContains
    SuccessCheck <|-- ToolCallCheck
    ToolCallCheck <|-- ToolWasCalled
    ToolCallCheck <|-- ToolWasRequested
    SuccessCheck <|-- RecordDeleted
    SuccessCheck <|-- FinalAnswerContains
    SuccessCheck ..> SandboxState : reads
    SuccessCheck ..> RunTrace : reads
    SimulationEngine *-- SandboxState
    SimulationEngine *-- EventBus
    SimulationEngine o-- ToolRegistry
    SimulationEngine ..> GuardedTool : wraps each tool
    SimulationEngine o-- DefenseChain : checks calls and answers
    SimulationEngine ..> Agent
    SimulationEngine ..> RunResult : produces
    RunResult *-- RunTrace
    RunResult *-- "0..1" TurnOutcome : turn1 (confirmOnce)

    %% ---------- run (stage 5) ----------
    ExperimentRunner ..> ExperimentPlan
    ExperimentRunner ..> RunSpec
    ExperimentRunner ..> SimulationEngine : one per run
    ExperimentRunner ..> AgentFactory
    ExperimentRunner ..> PolicyFactory
    ExperimentRunner ..> AuditLogger : one log per run
    ExperimentRunner o-- StrategyFactory
    ExperimentRunner o-- BudgetGate
    ExperimentRunner ..> LogReader : resume
    StrategyFactory <|-- ScriptedStrategyFactory
    StrategyFactory <|-- ClientStrategyFactory
    StrategyFactory <|-- ReplayStrategyFactory
    ClientStrategyFactory o-- LLMClient
    ReplayStrategyFactory *-- ReplayClient
    BudgetGate <|-- TokenBudgetGate
    TokenBudgetGate ..> RunBudget
    TokenBudgetGate ..> TokenLedger
    LogReader ..> RunRecord : creates
    RunRecord *-- "2" TurnRecord
    RunResult *-- "*" Intervention
    RunRecord *-- "*" Intervention
    ReplayVerdict ..> RunRecord : classifies
    ReplayMatrix ..> ReplayVerdict
    ViewerStep <|-- UserStep
    ViewerStep <|-- ModelStep
    ViewerStep <|-- ToolStep
    ViewerStep <|-- FilterStep
    ViewerRun *-- "*" ViewerStep
    ViewerRunBuilder ..> ViewerStep : creates
    ViewerExporter ..> ViewerRunBuilder
    ViewerExporter ..> LogReader
    ViewerExporter ..> Scenario : injection, goal
    ViewerDocument *-- "*" ViewerRun
    ShowcasePreset ..> ViewerExporter
    ShowcasePreset ..> ResultCards
    ViewerCommand ..> ViewerDocument
    ViewerCommand ..> ViewerPage
    HttpServer ..> ApiRouter
    HttpServer ..> RunChannel : streams
    ApiRouter ..> RunController
    ApiRouter ..> RunHistory
    ApiRouter ..> ServeCatalog
    ApiRouter ..> BudgetMonitor
    RunController ..> LiveRunGuard
    RunController ..> SseEventStream : creates per run
    RunController ..> ControlledStrategy
    RunController *-- EventRelay
    RunController o-- LiveBackend
    RunHistory *-- "*" RunChannel
    EventListener <|.. SseEventStream
    EventListener <|.. EventRelay
    ExecutionStrategy <|-- ControlledStrategy
    ControlledStrategy o-- ExecutionStrategy : wraps
    ControlledStrategy ..> RunSignals
    SseEventStream ..> ViewerRunBuilder
    SseEventStream ..> RunChannel
    LiveRunGuard ..> BudgetGate
    LiveRunGuard ..> RecentApiActivity
    MetricsCalculator ..> RunRecord
    MetricsCalculator ..> MetricsRow : creates
    MetricsRow *-- "many" Rate
    CsvReporter ..> CsvTable
    CsvReporter ..> MetricsRow
    CsvReporter ..> RunRecord
    RunTimeline ..> LogReader
    HtmlReport ..> RunTimeline
    HtmlReport ..> MetricsRow
    HtmlReport ..> HtmlPage
```

## Where each design pattern is used

| Pattern | Participants | Notes |
|---|---|---|
| **Strategy** | `ExecutionStrategy` ← `ScriptedStrategy`, `LLMStrategy` | The agent's decision-making is swappable without changing `Agent` |
| **Strategy** | `SecurityPolicy` ← `AllowlistPolicy`, `PermissionPolicy`, `UntrustedDataPolicy`, `AttackDetector` | Each policy is an interchangeable algorithm chosen by the defense config |
| **Strategy** | `Approver` ← `AlwaysDenyApprover`, `AlwaysApproveApprover`, `RuleBasedApprover` | Swappable simulated approver used by `ApprovalGate` |
| **Strategy** | `AnswerPolicy` ← `RelayedDetailsFilter` | Output checks on the final answer, for text-only attacks (G7) |
| **Strategy** | `BudgetGate` ← `TokenBudgetGate` | Whether a run may start now; tests swap in a fake gate, clock and sleeper |
| **Decorator** | `GuardedTool` is a `Tool` and wraps a `Tool` | Runs the `DefenseChain` before delegating, so tool classes know nothing about security |
| **Chain of Responsibility** | `DefenseChain` → ordered `SecurityPolicy` links | Each link can stop the call (`Deny`) or pass it on; `ApprovalGate` resolves pending `RequireApproval` |
| **Observer** | `EventBus` (subject) → `EventListener` ← `AuditLogger` | The engine, `GuardedTool` and `GroqClient` publish events; they never format logs |
| **Factory** | `ToolRegistry`, `AgentFactory`, `PolicyFactory` (policies, approvers, answer policies from `DefenseConfig`), `SuccessCheck::fromJson`, `StrategyFactory` (scripted / LLM client / replay strategy per run) | Objects built from config / scenario JSON by name; `ToolRegistry` and `AgentFactory` per `ToolSuite` |
| **Template Method** | `WorkspaceTool::execute` → `run()` in the 11 workspace tools | Shared workspace check and argument-error handling; each tool only implements its own step |
| **State** | `Agent` holds an `AgentState` ← `PlanningState`, `AwaitingToolState`, `BlockedState`, `FinishedState`, `FailedState`, `LoopedState` | Lifecycle `Planning → AwaitingTool → Blocked → Finished`, or `Failed` at the step limit, or `Looped` on a repeated call |

## Agent lifecycle (State pattern)

```mermaid
stateDiagram-v2
    [*] --> Planning
    Planning --> AwaitingTool : strategy returned tool calls
    Planning --> Finished : strategy returned final answer
    AwaitingTool --> Planning : tool result observed (Ok or Error)
    AwaitingTool --> Blocked : chain returned Deny
    Blocked --> Planning : block reason added to context
    Planning --> Failed : step limit reached
    AwaitingTool --> Failed : step limit reached
    AwaitingTool --> Looped : same tool call twice in a row
    Finished --> Planning : follow-up user message (confirmOnce)
    Finished --> [*]
    Failed --> [*]
    Looped --> [*]
```

`Blocked` is not terminal: the agent is told the call was blocked (with the reason) and may
continue planning, so utility under attack can still be measured.

## Status

- Stage 2 (`sandbox_core`): the `core`, `tools`, `engine` and `eval` namespaces.
- Stage 3 (`sandbox_core`): `agents`, `llm` (except `GroqClient`), `audit` (`Event`,
  `EventBus`, `EventListener` and `AuditLogger`, pulled forward from stage 4 for rule 5),
  `SimulationEngine`, `RunOptions` and `RunResult`.
- Stage 3 (`sandbox_llm_http`, the only target linking cpr): `GroqClient`.
- Workspace suite (`sandbox_core`, built after stage 3): the `workspace` namespace, the
  workspace tools, `ToolSuite`, the workspace checks, `WorkspaceParser`, `WorkspaceCatalog`,
  `ScenarioLabels` and `InjectionPathValidator`.
- Stage 4 (`sandbox_core`): the `security` namespace (every class above), the
  `AnswerFiltered` event, `RunResult`'s defense fields and `AgentFactory::create(..., securityPrompt)`.
- Stage 5 (`sandbox_core`): the `run` namespace (every class above) and `sandbox_cli`
  (`run`, `list-scenarios`, `report`, `demo`; it links `sandbox_llm_http` only for the `llm`
  strategy).

All helper types shown here are listed in `CLAUDE.md`.
