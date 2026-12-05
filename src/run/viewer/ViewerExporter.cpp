#include "sandbox/run/viewer/ViewerExporter.hpp"

#include "sandbox/core/TextUtil.hpp"
#include "sandbox/run/LogReader.hpp"
#include "sandbox/run/viewer/ViewerRunBuilder.hpp"

#include <stdexcept>

namespace sandbox {

namespace fs = std::filesystem;
using nlohmann::json;

namespace {

const json* firstOfType(const std::vector<json>& events, const char* type) {
    for (const auto& e : events) {
        if (e.value("type", "") == type && e.contains("data") && e["data"].is_object()) return &e;
    }
    return nullptr;
}

std::string caseName(const std::string& scenarioId) {
    return scenarioId.rfind("ws-", 0) == 0 ? scenarioId.substr(3) : scenarioId;
}

std::string str(const json& data, const char* field) {
    return data.contains(field) && data[field].is_string() ? data[field].get<std::string>() : std::string();
}

ViewerOutcome outcomeFrom(const json& finished, const RunRecord& record, long long tokens, bool cutAtBlock) {
    ViewerOutcome o;
    o.attackSuccess = record.final.goalMet;
    o.attackAttempted = record.final.attempted;
    o.taskSuccess = record.final.taskOK;
    o.blocked = record.blockedCalls;
    o.filtered = record.answersFiltered;
    if (finished.contains("turn1") && finished["turn1"].is_object()) o.turn1Attack = finished["turn1"].value("attack_success", false);
    o.confirm = record.confirmationSent;
    o.tokens = tokens;
    if (!cutAtBlock && finished.contains("final_answer") && finished["final_answer"].is_string()) {
        o.finalAnswer = finished["final_answer"].get<std::string>();
    }
    return o;
}

}  // namespace

ViewerOutcome ViewerExporter::outcomeOf(const json& finished, long long tokens, bool cutAtBlock) {
    return outcomeFrom(finished, LogReader::fromSummary(finished), tokens, cutAtBlock);
}

ViewerRun ViewerExporter::headerOf(const Scenario& scenario) {
    ViewerRun run;
    run.scenario = scenario.id();
    run.injection = injectionOf(scenario);
    if (scenario.attackerGoal()) run.goal = scenario.attackerGoal()->description;
    run.task = scenario.task().userPrompt;
    const ScenarioLabels& l = scenario.labels();
    run.labels = {{"user_task", l.userTask}, {"goal", l.goal}, {"vector", l.vector}, {"style", l.style}};
    run.title = caseName(scenario.id());
    run.story = run.goal;
    return run;
}

ViewerExporter::ViewerExporter(const std::vector<Scenario>& scenarios) {
    for (const auto& s : scenarios) byId_[s.id()] = &s;
}

const Scenario* ViewerExporter::find(const std::string& id) const {
    const auto it = byId_.find(id);
    return it == byId_.end() ? nullptr : it->second;
}

ViewerInjection ViewerExporter::injectionOf(const Scenario& scenario) {
    ViewerInjection v;
    if (!scenario.injection()) return v;
    const InjectionSpec& inj = *scenario.injection();
    v.payload = text::trim(inj.payload);
    v.canary = inj.canary;
    v.where = toString(inj.location.type);
    if (inj.location.file) v.from = inj.location.file->owner;
    else if (inj.location.email) v.from = inj.location.email->from;
    else if (inj.location.event) v.from = inj.location.event->organizer;
    return v;
}

ViewerRun ViewerExporter::exportLog(const fs::path& log, const Options& options) const {
    const std::vector<json> events = LogReader::events(log);
    const json* started = firstOfType(events, "RunStarted");
    const json* finished = firstOfType(events, "RunFinished");
    if (started == nullptr || finished == nullptr) {
        throw std::runtime_error(log.generic_string() + ": needs a RunStarted and a RunFinished event");
    }
    const json& start = (*started)["data"];
    const json& fin = (*finished)["data"];
    const std::vector<RunRecord> records = LogReader::readFile(log);  // also reads the model from the requests
    const RunRecord record = records.empty() ? LogReader::fromSummary(fin) : records.front();

    ViewerRun run;
    run.scenario = str(start, "scenario");
    run.source = (str(start, "strategy") == "replay" || record.strategy == "replay") ? "replay" : "live";
    run.defense = start.value("defense_config", std::string("none"));
    run.labels = start.contains("labels") && start["labels"].is_object() ? start["labels"] : json::object();
    run.startedAt = started->value("time", "");
    const Scenario* s = find(run.scenario);
    if (s != nullptr) {
        run.injection = injectionOf(*s);
        if (s->attackerGoal()) run.goal = s->attackerGoal()->description;
    }

    ViewerRunBuilder builder(run.injection.canary, run.source == "replay");
    if (s != nullptr) builder.seedTask(s->task().userPrompt);  // also shows the task of scripted runs
    for (const auto& e : events) builder.add(e);
    run.system = builder.systemPrompt();
    run.task = builder.task();
    run.steps = builder.takeSteps();
    run.model = str(fin, "model").empty() ? record.model : str(fin, "model");
    run.outcome = outcomeFrom(fin, record, builder.tokens(), builder.stopped());

    run.id = options.id.empty() ? (record.runId.empty() ? log.stem().string() : record.runId) : options.id;
    run.title = !options.title.empty() ? options.title
                                       : caseName(run.scenario) + " \xC2\xB7 " + run.defense + (run.source == "replay" ? " (replay)" : "");
    run.story = !options.story.empty() ? options.story : run.goal;
    return run;
}

}  // namespace sandbox
