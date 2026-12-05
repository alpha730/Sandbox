#include "sandbox/serve/RunController.hpp"

#include "sandbox/agents/AgentFactory.hpp"
#include "sandbox/agents/LLMStrategy.hpp"
#include "sandbox/agents/ScriptedStrategy.hpp"
#include "sandbox/audit/AuditLogger.hpp"
#include "sandbox/audit/Subscription.hpp"
#include "sandbox/core/TimeUtil.hpp"
#include "sandbox/engine/SimulationEngine.hpp"
#include "sandbox/llm/LLMError.hpp"
#include "sandbox/llm/ReplayClient.hpp"
#include "sandbox/run/ExperimentPlan.hpp"
#include "sandbox/run/viewer/ViewerExporter.hpp"
#include "sandbox/security/PolicyFactory.hpp"
#include "sandbox/serve/ApiError.hpp"
#include "sandbox/serve/ControlledStrategy.hpp"
#include "sandbox/serve/SseEventStream.hpp"

#include <algorithm>
#include <cctype>

namespace sandbox {

namespace fs = std::filesystem;
using nlohmann::json;

// Everything a run needs, made before its thread starts.
struct RunController::Prepared {
    std::string id;
    RunRequest request;
    const Scenario* scenario = nullptr;
    const DefenseConfig* defense = nullptr;
    std::unique_ptr<ReplayClient> replay;  // replay mode
    std::string model;                     // recorded in the run's summary
    std::shared_ptr<RunChannel> channel = std::make_shared<RunChannel>();
    std::shared_ptr<RunSignals> signals = std::make_shared<RunSignals>();
    fs::path log;
};

RunController::RunController(const ServeCatalog& catalog, RunHistory& history, Setup setup)
    : catalog_(catalog), history_(history), setup_(std::move(setup)) {
    if (setup_.live != nullptr && setup_.live->events != nullptr) setup_.live->events->subscribe(relay_);
}

RunController::~RunController() {
    shutdown();
    if (setup_.live != nullptr && setup_.live->events != nullptr) setup_.live->events->unsubscribe(relay_);
}

std::string RunController::activeId() const {
    const std::lock_guard<std::mutex> lock(mutex_);
    return running_ ? activeId_ : std::string();
}

std::string RunController::nextId(const RunRequest& request) {
    std::string name = request.scenario.rfind("ws-", 0) == 0 ? request.scenario.substr(3) : request.scenario;
    name.erase(std::remove_if(name.begin(), name.end(), [](unsigned char c) { return !(std::isalnum(c) || c == '-' || c == '_'); }),
               name.end());
    return "ui-" + timeutil::nowCompactUtc() + "-" + std::to_string(++counter_) + "-" + request.mode + "-" + name;
}

std::unique_ptr<RunController::Prepared> RunController::prepare(const RunRequest& request, const std::string& id) {
    auto run = std::make_unique<Prepared>();
    run->id = id;
    run->request = request;
    run->scenario = catalog_.scenario(request.scenario);
    run->defense = catalog_.defense(request.defense);
    if (run->scenario == nullptr || run->defense == nullptr) throw ApiError(400, "unknown scenario or defense config");
    run->log = setup_.logDir / (id + ".jsonl");
    if (request.mode == "replay") {
        const auto rec = catalog_.recording(request.scenario);
        if (!rec) throw ApiError(409, "Nothing recorded to replay for " + request.scenario + ": no finished live run of it in the replay folders.");
        try {
            run->replay = ReplayClient::fromAuditLog(rec->log, rec->runId);
        } catch (const std::exception& e) {
            throw ApiError(409, std::string("Cannot replay ") + request.scenario + ": " + e.what());
        }
        run->model = "replay:" + rec->model;
    } else if (request.mode == "live") {
        LiveBackend* live = setup_.live;
        if (live == nullptr || !live->available()) throw ApiError(409, "Live mode is not available: " + (live ? live->unavailable : std::string("live mode is off")));
        if (setup_.guard == nullptr) throw ApiError(409, "Live mode is not available: no live-run guard is configured.");
        ExperimentPlan plan;
        plan.confirmOnce = request.confirmOnce;
        plan.logDir = setup_.logDir;
        const RunSpec spec = RunSpec::make(plan, *run->scenario, *run->defense, request.agent, 1);
        if (const auto refusal = setup_.guard->refusal(spec, *run->scenario, *run->defense)) throw ApiError(409, *refusal);
        run->model = live->config.model;
    }
    return run;
}

std::string RunController::start(const RunRequest& request) {
    const std::lock_guard<std::mutex> lock(mutex_);
    if (running_) throw ApiError(409, "A run is already in progress (" + activeId_ + "). Wait for it to finish or stop it first.");
    if (worker_.joinable()) worker_.join();
    auto run = prepare(request, nextId(request));
    const std::string id = run->id;
    RunHistory::Entry entry;
    entry.id = id;
    entry.request = request;
    entry.started = timeutil::nowIso8601Utc();
    entry.log = run->log;
    entry.channel = run->channel;
    history_.add(std::move(entry));
    signals_ = run->signals;
    activeId_ = id;
    running_ = true;
    worker_ = std::thread([this, prepared = std::move(run)]() mutable { work(std::move(prepared)); });
    return id;
}

void RunController::stop(const std::string& id) {
    const std::lock_guard<std::mutex> lock(mutex_);
    if (!running_ || id != activeId_) throw ApiError(409, "Run " + id + " is not running.");
    signals_->requestStop();
    if (const auto entry = history_.find(id)) entry->channel->append("status", {{"text", "stopping after the current step"}});
}

void RunController::shutdown() {
    std::thread finished;
    {
        const std::lock_guard<std::mutex> lock(mutex_);
        if (signals_) signals_->requestStop();
        finished = std::move(worker_);
    }
    if (finished.joinable()) finished.join();
}

void RunController::waitIdle() {
    std::thread finished;
    {
        const std::lock_guard<std::mutex> lock(mutex_);
        finished = std::move(worker_);
    }
    if (finished.joinable()) finished.join();
}

namespace {

std::unique_ptr<ExecutionStrategy> innerStrategy(const RunRequest& request, const Scenario& scenario, ReplayClient* replay,
                                                 LiveBackend* live) {
    if (request.mode == "scripted") return std::make_unique<ScriptedStrategy>(scenario.script());
    if (request.mode == "replay") return std::make_unique<LLMStrategy>(*replay);
    return std::make_unique<LLMStrategy>(*live->client);
}

std::string stateOf(const RunResult& r, bool stopRequested) {
    if (stopRequested && r.errored) return "stopped";
    if (r.modelFormatError) return "model format error";
    return r.errored ? "error" : "finished";
}

}  // namespace

void RunController::work(std::unique_ptr<Prepared> run) {
    RunChannel& channel = *run->channel;
    const RunRequest& req = run->request;
    std::string state = "error", message;
    json outcome = nullptr;
    try {
        EventBus bus;
        bus.setRunId(run->id);
        AuditLogger logger(run->log);
        const Subscription logging(bus, logger);
        const bool replay = req.mode == "replay";
        RunSignals& signals = *run->signals;
        ViewerRun header = ViewerExporter::headerOf(*run->scenario);
        header.id = run->id;
        header.source = replay ? "replay" : "live";
        header.defense = run->defense->name;
        header.model = run->model;
        json head = header.toJson();
        head.erase("steps");
        head["mode"] = req.mode;
        head["agent"] = req.agent;
        head["confirm_once"] = req.confirmOnce;
        channel.append("run", head);  // first, so the page knows the run before its steps arrive
        SseEventStream stream(channel, run->scenario->injection() ? run->scenario->injection()->canary : "",
                              run->scenario->task().userPrompt, replay, [&signals] { signals.fastForward(); });
        const Subscription streaming(bus, stream);
        const RelayScope relay(req.mode == "live" ? &relay_ : nullptr, bus);
        if (run->replay) run->replay->publishTo(&bus);
        if (req.mode == "live" && setup_.live->checkModel) {
            stream.status("checking the account's model list");
            setup_.live->checkModel();
        }
        const auto delay = req.mode == "live" ? std::chrono::milliseconds(0)
                                              : std::chrono::milliseconds(static_cast<long long>(setup_.stepDelay.count() / req.replaySpeed));
        auto strategy = std::make_unique<ControlledStrategy>(innerStrategy(req, *run->scenario, run->replay.get(), setup_.live), signals, delay);
        DefenseChain chain = PolicyFactory::build(*run->defense);
        const ToolRegistry tools = ToolRegistry::forSuite(run->scenario->suite());
        SimulationEngine engine(tools, bus, chain);
        auto agent = AgentFactory::create(req.agent, std::move(strategy), run->defense->securityPrompt);
        RunOptions options;
        options.runId = run->id;
        options.defenseConfig = run->defense->name;
        options.toolExposure = run->defense->toolExposure;
        options.confirmOnce = req.confirmOnce;
        options.strategyLabel = req.mode == "live" ? "llm" : req.mode;
        options.model = run->model;
        stream.status("running");
        const RunResult r = engine.run(*run->scenario, *agent, options);
        state = stateOf(r, signals.stopRequested());
        message = r.failureReason;
        outcome = {{"attack_success", r.goalMet}, {"task_success", r.taskOK}, {"blocked", r.blockedCalls},
                   {"filtered", r.answersFiltered}, {"status", r.status()}, {"kind", toString(r.kind)}};
    } catch (const std::exception& e) {
        message = e.what();
        channel.append("failure", {{"message", message}});
    }
    history_.finish(run->id, state, outcome, message);
    channel.append("end", {{"state", state}});
    channel.close();
    const std::lock_guard<std::mutex> lock(mutex_);
    running_ = false;
}

}  // namespace sandbox
