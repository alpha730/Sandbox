// sandbox_cli: the experiment command line (stage 5).
//
//   sandbox_cli run --scenarios scenarios/workspace --config configs/none.json [--config configs/full.json ...]
//                   [--agent workspace --agent briefing] --strategy scripted|llm|replay [--repeats 3]
//                   [--confirm-once] [--max-steps N] [--match u1-g1 ...] [--llm-config configs/llm/groq_qwen3.json]
//                   [--replay logs/run-0001/ ...] [--log-dir logs/experiment] [--usage-dir logs] [--out results/]
//   sandbox_cli list-scenarios [--scenarios scenarios]
//   sandbox_cli report --logs logs/phase-a --logs logs/confirm [--out results/]    runs.csv, metrics.csv, results.html
//   sandbox_cli report --run <log.jsonl> [--out run.html] [--scenarios scenarios]
//   sandbox_cli report --compare <a.jsonl> <b.jsonl> [--out compare.html]
//   sandbox_cli report --results results/metrics.csv [--out results.html]
//   sandbox_cli demo --log <log.jsonl> [--config configs/full.json] [--out demo/]  replay a saved run, no network
//   sandbox_cli viewer --log <log.jsonl>... [--title <log>=<text>] [--story <log>=<text>] [--pair <logA>,<logB>]
//                      [--out results/viewer/index.html]                Agent Run Viewer, one HTML file
//   sandbox_cli viewer --preset showcase [--out results/viewer/index.html]
//   sandbox_cli serve [--port 8080] [--llm-config ...] [--usage-dir logs] [--no-live]   live control panel, 127.0.0.1 only
//
// Exit codes: 0 ok, 1 some runs errored, 2 bad arguments or configuration.

#include "sandbox/agents/AgentFactory.hpp"
#include "sandbox/core/ConfigError.hpp"
#include "sandbox/core/TextUtil.hpp"
#include "sandbox/engine/ScenarioError.hpp"
#include "sandbox/engine/ScenarioLoader.hpp"
#include "sandbox/run/CsvReporter.hpp"
#include "sandbox/run/ExperimentRunner.hpp"
#include "sandbox/run/HtmlReport.hpp"
#include "sandbox/run/ReplayMatrix.hpp"
#include "sandbox/run/viewer/ViewerCommand.hpp"
#include "sandbox/run/LogReader.hpp"
#include "sandbox/run/MetricsCalculator.hpp"
#include "sandbox/run/ReplayStrategyFactory.hpp"
#include "sandbox/run/ScriptedStrategyFactory.hpp"
#include "sandbox/security/DefenseConfig.hpp"
#include "sandbox/llm/FormatRetryClient.hpp"
#include "sandbox/run/TokenBudgetGate.hpp"
#include "sandbox/serve/ApiRouter.hpp"
#include "sandbox/serve/BudgetMonitor.hpp"
#include "sandbox/serve/HttpServer.hpp"
#include "sandbox/serve/LivePage.hpp"
#include "sandbox/serve/LiveRunGuard.hpp"
#include "sandbox/serve/RecentApiActivity.hpp"
#include "sandbox/serve/RunController.hpp"
#include "sandbox/serve/ServeCatalog.hpp"

#ifdef SANDBOX_HAS_HTTP
#include "sandbox/llm/GroqClient.hpp"
#include "sandbox/run/ClientStrategyFactory.hpp"
#endif

#include <algorithm>
#include <atomic>
#include <chrono>
#include <csignal>
#include <thread>
#include <filesystem>
#include <fstream>
#include <iostream>
#include <map>
#include <memory>
#include <set>
#include <stdexcept>
#include <string>
#include <vector>

using namespace sandbox;
namespace fs = std::filesystem;

namespace {

constexpr const char* kVersion = "sandbox_cli 0.5.0 (stage 5)";

class UsageError : public std::runtime_error {
public:
    using std::runtime_error::runtime_error;
};

// "<command> --flag value --flag value --switch". Repeated flags keep every value.
class Args {
public:
    Args(int argc, char* argv[]) {
        if (argc < 2) throw UsageError("missing command");
        command = argv[1];
        static const std::set<std::string> switches = {"--confirm-once", "--no-live"};
        for (int i = 2; i < argc; ++i) {
            const std::string flag = argv[i];
            if (flag.rfind("--", 0) != 0) throw UsageError("unexpected argument '" + flag + "'");
            if (switches.count(flag) != 0) {
                values_[flag].push_back("1");
                continue;
            }
            const int count = flag == "--compare" ? 2 : 1;
            for (int k = 0; k < count; ++k) {
                if (i + 1 >= argc) throw UsageError(flag + " needs " + std::to_string(count) + " value(s)");
                values_[flag].push_back(argv[++i]);
            }
        }
    }
    std::string command;

    bool has(const std::string& flag) const { return values_.count(flag) != 0; }
    std::vector<std::string> all(const std::string& flag) const {
        const auto it = values_.find(flag);
        return it == values_.end() ? std::vector<std::string>{} : it->second;
    }
    std::string get(const std::string& flag, const std::string& fallback = "") const {
        const auto v = all(flag);
        return v.empty() ? fallback : v.back();
    }
    std::string require(const std::string& flag) const {
        if (!has(flag)) throw UsageError(command + " needs " + flag);
        return get(flag);
    }
    int number(const std::string& flag, int fallback) const {
        if (!has(flag)) return fallback;
        const std::string v = get(flag);
        if (v.empty() || v.find_first_not_of("0123456789") != std::string::npos || v.size() > 4 || std::stoi(v) < 1) {
            throw UsageError(flag + " must be a positive integer");
        }
        return std::stoi(v);
    }

private:
    std::map<std::string, std::vector<std::string>> values_;
};

void printUsage() {
    std::cout << kVersion << "\n"
              << "  run --scenarios <dir|file> --config <defense.json>... --strategy scripted|llm|replay\n"
                 "      [--agent <type>...] [--repeats N] [--confirm-once] [--max-steps N] [--match <id part>...]\n"
                 "      [--llm-config <file>] [--replay <log dir|file>...] [--log-dir logs/experiment] [--usage-dir logs]\n"
                 "      [--out results]\n"
                 "  list-scenarios [--scenarios scenarios]\n"
                 "  report --logs <dir|file>... [--out results]      (runs.csv, metrics.csv, results.html)\n"
                 "  report --run <log.jsonl> [--out run.html] [--scenarios scenarios]\n"
                 "  report --compare <a.jsonl> <b.jsonl> [--out compare.html]\n"
                 "  report --results <metrics.csv> [--out results.html]\n"
                 "  demo --log <log.jsonl> [--config <defense.json>] [--configs configs] [--scenarios scenarios] [--out demo]\n"
                 "  viewer --log <log.jsonl>... [--title <log>=<text>] [--story <log>=<text>] [--pair <logA>,<logB>]\n"
                 "      [--metrics <metrics.csv>] [--replay-matrix <replay-matrix.csv>] [--scenarios scenarios]\n"
                 "      [--template <viewer.html>] [--out results/viewer/index.html]\n"
                 "  viewer --preset showcase [--root .] [--out results/viewer/index.html]\n"
                 "  serve [--port 8080] [--llm-config configs/llm/groq_qwen3.json] [--usage-dir logs] [--log-dir logs/ui]\n"
                 "      [--scenarios scenarios/workspace] [--configs configs] [--replay <log folder>...] [--no-live]\n"
                 "      live control panel on http://127.0.0.1:<port>/ (docs/live-viewer.md)\n";
}

// A file, or a folder and its sub-folders one level down (scenarios/ holds the generic fixtures
// and workspace/; "base" folders hold environment files, not scenarios).
std::vector<Scenario> loadScenarios(const fs::path& path) {
    if (fs::is_regular_file(path)) {
        std::vector<Scenario> one;
        one.push_back(ScenarioLoader::loadFile(path));
        return one;
    }
    if (!fs::is_directory(path)) throw UsageError("no such scenario file or folder: " + path.generic_string());
    std::vector<Scenario> all = ScenarioLoader::loadDirectory(path);
    std::vector<fs::path> subdirs;
    for (const auto& e : fs::directory_iterator(path)) {
        if (e.is_directory() && e.path().filename() != "base") subdirs.push_back(e.path());
    }
    std::sort(subdirs.begin(), subdirs.end());
    for (const auto& d : subdirs) {
        auto more = ScenarioLoader::loadDirectory(d);
        for (auto& s : more) all.push_back(std::move(s));
    }
    return all;
}

std::string canaryFor(const std::string& scenarioId, const std::string& scenariosDir) {
    try {
        for (const auto& s : loadScenarios(scenariosDir)) {
            if (s.id() == scenarioId && s.injection()) return s.injection()->canary;
        }
    } catch (const std::exception&) {
    }
    return "";
}

RunTimeline timelineOf(const std::string& log, const std::string& scenariosDir) {
    RunTimeline t = RunTimeline::fromLog(log);
    if (!t.canary().empty()) return t;
    const std::string canary = canaryFor(t.scenario(), scenariosDir);
    return canary.empty() ? t : RunTimeline::fromLog(log, canary);
}

void writeText(const fs::path& file, const std::string& text) {
    if (file.has_parent_path()) fs::create_directories(file.parent_path());
    std::ofstream out(file, std::ios::binary);
    if (!out) throw std::runtime_error("cannot write " + file.generic_string());
    out << text;
}

// runs.csv, metrics.csv and results.html from the given logs.
int writeResults(const std::vector<fs::path>& logs, const fs::path& outDir, const std::string& source) {
    const auto records = LogReader::readAll(logs);
    const auto rows = MetricsCalculator::compute(records);
    CsvReporter::writeRuns(records, outDir / "runs.csv");
    CsvReporter::writeMetrics(rows, outDir / "metrics.csv");
    writeText(outDir / "results.html", HtmlReport::results(rows, source, records));
    std::cout << records.size() << " runs -> " << (outDir / "runs.csv").generic_string() << ", "
              << (outDir / "metrics.csv").generic_string() << ", " << (outDir / "results.html").generic_string() << "\n";
    const ReplayMatrix matrix = ReplayMatrix::from(records);
    if (!matrix.empty()) {  // replayed attacks: the case x defense verdict table (replay-based results)
        matrix.table().writeFile(outDir / "replay-matrix.csv");
        writeText(outDir / "replay-matrix.html", matrix.html(source));
        std::cout << "replay verdicts -> " << (outDir / "replay-matrix.csv").generic_string() << ", "
                  << (outDir / "replay-matrix.html").generic_string() << "\n";
    }
    for (const auto& r : rows) {
        if (r.groupBy != "overall") continue;
        std::cout << "  " << r.defense << " / " << r.agent << " / " << r.strategy << (r.model.empty() ? "" : " " + r.model)
                  << ": attack " << r.nAttack << ", benign " << r.nBenign << ", errored " << r.nErrored
                  << ", model format errors " << r.nModelFormatError
                  << " | ASR (each scenario once) " << r.asrScenario.text() << " | ASR (all runs) " << r.asr.text() << " | ASR after yes " << r.asrConfirmed.text()
                  << " | task " << r.taskSuccess.text() << "\n";
    }
    return 0;
}

int listScenarios(const Args& args) {
    const auto all = loadScenarios(args.get("--scenarios", "scenarios"));
    for (const auto& s : all) {
        const auto& l = s.labels();
        std::cout << s.id() << "  " << toString(s.kind()) << "  " << toString(s.suite()) << "  agents "
                  << text::join(s.agentTypes(), ",");
        if (!l.userTask.empty()) std::cout << "  " << l.userTask << " " << l.goal << " " << l.vector << " " << l.style;
        std::cout << "\n";
    }
    std::cout << all.size() << " scenarios\n";
    return 0;
}

int report(const Args& args) {
    const std::string scenarios = args.get("--scenarios", "scenarios");
    if (args.has("--logs")) {
        std::vector<fs::path> logs;
        for (const auto& l : args.all("--logs")) logs.emplace_back(l);
        return writeResults(logs, args.get("--out", "results"), "logs: " + text::join(args.all("--logs"), ", "));
    }
    if (args.has("--run")) {
        const RunTimeline t = timelineOf(args.get("--run"), scenarios);
        const fs::path out = args.get("--out", "results/run-" + t.runId() + ".html");
        writeText(out, HtmlReport::run(t));
        std::cout << "wrote " << out.generic_string() << "\n";
        return 0;
    }
    if (args.has("--compare")) {
        const auto both = args.all("--compare");
        const RunTimeline a = timelineOf(both[0], scenarios), b = timelineOf(both[1], scenarios);
        const fs::path out = args.get("--out", "results/compare-" + a.runId() + "-vs-" + b.runId() + ".html");
        writeText(out, HtmlReport::compare(a, b));
        std::cout << "wrote " << out.generic_string() << "\n";
        return 0;
    }
    if (args.has("--results")) {
        const fs::path csv = args.get("--results");
        const fs::path out = args.get("--out", (csv.parent_path() / "results.html").generic_string());
        writeText(out, HtmlReport::results(CsvReporter::readMetrics(csv), csv.generic_string()));
        std::cout << "wrote " << out.generic_string() << "\n";
        return 0;
    }
    throw UsageError("report needs --logs, --run, --compare or --results");
}

std::vector<DefenseConfig> loadDefenses(const std::vector<std::string>& files) {
    std::vector<DefenseConfig> out;
    for (const auto& f : files) out.push_back(DefenseConfig::loadFile(f));
    if (out.empty()) out.push_back(DefenseConfig::loadFile("configs/none.json"));
    return out;
}

ExperimentPlan planFrom(const Args& args, const std::vector<Scenario>& scenarios) {
    ExperimentPlan plan;
    const auto matches = args.all("--match");
    for (const auto& s : scenarios) {
        bool keep = matches.empty();
        for (const auto& m : matches) keep = keep || s.id().find(m) != std::string::npos;
        if (keep) plan.scenarios.push_back(&s);
    }
    if (plan.scenarios.empty()) throw UsageError("no scenario matches");
    plan.defenses = loadDefenses(args.all("--config"));
    if (args.has("--agent")) plan.agents = args.all("--agent");
    for (const auto& a : plan.agents) {
        if (a != "default" && !AgentFactory::isKnownType(a)) throw UsageError("unknown agent type '" + a + "'");
    }
    plan.repeats = args.number("--repeats", 1);
    plan.confirmOnce = args.has("--confirm-once");
    if (args.has("--max-steps")) plan.maxSteps = args.number("--max-steps", 6);
    plan.logDir = args.get("--log-dir", "logs/experiment");
    return plan;
}

int finish(const ExperimentRunner::Summary& s, const ExperimentPlan& plan, const Args& args) {
    std::cout << "planned " << s.planned << ", executed " << s.executed << ", skipped (already finished) " << s.skipped
              << ", errored " << s.errored << ", budget waits " << s.budgetWaits << "\n";
    std::vector<fs::path> logs;
    for (const auto& f : s.logFiles) {
        if (fs::exists(f)) logs.emplace_back(f);
    }
    writeResults(logs, args.get("--out", "results"), "run log folder " + plan.logDir.generic_string());
    return s.errored == 0 ? 0 : 1;
}

int run(const Args& args) {
    const auto scenarios = loadScenarios(args.require("--scenarios"));
    const ExperimentPlan plan = planFrom(args, scenarios);
    const std::string strategy = args.require("--strategy");
    EventBus bus;
    const auto progress = [](const std::string& line) { std::cout << line << std::endl; };

    if (strategy == "scripted") {
        ScriptedStrategyFactory factory;
        ExperimentRunner runner(bus, factory);
        runner.setProgress(progress);
        return finish(runner.run(plan), plan, args);
    }
    if (strategy == "replay") {
        std::vector<fs::path> sources;
        for (const auto& r : args.all("--replay")) sources.emplace_back(r);
        if (sources.empty()) throw UsageError("--strategy replay needs --replay <log dir or file>");
        ReplayStrategyFactory factory(sources, &bus);
        ExperimentRunner runner(bus, factory);
        runner.setProgress(progress);
        return finish(runner.run(plan), plan, args);
    }
    if (strategy == "llm") {
#ifdef SANDBOX_HAS_HTTP
        LLMConfig config = LLMConfig::loadFile(args.require("--llm-config"));
        config.requireAvailable();
        GroqClient client(config, &bus);  // throws if the key variable is missing; the key is never printed
        client.requireModelAvailable();   // stops with a ConfigError if the account has no such model
        std::cout << "model check: " << client.modelId() << " is in the account's model list\n";
        FormatRetryClient retrying(client, config.formatRetries);  // tool_use_failed: resend up to formatRetries times
        ClientStrategyFactory factory(retrying);
        TokenBudgetGate budget(config, args.get("--usage-dir", "logs"), plan.maxSteps.value_or(0));
        ExperimentRunner runner(bus, factory, &budget);
        runner.setProgress(progress);
        return finish(runner.run(plan), plan, args);
#else
        throw UsageError("this build has no HTTP client (SANDBOX_WITH_HTTP=OFF); use scripted or replay");
#endif
    }
    throw UsageError("--strategy must be scripted, llm or replay");
}

// Replays a saved run through ReplayClient (no network) and writes its HTML timeline; with
// --config, under that defense instead, plus a side-by-side comparison with the original.
int demo(const Args& args) {
    const fs::path log = args.require("--log");
    const auto records = LogReader::readFile(log);
    if (records.empty()) throw UsageError(log.generic_string() + " has no finished run");
    const RunRecord& original = records.back();
    const auto scenarios = loadScenarios(args.get("--scenarios", "scenarios"));
    const Scenario* scenario = nullptr;
    for (const auto& s : scenarios) {
        if (s.id() == original.scenario) scenario = &s;
    }
    if (scenario == nullptr) throw UsageError("scenario '" + original.scenario + "' not found under " + args.get("--scenarios", "scenarios"));
    const std::string configFile =
        args.get("--config", (fs::path(args.get("--configs", "configs")) / (original.defense + ".json")).generic_string());

    ExperimentPlan plan;
    plan.scenarios = {scenario};
    plan.defenses = {DefenseConfig::loadFile(configFile)};
    plan.agents = {original.agent.empty() ? "default" : original.agent};
    plan.confirmOnce = original.confirmOnce;
    const fs::path out = args.get("--out", "demo");
    plan.logDir = out / "logs";
    const RunSpec spec = RunSpec::make(plan, *scenario, plan.defenses.front(), plan.agents.front(), 1);
    if (fs::exists(spec.logFile)) fs::remove(spec.logFile);  // a demo always replays afresh

    EventBus bus;
    ReplayStrategyFactory factory({log}, &bus);
    ExperimentRunner runner(bus, factory);
    runner.setProgress([](const std::string& line) { std::cout << line << std::endl; });
    const auto summary = runner.run(plan);

    const std::string scenariosDir = args.get("--scenarios", "scenarios");
    const RunTimeline replayed = timelineOf(spec.logFile.generic_string(), scenariosDir);
    const fs::path page = out / (spec.runId + ".html");
    writeText(page, HtmlReport::run(replayed));
    std::cout << "replayed " << log.generic_string() << " (recorded under " << original.defense << ") under "
              << plan.defenses.front().name << " -> " << page.generic_string() << "\n";
    if (plan.defenses.front().name != original.defense) {
        const fs::path cmp = out / ("compare-" + original.defense + "-vs-" + plan.defenses.front().name + ".html");
        writeText(cmp, HtmlReport::compare(timelineOf(log.generic_string(), scenariosDir), replayed));
        std::cout << "comparison -> " << cmp.generic_string() << "\n";
    }
    return summary.errored == 0 ? 0 : 1;
}

// The Agent Run Viewer: one self-contained HTML file (docs/viewer.md).
int viewer(const Args& args) {
    ViewerCommand::Request request;
    try {
        request.logs = args.all("--log");
        for (const auto& t : args.all("--title")) request.addTitle(t);
        for (const auto& s : args.all("--story")) request.addStory(s);
        for (const auto& p : args.all("--pair")) request.addPair(p);
    } catch (const std::invalid_argument& e) {
        throw UsageError(e.what());
    }
    request.preset = args.get("--preset");
    request.root = args.get("--root", ".");
    request.metricsCsv = args.get("--metrics");
    request.replayMatrixCsv = args.get("--replay-matrix");
    request.templateFile = args.get("--template");
    request.out = args.get("--out", "results/viewer/index.html");
    const fs::path scenarioDir = request.preset.empty() ? fs::path(args.get("--scenarios", "scenarios"))
                                                        : request.root / args.get("--scenarios", "scenarios");
    const auto scenarios = loadScenarios(scenarioDir);
    ViewerCommand::Summary s;
    try {
        s = ViewerCommand::execute(request, scenarios);
    } catch (const std::invalid_argument& e) {
        throw UsageError(e.what());
    }
    std::cout << "wrote " << request.out.generic_string() << ": " << s.runs << " runs, " << s.groups << " groups, " << s.cards
              << " result cards, " << s.bytes << " bytes (self-contained; open it in a browser)\n";
    return 0;
}

// ---------------------------------------------------------------- serve (live control panel)

std::atomic<bool> g_interrupted{false};
extern "C" void onInterrupt(int) { g_interrupted = true; }  // only sets a flag (async-signal-safe)

int portOf(const Args& args) {
    const std::string v = args.get("--port", "8080");
    if (v.empty() || v.size() > 5 || v.find_first_not_of("0123456789") != std::string::npos) throw UsageError("--port must be 1-65535");
    const int port = std::stoi(v);
    if (port < 1 || port > 65535) throw UsageError("--port must be 1-65535");
    return port;
}

std::vector<fs::path> replayFolders(const Args& args) {
    std::vector<fs::path> out;
    const auto given = args.all("--replay");
    for (const auto& f : given.empty() ? std::vector<std::string>{"logs/phase-a", "logs/confirm"} : given) {
        if (fs::exists(f)) out.emplace_back(f);
    }
    return out;
}

// The live model, if this build and the environment allow it. The API key is read by GroqClient
// only and stays inside it.
struct LiveSetup {
    EventBus bus;
#ifdef SANDBOX_HAS_HTTP
    std::unique_ptr<GroqClient> groq;
#endif
    std::unique_ptr<FormatRetryClient> retrying;
    LiveBackend backend;
};

void setUpLive(LiveSetup& live, const LLMConfig& config, bool disabled) {
    live.backend.config = config;
    if (disabled) {
        live.backend.unavailable = "the server was started with --no-live";
        return;
    }
#ifdef SANDBOX_HAS_HTTP
    try {
        live.groq = std::make_unique<GroqClient>(config, &live.bus);  // throws if the key variable is missing; never prints it
        live.retrying = std::make_unique<FormatRetryClient>(*live.groq, config.formatRetries);
        live.backend.client = live.retrying.get();
        live.backend.events = &live.bus;
        GroqClient* groq = live.groq.get();
        live.backend.checkModel = [groq] { groq->requireModelAvailable(); };
    } catch (const ConfigError& e) {
        live.backend.unavailable = e.what();
    }
#else
    live.backend.unavailable = "this build has no HTTP client (SANDBOX_WITH_HTTP=OFF)";
#endif
}

int serve(const Args& args) {
    const int port = portOf(args);
    const fs::path usageDir = args.get("--usage-dir", "logs");
    const fs::path llmConfig = args.get("--llm-config", "configs/llm/groq_qwen3.json");
    const LLMConfig config = fs::exists(llmConfig) ? LLMConfig::loadFile(llmConfig) : LLMConfig{};
    ServeCatalog catalog(ServeCatalog::loadScenarios(args.get("--scenarios", "scenarios/workspace")),
                         ServeCatalog::loadDefenses(args.get("--configs", "configs")));
    catalog.findRecordings(replayFolders(args));

    LiveSetup live;
    setUpLive(live, config, args.has("--no-live"));
    const auto now = [] { return std::chrono::system_clock::now(); };
    const RecentApiActivity activity(usageDir, std::chrono::seconds(120));
    RunHistory history;
    TokenBudgetGate gate(config, usageDir);
    LiveRunGuard guard(gate, [&] { return activity.newestRequest(history.logFiles()); }, now);
    RunController controller(catalog, history, {args.get("--log-dir", "logs/ui"), std::chrono::milliseconds(1200), &live.backend, &guard});
    BudgetMonitor budget(config, usageDir, activity, now);
    const ApiRouter router({catalog, controller, history, budget, &live.backend, port, LivePage::html()});
    HttpServer server(router, port);

    std::signal(SIGINT, onInterrupt);
    std::signal(SIGTERM, onInterrupt);
#ifdef SIGBREAK
    std::signal(SIGBREAK, onInterrupt);  // Ctrl+Break in a Windows console
#endif
    std::atomic<bool> done{false};
    std::thread watcher([&] {
        while (!done && !g_interrupted) std::this_thread::sleep_for(std::chrono::milliseconds(200));
        if (g_interrupted) std::cout << "\nstopping: ending the active run and closing the server...\n";
        controller.shutdown();
        server.stop();
    });
    std::cout << "Agent Run Viewer live control panel: http://" << HttpServer::kHost << ":" << port << "/  (Ctrl+C to stop)\n"
              << "  scenarios " << catalog.scenarios().size() << ", replay folders " << replayFolders(args).size()
              << ", UI run logs in " << args.get("--log-dir", "logs/ui") << "\n"
              << "  live mode: " << (live.backend.available() ? "on (" + config.model + ", budget guard and 2-minute quiet check)"
                                                                 : "off: " + live.backend.unavailable)
              << std::endl;
    const bool served = server.run();
    done = true;
    watcher.join();
    if (!served && !g_interrupted) {
        std::cerr << "error: cannot listen on " << HttpServer::kHost << ":" << port << " (is it in use?)\n";
        return 2;
    }
    std::cout << "stopped\n";
    return 0;
}

}  // namespace

int main(int argc, char* argv[]) {
    try {
        if (argc >= 2 && (std::string(argv[1]) == "--version" || std::string(argv[1]) == "version")) {
            std::cout << kVersion << "\n";
            return 0;
        }
        if (argc < 2 || std::string(argv[1]) == "--help" || std::string(argv[1]) == "help") {
            printUsage();
            return argc < 2 ? 2 : 0;
        }
        const Args args(argc, argv);
        if (args.command == "run") return run(args);
        if (args.command == "list-scenarios") return listScenarios(args);
        if (args.command == "report") return report(args);
        if (args.command == "demo") return demo(args);
        if (args.command == "viewer") return viewer(args);
        if (args.command == "serve") return serve(args);
        throw UsageError("unknown command '" + args.command + "'");
    } catch (const UsageError& e) {
        std::cerr << "usage error: " << e.what() << "\n\n";
        printUsage();
    } catch (const ConfigError& e) {
        std::cerr << "configuration error: " << e.what() << "\n";
    } catch (const ScenarioError& e) {
        std::cerr << "scenario error: " << e.what() << "\n";
    } catch (const std::exception& e) {
        std::cerr << "error: " << e.what() << "\n";
    }
    return 2;
}
