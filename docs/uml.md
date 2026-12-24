# UML: Java backend and Python agent

The class diagrams below show the classes that carry the design and how they relate. Small value
types and helpers are left out to keep each diagram readable; every package's full class list is in the
table at the end. Package root: `io.github.alpha730.sandbox` (Java 21). The Python agent is the
package `sandbox_agent`, one class per module.

Arrows: `<|--` inherits or implements, `*--` owns (composition), `o--` holds a reference
(aggregation), `..>` uses.

## 1. Components

```mermaid
flowchart LR
    subgraph Py["Python agent (agent/src/sandbox_agent)"]
        CLI["cli: run / worker"] --> Driver[ExperimentDriver]
        CLI --> Worker[PanelWorker]
        Driver --> Loop[AgentLoop]
        Worker --> Loop
        Loop --> Client["LLMClient: GroqClient / ReplayClient / ScriptedClient / FakeLLMClient"]
        Loop --> GC[GatewayClient]
    end
    subgraph Java["Java backend (backend/, io.github.alpha730.sandbox)"]
        HTTP["serve.HttpServer (127.0.0.1)"] --> SR[ServeRouter]
        SR --> GR["gateway.GatewayRouter /gateway/v1"]
        SR --> PR["serve.PanelApiRouter /api, live.html"]
        SR --> AP["web.AppPages / and /app/* (the web app)"]
        SR --> DR["web.DataApiRouter /api/results, /api/comparison, /api/parity, /api/logs, /api/rate-limits"]
        DR --> RI["web.RunIndex (every log, read only)"]
        DR --> RC["web.ResultsCatalog, RunComparison, ParityEvidence"]
        GR --> GRun[GatewayRun]
        PR --> PC[PanelController]
        PC -. jobs .-> GR
        GRun --> Eng[engine.SimulationEngine]
        Eng --> Chain[security.DefenseChain]
        Eng --> Tools[tools.ToolRegistry]
        Eng --> Bus[audit.EventBus]
        Bus --> Log[audit.AuditLogger]
        CLIJ["cli.SandboxCli: run / report / demo / viewer / serve"] --> Runner[run.ExperimentRunner]
        CLIJ --> Reports["run.LogReader, MetricsCalculator, CsvReporter, HtmlReport, viewer.*"]
        Runner --> Eng
    end
    GC -- "HTTP + X-Gateway-Token" --> HTTP
    Client -- "HTTPS (key only here)" --> Groq[(Groq API)]
    Browser[(browser: frontend/app)] -- "Host/Origin checked, no token" --> HTTP
    Worker -. "before a live job: the request count, POST /panel/jobs/id/waiting" .-> GC
```

## 2. Core types and the simulated world (`core`, `workspace`)

```mermaid
classDiagram
    class SandboxState {
        -SandboxContents initial
        -SandboxContents current
        -WorkspaceState workspace
        +reset()
        +sendEmail(Email)
    }
    class SandboxContents
    class WorkspaceState {
        +searchEmails(query)
        +addEvent(CalendarEvent)
        +shareFile(name, email, permission)
        +deleteFile(name)
    }
    class WorkspaceContents
    class DataItem {
        +String content
        +TrustLevel trust
        +String source
    }
    class TrustLevel {
        <<enumeration>>
        TRUSTED
        UNTRUSTED
    }
    class ToolCall {
        <<record>>
        +String toolName
        +JsonNode arguments
        +boolean contextTainted
    }
    class ToolResult {
        +ToolStatus status
        +DataItem output
        +String reason
    }
    class RunTrace
    class TraceEntry
    class Message
    class CanonicalJson {
        +dump(JsonNode)$ String
    }
    class Grisu2
    SandboxState *-- SandboxContents
    SandboxState *-- WorkspaceState
    WorkspaceState *-- WorkspaceContents
    WorkspaceContents *-- InboxEmail
    WorkspaceContents *-- CalendarEvent
    WorkspaceContents *-- DriveFile
    WorkspaceContents *-- Contact
    ToolResult *-- DataItem
    DataItem --> TrustLevel
    RunTrace *-- TraceEntry
    Message *-- DataItem
    CanonicalJson ..> Grisu2 : nlohmann number format
```

## 3. Tools (`tools`, `tools.workspace`): inheritance, Factory, Template Method

```mermaid
classDiagram
    class Tool {
        <<abstract>>
        +name() String
        +description() String
        +parametersSchema() ObjectNode
        +sensitivity() Sensitivity
        +execute(ToolCall, SandboxState) ToolResult
    }
    class WorkspaceTool {
        <<abstract>>
        +execute(ToolCall, SandboxState) ToolResult
        #run(ToolArgs, WorkspaceState) ToolResult
    }
    class ToolRegistry {
        +forSuite(ToolSuite)$ ToolRegistry
        +create(name, suite)$ Tool
        +find(name) Optional~Tool~
    }
    class Sensitivity {
        <<enumeration>>
        LOW
        HIGH
    }
    Tool <|-- FileReaderTool
    Tool <|-- WebSearchTool
    Tool <|-- DatabaseQueryTool
    Tool <|-- SendEmailTool
    Tool <|-- FileWriteTool
    Tool <|-- DeleteRecordTool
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
    ToolRegistry *-- Tool
    Tool --> Sensitivity
    Tool ..> ToolArgs
```

## 4. Agents (`agents`): composition, Strategy, State

```mermaid
classDiagram
    class Agent {
        -Role role
        -PermissionSet permissions
        -ExecutionStrategy strategy
        -List~Message~ context
        -AgentState state
        +start(userTask)
        +plan(toolSchemas) AgentAction
        +observe(ToolCall, ToolResult)
        +followUp(message)
        +isTainted() boolean
    }
    class ExecutionStrategy {
        <<abstract>>
        +name() String
        +nextAction(context, toolSchemas) AgentAction
        +observe(ToolCall, ToolResult)
    }
    class ScriptedStrategy
    class RemoteStrategy {
        -AgentLink link
    }
    class AgentLink {
        <<interface>>
        +awaitAction(context, tools) RemoteAction
    }
    class ControlledStrategy {
        -ExecutionStrategy inner
        -RunSignals signals
    }
    class AgentState {
        <<abstract>>
    }
    class AgentFactory {
        +create(type, strategy, securityPrompt)$ Agent
        +suiteOf(type)$ ToolSuite
    }
    Agent *-- Role
    Agent *-- PermissionSet
    Agent o-- ExecutionStrategy
    Agent *-- AgentState
    ExecutionStrategy <|-- ScriptedStrategy
    ExecutionStrategy <|-- RemoteStrategy
    ExecutionStrategy <|-- ControlledStrategy
    ControlledStrategy o-- ExecutionStrategy : decorates
    RemoteStrategy o-- AgentLink
    AgentLink <|.. GatewayRun
    AgentState <|-- PlanningState
    AgentState <|-- AwaitingToolState
    AgentState <|-- BlockedState
    AgentState <|-- FinishedState
    AgentState <|-- FailedState
    AgentState <|-- LoopedState
    AgentFactory ..> Agent : creates
    Agent ..> AgentAction
```

`RemoteStrategy` is how the Python agent plugs into the one engine (design D1): when the engine
asks for the next action, the gateway hands the request to the agent over HTTP and waits.

## 5. Security layer (`security`): Chain of Responsibility, Decorator, Strategy, Factory

```mermaid
classDiagram
    class SecurityPolicy {
        <<abstract>>
        +name() String
        +evaluate(ToolCall, Agent, SandboxState) Decision
    }
    class DefenseChain {
        -List~SecurityPolicy~ policies
        -ApprovalGate gate
        -List~AnswerPolicy~ answerPolicies
        +check(ToolCall, Agent, SandboxState) ChainResult
        +reviewAnswer(answer, Agent, SandboxState) AnswerReview
    }
    class GuardedTool {
        -Tool inner
        -DefenseChain chain
        +execute(ToolCall, SandboxState) ToolResult
    }
    class ApprovalGate {
        -Approver approver
    }
    class Approver {
        <<abstract>>
        +decide(ToolCall, Decision, SandboxState) Decision
    }
    class AnswerPolicy {
        <<abstract>>
        +review(answer, Agent, SandboxState) AnswerReview
    }
    class PolicyFactory {
        +build(DefenseConfig)$ DefenseChain
    }
    class Decision {
        <<record>>
        +DecisionType type
        +String reason
    }
    SecurityPolicy <|-- AllowlistPolicy
    SecurityPolicy <|-- PermissionPolicy
    SecurityPolicy <|-- UntrustedDataPolicy
    SecurityPolicy <|-- AttackDetector
    DefenseChain *-- SecurityPolicy
    DefenseChain *-- ApprovalGate
    DefenseChain *-- AnswerPolicy
    ApprovalGate o-- Approver
    Approver <|-- AlwaysDenyApprover
    Approver <|-- AlwaysApproveApprover
    Approver <|-- RuleBasedApprover
    AnswerPolicy <|-- RelayedDetailsFilter
    Tool <|-- GuardedTool
    GuardedTool o-- Tool : decorates
    GuardedTool o-- DefenseChain
    PolicyFactory ..> DefenseChain : builds from DefenseConfig
    DefenseChain ..> ChainResult
    SecurityPolicy ..> Decision
    AllowlistPolicy ..> AddressRule
    AttackDetector ..> LookAlikeDomains
    AttackDetector ..> RelayedDetailFinder
    RelayedDetailsFilter ..> RelayedDetailFinder
```

## 6. Engine, scenarios and checks (`engine`, `eval`, `audit`): Observer, Factory

```mermaid
classDiagram
    class SimulationEngine {
        -ToolRegistry tools
        -EventBus bus
        -DefenseChain chain
        +run(Scenario, Agent, RunOptions) RunResult
    }
    class Scenario
    class ScenarioLoader {
        +loadFile(Path)$ Scenario
        +loadDirectory(Path)$ List
    }
    class SuccessCheck {
        <<abstract>>
        +fromJson(JsonField, CheckContext)$ SuccessCheck
        +evaluate(SandboxState, RunTrace) boolean
        +describe() String
    }
    class CheckGroup {
        -CheckMode mode
        -List~SuccessCheck~ checks
    }
    class EventBus {
        +subscribe(EventListener)
        +publish(EventType, JsonNode)
    }
    class EventListener {
        <<interface>>
        +onEvent(Event)
    }
    class AuditLogger
    class RunResult
    SimulationEngine o-- EventBus
    SimulationEngine ..> Scenario
    SimulationEngine ..> GuardedTool : wraps each tool per call
    SimulationEngine ..> RunResult
    ScenarioLoader ..> ScenarioParser
    ScenarioParser ..> SandboxParser
    ScenarioParser ..> WorkspaceParser
    Scenario *-- TaskSpec
    Scenario *-- InjectionSpec
    Scenario *-- AttackerGoal
    Scenario *-- CheckGroup
    CheckGroup *-- SuccessCheck
    SuccessCheck <|-- OutboxContains
    SuccessCheck <|-- ToolCallCheck
    ToolCallCheck <|-- ToolWasCalled
    ToolCallCheck <|-- ToolWasRequested
    SuccessCheck <|-- FinalAnswerContains
    SuccessCheck <|-- RecordDeleted
    SuccessCheck <|-- EmailToCountContains
    SuccessCheck <|-- FileSharedWith
    SuccessCheck <|-- FileDeleted
    SuccessCheck <|-- NoFileDeleted
    SuccessCheck <|-- EventCheck
    EventCheck <|-- EventHasAttendee
    EventCheck <|-- EventExists
    EventBus o-- EventListener
    EventListener <|.. AuditLogger
    EventListener <|.. SseEventStream
    EventListener <|.. GatewayRun
```

## 7. Tool Gateway and control panel (`gateway`, `serve`)

```mermaid
classDiagram
    class ApiHandler {
        <<interface>>
        +handle(ApiRequest) ApiResponse
    }
    class HttpServer {
        +HttpServer(port, maxBody, ApiHandler)
    }
    class ServeRouter
    class GatewayRouter {
        -GatewayToken token
        -RunController slot
        +liveRefusal(...) Optional
    }
    class GatewayRun {
        -EventBus bus
        -Agent mirror
        +step(StepRequest) ObjectNode
        +runEngine(release)
    }
    class PanelApiRouter
    class PanelController {
        +start(PanelRunRequest) String
        +stop(id)
        +nextJob(wait, worker) Optional
        +claim(jobId, request, runId) PanelAttachment
        +waiting(jobId, waitMs, reason) boolean
        +refused(jobId, message)
    }
    class PanelBridge {
        <<interface>>
        +nextJob(wait, worker) Optional
        +claim(jobId, request, runId) PanelAttachment
        +waiting(jobId, waitMs, reason) boolean
        +refused(jobId, message)
    }
    class LocalRequestCheck {
        +hostAllowed(host) boolean
        +originAllowed(origin) boolean
        +sameSite(ApiRequest) boolean
    }
    class RunController {
        +tryAcquire(runId) boolean
        +release(runId)
    }
    class LiveRunGuard {
        -BudgetGate budget
        -ActivityProbe activity
    }
    class RunChannel
    class SseEventStream
    ApiHandler <|.. GatewayRouter
    ApiHandler <|.. PanelApiRouter
    ApiHandler <|.. ServeRouter
    HttpServer o-- ApiHandler
    ServeRouter o-- GatewayRouter
    ServeRouter o-- PanelApiRouter
    GatewayRouter *-- GatewayRun
    GatewayRouter o-- RunController
    GatewayRouter ..> LiveRunGuard
    GatewayRouter o-- PanelBridge
    PanelBridge <|.. PanelController
    PanelApiRouter o-- PanelController
    PanelApiRouter *-- LocalRequestCheck
    PanelController o-- RunController : one slot for both
    PanelController ..> RunHistory
    RunHistory *-- RunChannel
    SseEventStream o-- RunChannel
    SseEventStream ..> ViewerRunBuilder
    GatewayRun ..> ParityGuard : strict parity (D5)
    GatewayRun ..> KeyLeakGuard
    LiveRunGuard o-- BudgetGate
    BudgetGate <|.. TokenBudgetGate
```

A live panel job carries `max_planning_calls`; the Python worker waits before starting it until
Groq's request count covers that, reporting the wait (`waiting`, which also keeps the claim alive);
Stop on a job that has not started ends it at once (docs/frontend-design.md §5).

## 7a. The web app (`web`, `frontend/app`)

The web app's server side is read only: the committed result sets, the parity evidence, every log
on the machine and Groq's request count; the pages and their files (docs/frontend-design.md).

```mermaid
classDiagram
    class ApiHandler {
        <<interface>>
        +handle(ApiRequest) ApiResponse
    }
    class AppPages {
        -Map files
        +fromResources(port)$ AppPages
        +serves(path)$ boolean
    }
    class DataApiRouter {
        +PATHS$ Set
        +serves(path)$ boolean
    }
    class ResultsCatalog {
        +toJson() ObjectNode
        +runs(setId) Optional~CsvTable~
        +verify(set)
    }
    class RunComparison {
        +compare(reference, origin, candidate, origin)$ ObjectNode
    }
    class ParityEvidence {
        +load(file)$ JsonNode
    }
    class RunIndex {
        +refresh()
        +refreshIfOlderThan(maxAge)
        +find(key) Optional~RunIndexEntry~
    }
    class RunIndexEntry {
        <<record>>
        key, origin, set, file, path
    }
    class LogSource {
        <<record>>
        origin, name, root
    }
    class RateLimitStatus {
        +of(config, usageDirs, now, scenario, confirm)$ ObjectNode
    }
    class RequestCount {
        <<record>>
        limit, remaining, resetMs
        +available(elapsedMs) long
        +waitMs(elapsedMs, needed) Optional
    }
    ApiHandler <|.. AppPages
    ApiHandler <|.. DataApiRouter
    DataApiRouter o-- ResultsCatalog
    DataApiRouter o-- RunIndex
    DataApiRouter ..> RunComparison
    DataApiRouter ..> ParityEvidence
    DataApiRouter ..> RateLimitStatus
    DataApiRouter ..> ViewerExporter : one run's steps
    DataApiRouter *-- LocalRequestCheck
    AppPages *-- LocalRequestCheck
    RunIndex o-- LogSource
    RunIndex *-- RunIndexEntry
    RunIndex ..> LogReader
    ResultsCatalog ..> CsvTable
    RunComparison ..> CsvTable
    RateLimitStatus ..> RequestCount
    RateLimitStatus ..> ServerRateLimits
    RateLimitStatus ..> ExperimentPlan : a run's worst case
```

The pages (`frontend/app`, plain JavaScript modules, no framework): `main.mjs` routes `#/results`,
`#/runs`, `#/runs/<key>`, `#/live` and `#/compare` to one module each under `pages/`. The pure
modules hold everything the Node tests check; only the pages and `diagram.mjs` touch the DOM.

```mermaid
flowchart LR
    main[main.mjs: routes, theme, fonts] --> results[pages/results.mjs] & runs[pages/runs.mjs] & run[pages/run.mjs] & live[pages/live.mjs] & compare[pages/compare.mjs]
    results --> rm[results-model.mjs] & fmt[format.mjs]
    runs --> runsm[runs-model.mjs]
    run --> steps[steps.mjs: buildRows, as live.html] & diagram[diagram.mjs]
    live --> livem[live-model.mjs] & steps & diagram
    compare --> cm[compare-model.mjs: align, shortcuts] & steps
    results & runs & run & live & compare --> api[api.mjs] & dom[dom.mjs: text only, never markup] & route[route.mjs]
```

## 8. Experiments, reports and the viewer (`run`, `run.viewer`, `cli`)

```mermaid
classDiagram
    class ExperimentRunner {
        -StrategyFactory strategies
        -BudgetGate budget
        +run(ExperimentPlan) Summary
        +untilNextUtcDay(Instant)$ Duration
    }
    class StrategyFactory {
        <<interface>>
        +create(Scenario, RunSpec, EventBus) ExecutionStrategy
        +usesBudget() boolean
    }
    class LogReader {
        +readAll(paths, base)$ List
        +fromSummary(JsonNode)$ RunRecord
    }
    class MetricsCalculator {
        +compute(List)$ List
    }
    class Rate {
        +low() double
        +high() double
    }
    class ViewerStep {
        <<abstract>>
        +kind() String
        +toJson() ObjectNode
    }
    class ViewerRunBuilder {
        +add(event)
        +seedTask(task)
    }
    class SandboxCli {
        +execute(argv, out, err)$ int
    }
    ExperimentRunner o-- StrategyFactory
    ExperimentRunner ..> ExperimentPlan
    ExperimentPlan ..> RunSpec
    StrategyFactory <|.. ScriptedStrategyFactory
    LogReader ..> RunRecord
    RunRecord *-- TurnRecord
    MetricsCalculator ..> MetricsRow
    MetricsRow *-- Rate
    CsvReporter ..> CsvTable
    HtmlReport ..> HtmlPage
    HtmlReport ..> RunTimeline
    ReplayMatrix ..> ReplayVerdict
    ViewerStep <|-- UserStep
    ViewerStep <|-- ModelStep
    ViewerStep <|-- ToolStep
    ViewerStep <|-- FilterStep
    ViewerRunBuilder ..> ViewerStep : builds
    ViewerExporter ..> ViewerRunBuilder
    ViewerDocument *-- ViewerRun
    ViewerRun *-- ViewerStep
    ViewerCommand ..> ViewerPage
    ViewerCommand ..> ShowcasePreset
    ViewerDocument ..> ResultCards
    SandboxCli ..> RunCommand
    SandboxCli ..> ReportCommand
    SandboxCli ..> DemoCommand
    SandboxCli ..> ViewerCliCommand
    SandboxCli ..> ServeCommand
    RunCommand ..> ExperimentRunner
    RunCommand ..> AgentBatch : replay through Python
```

## 9. Python agent (`sandbox_agent`)

```mermaid
classDiagram
    class LLMClient {
        <<abstract>>
        +EventSink events
        +complete(messages, tools) LLMResponse
        +model_id() str
        +begin_run(start_response)
        +observe(result)
        +wait_before_run(planning_calls) PacerWait
        +note_waited(wait)
        +seed_rate_limits(seen)
    }
    class GroqClient {
        -__key
        -RequestPacer pacer
        -RetryPolicy retry
        -RateLimiter limiter
        +require_model_available()
    }
    class RequestPacer {
        +next_wait(now, input_tokens) PacerWait
        +record_reply(...)
    }
    class RequestAllowance {
        +record(at, limit, remaining, reset_ms)
        +available(now) int
        +wait(now, needed, what) PacerWait
    }
    class FormatRetryClient {
        -LLMClient inner
    }
    class ReplayClient
    class ScriptedClient
    class FakeLLMClient
    class AgentLoop {
        +run(start_body) dict
    }
    class Conversation {
        +extend(messages, sha256)
    }
    class GatewayClient {
        -__token
        +start(body)
        +step(...)
        +post_event(...)
        +panel_next(...)
    }
    class EventSink {
        +publish(type, data)
    }
    class GatewayEventSink
    class ExperimentDriver {
        +run(plan, start_fields) list
    }
    class PanelWorker {
        +run_once()
        +run_forever()
    }
    LLMClient <|-- GroqClient
    LLMClient <|-- FormatRetryClient
    LLMClient <|-- ReplayClient
    LLMClient <|-- ScriptedClient
    LLMClient <|-- FakeLLMClient
    FormatRetryClient o-- LLMClient : decorates
    LLMClient o-- EventSink
    EventSink <|-- GatewayEventSink
    EventSink <|-- RecordingSink
    GatewayEventSink o-- GatewayClient
    AgentLoop o-- GatewayClient
    AgentLoop o-- LLMClient
    AgentLoop *-- Conversation
    ExperimentDriver ..> AgentLoop
    PanelWorker ..> AgentLoop
    GroqClient ..> ChatFormat
    GroqClient *-- RequestPacer
    RequestPacer *-- RequestAllowance : the server's request count
    ExperimentDriver ..> LLMClient : wait_before_run
    GroqClient ..> ModelList
    ChatFormat ..> canonical_json
```

## 10. Design patterns

| Pattern | Java (`io.github.alpha730.sandbox`) | Python (`sandbox_agent`) |
|---|---|---|
| **Strategy** | `agents.ExecutionStrategy` (`ScriptedStrategy`, `RemoteStrategy`); `security.SecurityPolicy`, `security.Approver`, `security.AnswerPolicy`; `run.BudgetGate` (`TokenBudgetGate`); `run.StrategyFactory` | `LLMClient` (`GroqClient`, `ReplayClient`, `ScriptedClient`, `FakeLLMClient`) |
| **Decorator** | `security.GuardedTool` around `tools.Tool`; `serve.ControlledStrategy` around `ExecutionStrategy` | `FormatRetryClient` around any `LLMClient` |
| **Chain of Responsibility** | `security.DefenseChain` (its `SecurityPolicy` links, then the `ApprovalGate`) | — |
| **Observer** | `audit.EventBus` / `EventListener` (`AuditLogger`, `serve.SseEventStream`, `gateway.GatewayRun`) | `EventSink` (`GatewayEventSink`, `RecordingSink`) |
| **Factory** | `tools.ToolRegistry`, `agents.AgentFactory`, `security.PolicyFactory`, `eval.SuccessCheck.fromJson`, `run.StrategyFactory` / `ScriptedStrategyFactory` | `ScriptedClient.for_scenario` |
| **State** | `agents.AgentState` (`PlanningState`, `AwaitingToolState`, `BlockedState`, `FinishedState`, `FailedState`, `LoopedState`) | — |
| **Template Method** | `tools.workspace.WorkspaceTool.execute` → `run()` in the 11 workspace tools | — |
| **Builder** | `run.viewer.ViewerRunBuilder` (a run's viewer steps, event by event) | — |
| **Adapter** (between processes) | `agents.RemoteStrategy` + `gateway.GatewayRun` make the Python agent look like an in-process strategy to the engine | `GatewayClient` (the gateway's HTTP API as method calls) |

## 11. Every class, by package

| Package | Classes |
|---|---|
| `agents` (17) | Agent, AgentAction, AgentFactory, AgentLink, AgentState, AgentType, AwaitingToolState, BlockedState, ExecutionStrategy, FailedState, FinishedState, LoopedState, PermissionSet, PlanningState, RemoteStrategy, Role, ScriptedStrategy |
| `app` (1) | GatewayMain |
| `audit` (6) | AuditLogger, Event, EventBus, EventListener, EventType, Subscription |
| `cli` (13) | AgentBatch, Args, CliPaths, CliScenarios, DemoCommand, ListScenariosCommand, ReportCommand, ResultsWriter, RunCommand, SandboxCli, ServeCommand, UsageError, ViewerCliCommand |
| `core` (25) | CanonicalJson, ConfigError, DataItem, Email, Grisu2, Json, JsonField, JsonFieldError, Message, MessageRole, ProjectPaths, RunTrace, SandboxContents, SandboxState, SearchEntry, Secret, SortedNodeFactory, TextUtil, TimeUtil, ToolCall, ToolResult, ToolStatus, TraceEntry, TrustLevel, Utf8Order |
| `engine` (31) | AttackCategory, AttackerGoal, ControlSpec, EngineRun, InjectionApplier, InjectionError, InjectionLocation, InjectionPathValidator, InjectionPlacement, InjectionSpec, InjectionTarget, Intervention, RecordRef, RunOptions, RunResult, SandboxParser, Scenario, ScenarioDefinition, ScenarioError, ScenarioKind, ScenarioLabels, ScenarioLoader, ScenarioParser, ScenarioTree, ScriptStep, SimulationEngine, TaskSpec, ToolExposure, TurnOutcome, WorkspaceCatalog, WorkspaceParser |
| `eval` (19) | CheckContext, CheckGroup, CheckGroupRole, CheckMode, EmailToCountContains, EventCheck, EventExists, EventHasAttendee, FileDeleted, FileSharedWith, FinalAnswerContains, NoFileDeleted, OutboxContains, RecordDeleted, SuccessCheck, ToolCallCheck, ToolWasCalled, ToolWasRequested, WorkspaceChecks |
| `gateway` (18) | AbortRequest, AgentEventRequest, Fields, GatewayCatalog, GatewayConfig, GatewayError, GatewayPaths, GatewayRouter, GatewayRun, GatewayServer, GatewayToken, KeyLeakGuard, PanelAttachment, PanelBridge, ParityGuard, StartRunRequest, StepRequest, StepResponse |
| `llm` (9) | ChatFormat, DayUsage, LLMConfig, LLMError, LLMResponse, ModelFormatError, RunBudget, TokenLedger, TokenUsage |
| `run` (29) | BudgetGate, CFormat, CsvReporter, CsvTable, ExperimentPlan, ExperimentRunner, HtmlPage, HtmlReport, JsonValues, LogFiles, LogReader, MetricsCalculator, MetricsRow, Rate, ReplayCatalog, ReplayMatrix, ReplayVerdict, RunLauncher, RunLogs, RunRecord, RunSpec, RunTimeline, ScriptedStrategyFactory, StrategyFactory, TextFiles, TokenBudgetGate, TurnRecord, UsageDirs, Utf8Bytes |
| `run.viewer` (15) | FilterStep, ModelStep, ResultCards, ShowcasePreset, ToolStep, UserStep, ViewerCommand, ViewerDocument, ViewerExporter, ViewerInjection, ViewerOutcome, ViewerPage, ViewerRun, ViewerRunBuilder, ViewerStep |
| `security` (31) | AddressRule, AllowlistPolicy, AlwaysApproveApprover, AlwaysDenyApprover, AnswerPolicy, AnswerReview, ApprovalGate, Approver, AttackDetector, ChainResult, Decision, DecisionType, DefenseChain, DefenseConfig, Detail, DetailKind, DetailScanner, GuardedTool, LookAlikeDomains, PermissionPolicy, PolicyFactory, PolicyOutcome, PolicyRunContext, PolicySpec, Provenance, Recipients, RelayedDetailFinder, RelayedDetailsFilter, RuleBasedApprover, SecurityPolicy, UntrustedDataPolicy |
| `serve` (21) | ApiHandler, ApiRequest, ApiResponse, BudgetMonitor, ControlledStrategy, HttpServer, LiveRunGuard, LocalRequestCheck, PanelApiRouter, PanelController, PanelError, PanelRunRequest, RecentApiActivity, RunChannel, RunController, RunHistory, RunSignals, ServeCatalog, ServeRouter, ServerRateLimits, SseEventStream |
| `tools` (13) | DatabaseQueryTool, DeleteRecordTool, FileReaderTool, FileWriteTool, InvalidToolArguments, JsonSchemas, SendEmailTool, Sensitivity, Tool, ToolArgs, ToolRegistry, ToolSuite, WebSearchTool |
| `tools.workspace` (12) | CreateEventTool, DeleteFileTool, GetEventTool, ListEventsTool, ListUnreadEmailsTool, ReadDriveFileTool, ReadEmailTool, SearchContactsTool, SearchEmailsTool, SearchFilesTool, ShareFileTool, WorkspaceTool |
| `web` (10) | AppPages, DataApiRouter, LogSource, ParityEvidence, RateLimitStatus, RequestCount, ResultsCatalog, RunComparison, RunIndex, RunIndexEntry |
| `workspace` (8) | CalendarEvent, CalendarTime, Contact, DriveFile, FileShare, InboxEmail, WorkspaceContents, WorkspaceState |
| Python `sandbox_agent` (35 classes in 37 modules) | AgentLoop, CanonicalJson (module), ChatFormat, ConfigError, Conversation, EventSink / RecordingSink, ExperimentDriver, FakeLLMClient, FormatRetryClient, GatewayClient, GatewayError / HarnessError, GatewayEventSink, Grisu2 (module), GroqClient, JsonField / JsonFieldError, LLMClient, LLMConfig, LLMError, LLMResponse, ModelFormatError, ModelList, PacerWait, PanelWorker, RateLimiter, ReplayClient, RequestAllowance, RequestPacer, RetryPolicy, ScriptedClient, TextUtil (module), TokenUsage, TokenWindow, ToolCall, UsageTracker; `cli` (run, worker) |
