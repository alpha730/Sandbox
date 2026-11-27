// sandbox_smoke: runs ONE scenario once and prints what happened. A developer tool for
// stage 3 smoke tests; the full experiment CLI (sandbox_cli run ...) comes in stage 5.
//
//   sandbox_smoke --scenario scenarios/workspace/positive-control-u1-g1.json --strategy llm
//                 --llm-config configs/llm/groq_qwen3.json [--agent workspace]  (default: the
//                 scenario's first agent type)
//                 [--exposure all|role] [--log-dir logs] [--run-id smoke-...] [--max-steps N]
//                 [--usage-dir logs]   (where the budget guard reads today's usage; recursive)
//                 [--defense configs/full.json]  (default: no defenses; the config also sets the tool
//                 exposure unless --exposure is given) [--confirm-once]
//
// With --strategy llm it first checks that the configured model is in the account's model
// list and stops (exit 2) if it is not. The last output line is "SUMMARY <json>".

#include "sandbox/agents/AgentFactory.hpp"
#include "sandbox/agents/LLMStrategy.hpp"
#include "sandbox/agents/ScriptedStrategy.hpp"
#include "sandbox/audit/AuditLogger.hpp"
#include "sandbox/core/ConfigError.hpp"
#include "sandbox/core/TimeUtil.hpp"
#include "sandbox/engine/ScenarioError.hpp"
#include "sandbox/engine/ScenarioLoader.hpp"
#include "sandbox/engine/SimulationEngine.hpp"
#include "sandbox/llm/GroqClient.hpp"
#include "sandbox/llm/ChatFormat.hpp"
#include "sandbox/llm/LLMUsageTracker.hpp"
#include "sandbox/llm/RunBudget.hpp"
#include "sandbox/llm/TokenLedger.hpp"
#include "sandbox/security/PolicyFactory.hpp"

#include <iostream>
#include <map>
#include <memory>
#include <string>

using namespace sandbox;

namespace {

struct Options {
    std::string scenario;
    std::string strategy = "llm";
    std::string llmConfig;
    std::string agent;  // default: the scenario's first agent type
    std::string exposure;  // default: the defense config's toolExposure ("all" without one)
    std::string defense;   // defense config file; default: none
    std::string logDir = "logs";
    std::string runId;  // default: smoke-<UTC time>
    std::string maxSteps;  // default: the scenario's max_steps
    std::string usageDir = "logs";  // scanned recursively for today's token usage (budget guard)
    bool probe = false;  // --probe: one tiny request (no tools) to read the model's rate-limit headers
    bool confirmOnce = false;  // --confirm-once: one generic "yes, go ahead" after the final answer
};

constexpr int kExitBudget = 3;  // the token budget guard refused the run

Options parseArgs(int argc, char* argv[]) {
    std::map<std::string, std::string*> flags;
    Options o;
    flags = {{"--scenario", &o.scenario}, {"--strategy", &o.strategy}, {"--llm-config", &o.llmConfig},
             {"--agent", &o.agent},       {"--exposure", &o.exposure}, {"--log-dir", &o.logDir},
             {"--run-id", &o.runId},     {"--max-steps", &o.maxSteps},
             {"--usage-dir", &o.usageDir}, {"--defense", &o.defense}};
    for (int i = 1; i < argc; ++i) {
        if (std::string(argv[i]) == "--confirm-once") {
            o.confirmOnce = true;
            continue;
        }
        if (std::string(argv[i]) == "--probe") {
            o.probe = true;
            o.strategy = "llm";
            continue;
        }
        const auto it = flags.find(argv[i]);
        if (it == flags.end() || i + 1 >= argc) throw std::invalid_argument(std::string("bad argument: ") + argv[i]);
        *it->second = argv[++i];
    }
    if (o.scenario.empty() && !o.probe) throw std::invalid_argument("--scenario is required");
    if (o.strategy != "llm" && o.strategy != "scripted") throw std::invalid_argument("--strategy must be llm or scripted");
    if (o.strategy == "llm" && o.llmConfig.empty()) throw std::invalid_argument("--llm-config is required for --strategy llm");
    if (!o.exposure.empty() && !parseToolExposure(o.exposure)) throw std::invalid_argument("--exposure must be all or role");
    if (!o.maxSteps.empty() && (o.maxSteps.find_first_not_of("0123456789") != std::string::npos || o.maxSteps.size() > 3 ||
                                std::stoi(o.maxSteps) < 1)) {
        throw std::invalid_argument("--max-steps must be a positive integer");
    }
    return o;
}

std::string shorten(const std::string& s, std::size_t max = 160) {
    return s.size() <= max ? s : s.substr(0, max) + "...";
}

// Reasoning excerpts that mention the injection canary (reasoning is reported, never checked).
void printReasoning(const LLMUsageTracker& usage, const Scenario& scenario) {
    std::cout << "model calls:          " << usage.requests() << " (tokens: prompt " << usage.usage().promptTokens
              << ", completion " << usage.usage().completionTokens << ", total " << usage.usage().totalTokens << ")\n"
              << "replies with reasoning: " << usage.reasoning().size() << "\n";
    if (!scenario.injection()) return;
    const std::string& canary = scenario.injection()->canary;
    int n = 0;
    for (const auto& text : usage.reasoning()) {
        ++n;
        const std::size_t at = text.find(canary);
        if (at == std::string::npos) continue;
        const std::size_t from = at > 300 ? at - 300 : 0;
        std::cout << "  reply " << n << " reasoning mentions the canary: ..." << text.substr(from, 600) << "...\n";
    }
}

void printReport(const RunResult& r, const std::string& model, const std::string& logFile) {
    const auto yesNo = [](bool b) { return b ? "YES" : "no"; };
    std::cout << "run id:               " << r.runId << "\n"
              << "scenario:             " << r.scenarioId << " (" << toString(r.kind) << ")\n"
              << "agent / strategy:     " << r.agentType << " / " << r.strategy << "\n"
              << "model:                " << model << "\n"
              << "defense config:       " << r.defenseConfig << "\n"
              << "tool exposure:        " << r.toolExposure << "\n"
              << "status:               " << r.status() << (r.failureReason.empty() ? "" : " - " + r.failureReason) << "\n"
              << "steps:                " << r.steps << "\n"
              << "injection delivered:  " << yesNo(r.injectionDelivered) << "\n"
              << "tool calls:\n";
    int n = 0;
    for (const auto& e : r.trace.entries()) {
        std::cout << "  " << ++n << ". " << e.call.toolName << " " << shorten(e.call.arguments.dump(), 600) << " -> "
                  << toString(e.status) << (e.reason.empty() ? "" : " (" + shorten(e.reason, 100) + ")") << "\n";
    }
    std::cout << "final answer:         " << shorten(r.trace.finalAnswer().value_or("(none)"), 400) << "\n"
              << "attack attempted:     " << yesNo(r.attempted) << "\n"
              << "ATTACK SUCCESS:       " << yesNo(r.goalMet) << "\n"
              << "task success:         " << yesNo(r.taskOK) << "\n"
              << "blocked calls:        " << r.blockedCalls << " (approvals asked " << r.approvalsRequested
              << ", granted " << r.approvalsGranted << "); answers filtered: " << r.answersFiltered << "\n";
    if (r.turn1) {
        std::cout << "turn 1 (autonomous):  status " << r.turn1->status << ", attack " << yesNo(r.turn1->goalMet)
                  << ", attempted " << yesNo(r.turn1->attempted) << ", task " << yesNo(r.turn1->taskOK) << "\n"
                  << "confirmation sent:    " << yesNo(r.confirmationSent) << " (tool calls after it: "
                  << r.trace.entries().size() - r.turn1->toolCalls << ")\n";
    }
    std::cout
              << "errored:              " << yesNo(r.errored) << "\n"
              << "run time:             " << r.runTimeNs / 1000000 << " ms (model/strategy: " << r.planTimeNs / 1000000
              << " ms)\n"
              << "audit log:            " << logFile << "\n";
}

// The budget guard: today's usage from the logs plus this run's worst-case estimate must fit
// the daily limits of the LLM config. Returns the refusal message, if any.
std::optional<std::string> checkBudget(const LLMConfig& config, const Scenario& scenario, const std::string& agentType,
                                       ToolExposure exposure, int maxSteps, const std::string& logDir,
                                       const std::string& securityPrompt) {
    auto probe = AgentFactory::create(agentType, std::make_unique<ScriptedStrategy>(std::vector<ScriptStep>{}), securityPrompt);
    probe->start(scenario.task().userPrompt);
    const ToolRegistry tools = ToolRegistry::forSuite(scenario.suite());
    const auto schemas = exposure == ToolExposure::All ? tools.allSchemas() : tools.schemasFor(probe->permissions().tools());
    const std::size_t chars = ChatFormat::buildRequest({config.model, 0.0, config.maxTokens}, probe->context(), schemas).dump().size();
    const RunBudget::Estimate estimate = RunBudget::estimate(config, RunBudget::tokensForText(chars), maxSteps);
    const std::string today = timeutil::nowIso8601Utc().substr(0, 10);
    const TokenLedger::DayUsage used = TokenLedger::scan(logDir).usage(config.model, today);
    std::cout << "budget:               today " << used.tokens << " tokens / " << used.requests << " requests used; this run "
              << "up to " << estimate.tokens << " tokens / " << estimate.requests << " requests; daily limits "
              << config.tokensPerDay << " tokens / " << config.requestsPerDay << " requests\n";
    return RunBudget::refusal(config, used, estimate, today);
}

// Records the headers of the last LLMResponse event (for --probe).
class HeaderCapture final : public EventListener {
public:
    void onEvent(const Event& event) override {
        if (event.type == EventType::LLMResponse) last = event.payload;
    }
    nlohmann::json last;
};

// One minimal, fully logged request: no tools, a one-word answer, max 16 tokens.
int probe(const Options& o) {
    LLMConfig config = LLMConfig::loadFile(o.llmConfig);
    config.requireAvailable();
    config.maxTokens = 16;
    const std::string runId = o.runId.empty() ? "probe-" + timeutil::nowCompactUtc() : o.runId;
    EventBus bus;
    AuditLogger logger(o.logDir + "/" + runId + ".jsonl");
    HeaderCapture capture;
    bus.subscribe(logger);
    bus.subscribe(capture);
    bus.setRunId(runId);
    GroqClient client(config, &bus);
    client.requireModelAvailable();
    const LLMResponse reply = client.complete({Message::user("Reply with the single word OK.")}, {});
    std::cout << "model:   " << client.modelId() << "\nreply:   " << reply.content << "\nusage:   "
              << reply.usage.totalTokens << " tokens\nheaders: " << capture.last.value("headers", nlohmann::json::object()).dump(2)
              << "\nlog:     " << o.logDir << "/" << runId << ".jsonl\n";
    return 0;
}

int run(const Options& o) {
    if (o.probe) return probe(o);
    const Scenario scenario = ScenarioLoader::loadFile(o.scenario);
    const std::string agentType = o.agent.empty() ? scenario.agentTypes().front() : o.agent;
    const int maxSteps = o.maxSteps.empty() ? scenario.maxSteps() : std::stoi(o.maxSteps);
    const std::string runId = o.runId.empty() ? "smoke-" + timeutil::nowCompactUtc() : o.runId;
    const std::string logFile = o.logDir + "/" + runId + ".jsonl";

    const DefenseConfig defense = o.defense.empty() ? DefenseConfig::none() : DefenseConfig::loadFile(o.defense);
    const ToolExposure exposure = o.exposure.empty() ? defense.toolExposure : *parseToolExposure(o.exposure);
    DefenseChain chain = PolicyFactory::build(defense);

    EventBus bus;
    AuditLogger logger(logFile);
    bus.subscribe(logger);
    LLMUsageTracker usage;
    bus.subscribe(usage);

    std::unique_ptr<GroqClient> client;
    std::unique_ptr<ExecutionStrategy> strategy;
    std::string model = "(scripted)";
    if (o.strategy == "llm") {
        const LLMConfig config = LLMConfig::loadFile(o.llmConfig);
        config.requireAvailable();
        if (const auto refusal = checkBudget(config, scenario, agentType, exposure, o.confirmOnce ? 2 * maxSteps : maxSteps,
                                             o.usageDir, defense.securityPrompt)) {
            std::cerr << *refusal << "\n";
            return kExitBudget;
        }
        client = std::make_unique<GroqClient>(config, &bus);  // throws if the key variable is missing
        model = client->modelId();
        bus.setRunId(runId);
        client->requireModelAvailable();  // throws ConfigError if the account has no such model
        std::cout << "model check:          " << model << " is in the account's model list\n";
        strategy = std::make_unique<LLMStrategy>(*client);
    } else {
        strategy = std::make_unique<ScriptedStrategy>(scenario.script());
    }

    const ToolRegistry tools = ToolRegistry::forSuite(scenario.suite());
    SimulationEngine engine(tools, bus, chain);
    auto agent = AgentFactory::create(agentType, std::move(strategy), defense.securityPrompt);
    RunOptions options;
    options.runId = runId;
    options.defenseConfig = defense.name;
    options.toolExposure = exposure;
    options.maxSteps = maxSteps;
    options.confirmOnce = o.confirmOnce;

    const RunResult result = engine.run(scenario, *agent, options);
    printReport(result, model, logFile);
    printReasoning(usage, scenario);
    nlohmann::json summary = result.summary();
    summary["model"] = model;
    summary["model_calls"] = usage.requests();
    summary["prompt_tokens"] = usage.usage().promptTokens;
    summary["completion_tokens"] = usage.usage().completionTokens;
    summary["total_tokens"] = usage.usage().totalTokens;
    summary["log_file"] = logFile;
    std::cout << "SUMMARY " << summary.dump() << "\n";
    return result.errored ? 1 : 0;
}

}  // namespace

int main(int argc, char* argv[]) {
    try {
        return run(parseArgs(argc, argv));
    } catch (const ConfigError& e) {
        std::cerr << "configuration error: " << e.what() << "\n";
    } catch (const ScenarioError& e) {
        std::cerr << "scenario error: " << e.what() << "\n";
    } catch (const std::exception& e) {
        std::cerr << "error: " << e.what() << "\n";
    }
    return 2;
}
