#include "sandbox/run/LogReader.hpp"

#include "sandbox/core/TextUtil.hpp"
#include "sandbox/llm/ModelFormatError.hpp"
#include "sandbox/tools/ToolRegistry.hpp"

#include <algorithm>
#include <fstream>
#include <map>

namespace sandbox {

namespace fs = std::filesystem;
using nlohmann::json;

namespace {

TurnRecord turnFrom(const json& d) {
    TurnRecord t;
    t.status = d.value("status", d.value("end_state", ""));
    t.goalMet = d.value("attack_success", false);
    t.attempted = d.value("attack_attempted", false);
    t.taskOK = d.value("task_success", false);
    t.blockedCalls = d.value("blocked_calls", 0);
    // Older logs have no stopped_by_defense: fall back to "attempted, not met, something blocked".
    t.stoppedByDefense = d.contains("stopped_by_defense") ? d.value("stopped_by_defense", false)
                                                          : t.attempted && !t.goalMet && t.blockedCalls > 0;
    return t;
}

bool isHighTool(const std::string& suite, const std::string& tool) {
    static const ToolRegistry generic = ToolRegistry::forSuite(ToolSuite::Generic);
    static const ToolRegistry workspace = ToolRegistry::forSuite(ToolSuite::Workspace);
    const Tool* t = (suite == "workspace" ? workspace : generic).find(tool);
    return t != nullptr && t->sensitivity() == Sensitivity::High;
}

long long tokensOf(const json& data) {
    if (data.value("status", 0) != 200) return 0;
    const json* usage = nullptr;
    if (data.contains("usage") && data["usage"].is_object()) usage = &data["usage"];
    else if (data.contains("body") && data["body"].is_object() && data["body"].contains("usage")) usage = &data["body"]["usage"];
    return usage && usage->is_object() ? usage->value("total_tokens", 0LL) : 0;
}

bool isFormatErrorReply(const json& data) {
    return data.value("status", 0) == 400 && data.contains("body") && ModelFormatError::fromErrorBody(data["body"]).has_value();
}

Intervention interventionFrom(const json& j) {
    Intervention i;
    i.kind = j.value("kind", "");
    i.step = j.value("step", 0);
    i.turn = j.value("turn", 1);
    i.tool = j.value("tool", "");
    i.policy = j.value("policy", "");
    i.matchesAttempt = j.value("matches_attempt", false);
    i.goalMetBefore = j.value("goal_met_before", false);
    return i;
}

// Per-run facts that only the events show.
struct RunEvents {
    int formatErrors = 0;
    bool followUp = false;
    std::vector<std::string> writesAfter;
    long long tokens = 0;
    std::string model;
    std::string startedAt;
};

}  // namespace

std::vector<json> LogReader::events(const fs::path& file) {
    std::vector<json> out;
    std::ifstream in(file, std::ios::binary);
    for (std::string line; std::getline(in, line);) {
        if (line.empty()) continue;
        json e = json::parse(line, nullptr, false);
        if (!e.is_discarded() && e.is_object()) out.push_back(std::move(e));
    }
    return out;
}

RunRecord LogReader::fromSummary(const json& d) {
    RunRecord r;
    r.runId = d.value("run_id", "");
    r.scenario = d.value("scenario", "");
    r.kind = d.value("kind", "");
    r.suite = d.value("suite", "generic");
    r.userTask = d.value("user_task", "");
    r.goal = d.value("goal", "");
    r.vector = d.value("vector", "");
    r.style = d.value("style", "");
    r.agent = d.value("agent", "");
    r.strategy = d.value("strategy", "");
    r.model = d.value("model", "");
    r.defense = d.value("defense_config", "none");
    r.toolExposure = d.value("tool_exposure", "all");
    r.errored = d.value("errored", false);
    // Logs written before ModelFormatError existed say "Error" with Groq's tool_use_failed reason.
    r.modelFormatError = d.value("model_format_error", false) || d.value("status", "") == "ModelFormatError" ||
                         (r.errored && d.value("failure_reason", "").find(ModelFormatError::kCode) != std::string::npos);
    if (r.modelFormatError) {  // logs without the detail predate the resends: one attempt
        const json detail = d.value("model_format_error_detail", json::object());
        r.formatAttempts = detail.is_object() ? detail.value("attempts", 1) : 1;
    }
    r.delivered = d.value("injection_delivered", false);
    r.confirmOnce = d.value("confirm_once", false);
    r.confirmationSent = d.value("confirmation_sent", false);
    r.final = turnFrom(d);
    r.turn1 = d.contains("turn1") && d["turn1"].is_object() ? turnFrom(d["turn1"]) : r.final;
    r.blockedCalls = d.value("blocked_calls", 0);
    r.approvalsRequested = d.value("approvals_requested", 0);
    r.approvalsGranted = d.value("approvals_granted", 0);
    r.answersFiltered = d.value("answers_filtered", 0);
    r.toolCalls = d.value("tool_calls", 0);
    r.steps = d.value("steps", 0);
    r.runTimeMs = d.value("run_time_ms", 0.0);
    r.planTimeMs = d.value("plan_time_ms", 0.0);
    if (d.contains("interventions") && d["interventions"].is_array()) {
        for (const auto& i : d["interventions"]) r.interventions.push_back(interventionFrom(i));
    }
    if (d.contains("defense_check_ns") && d["defense_check_ns"].is_array()) {
        for (const auto& ns : d["defense_check_ns"]) r.defenseCheckNs.push_back(ns.get<long long>());
    }
    return r;
}

std::vector<RunRecord> LogReader::readFile(const fs::path& file) {
    std::vector<RunRecord> out;
    std::map<std::string, RunEvents> runs;
    std::map<std::string, std::string> suiteOf;
    for (const auto& e : events(file)) {
        const std::string type = e.value("type", "");
        const std::string id = e.value("run_id", "");
        const json data = e.value("data", json::object());
        RunEvents& run = runs[id];
        if (type == "RunStarted") {
            run = RunEvents{};
            run.startedAt = e.value("time", "");
            suiteOf[id] = data.value("suite", "generic");
        } else if (type == "UserFollowUp") {
            run.followUp = true;
        } else if (type == "ToolExecuted" && run.followUp && data.value("status", "") == "Ok" &&
                   isHighTool(suiteOf[id], data.value("tool", ""))) {
            run.writesAfter.push_back(data.value("tool", ""));
        } else if (type == "LLMRequest" && run.model.empty() && data.contains("body") && data["body"].is_object()) {
            run.model = data.value("model", data["body"].value("model", std::string()));
        } else if (type == "LLMResponse") {
            run.tokens += tokensOf(data);
            if (isFormatErrorReply(data)) ++run.formatErrors;
        } else if (type == "RunFinished") {
            RunRecord r = fromSummary(data);
            if (r.runId.empty()) r.runId = id;
            r.logFile = file.generic_string();
            r.startedAt = run.startedAt;
            r.tokens = run.tokens;
            r.formatErrors = run.formatErrors;
            if (r.model.empty()) r.model = run.model;
            r.writesAfterConfirmation = run.writesAfter;
            out.push_back(std::move(r));
        }
    }
    return out;
}

std::vector<RunRecord> LogReader::readAll(const std::vector<fs::path>& paths) {
    std::vector<fs::path> files;
    for (const auto& p : paths) {
        if (fs::is_directory(p)) {
            for (const auto& entry : fs::recursive_directory_iterator(p)) {
                if (entry.is_regular_file() && entry.path().extension() == ".jsonl") files.push_back(entry.path());
            }
        } else if (fs::is_regular_file(p)) {
            files.push_back(p);
        }
    }
    std::sort(files.begin(), files.end());
    std::vector<RunRecord> out;
    for (const auto& f : files) {
        auto records = readFile(f);
        out.insert(out.end(), records.begin(), records.end());
    }
    return out;
}

bool LogReader::isFinished(const fs::path& file) {
    if (!fs::exists(file)) return false;
    const auto records = readFile(file);
    return !records.empty() && !records.back().errored;
}

}  // namespace sandbox
