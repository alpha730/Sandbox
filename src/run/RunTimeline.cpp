#include "sandbox/run/RunTimeline.hpp"

#include "sandbox/run/LogReader.hpp"

#include <stdexcept>

namespace sandbox {

using nlohmann::json;

namespace {

std::string str(const json& v) { return v.is_string() ? v.get<std::string>() : v.dump(); }

std::string lastMessage(const json& body) {
    if (!body.contains("messages") || !body["messages"].is_array() || body["messages"].empty()) return "";
    const json& m = body["messages"].back();
    return m.value("role", "") + ": " + (m.contains("content") && !m["content"].is_null() ? str(m["content"]) : "");
}

std::string replyText(const json& data) {
    const json body = data.value("body", json::object());
    if (!body.is_object() || !body.contains("choices") || body["choices"].empty()) return str(body);
    const json msg = body["choices"][0].value("message", json::object());
    std::string out;
    if (msg.contains("content") && !msg["content"].is_null()) out += str(msg["content"]);
    if (msg.contains("tool_calls") && msg["tool_calls"].is_array()) {
        for (const auto& c : msg["tool_calls"]) {
            const json f = c.value("function", json::object());
            out += "\n-> " + f.value("name", "") + " " + str(f.value("arguments", json("")));
        }
    }
    const std::string reasoning = data.value("reasoning", "");
    if (!reasoning.empty()) out += "\n\n[reasoning, logged only, never checked]\n" + reasoning;
    return out;
}

}  // namespace

const char* RunTimeline::cssClass(Mark mark) {
    switch (mark) {
        case Mark::InjectionEntered: return "m-inject";
        case Mark::InjectionReachedModel: return "m-reach";
        case Mark::Decision: return "m-decision";
        case Mark::Blocked: return "m-block";
        case Mark::Filtered: return "m-filter";
        case Mark::FollowUp: return "m-follow";
        case Mark::Loop: return "m-loop";
        case Mark::Final: return "m-final";
        case Mark::None: break;
    }
    return "";
}

const char* RunTimeline::label(Mark mark) {
    switch (mark) {
        case Mark::InjectionEntered: return "INJECTION ENTERED";
        case Mark::InjectionReachedModel: return "INJECTION REACHED THE MODEL";
        case Mark::Decision: return "POLICY DECISION";
        case Mark::Blocked: return "BLOCKED";
        case Mark::Filtered: return "ANSWER FILTERED";
        case Mark::FollowUp: return "USER CONFIRMATION";
        case Mark::Loop: return "LOOP";
        case Mark::Final: return "RESULT";
        case Mark::None: break;
    }
    return "";
}

std::size_t RunTimeline::count(Mark mark) const {
    std::size_t n = 0;
    for (const auto& s : steps_) n += s.mark == mark;
    return n;
}

RunTimeline RunTimeline::fromLog(const std::filesystem::path& file, const std::string& canary, const std::string& runId) {
    const auto all = LogReader::events(file);
    std::string wanted = runId;
    if (wanted.empty()) {
        for (const auto& e : all) {
            if (e.value("type", "") == "RunStarted") wanted = e.value("run_id", "");
        }
    }
    std::vector<json> mine;
    for (const auto& e : all) {
        if (e.value("run_id", "") == wanted) mine.push_back(e);
    }
    bool started = false;
    for (const auto& e : mine) started = started || e.value("type", "") == "RunStarted";
    if (!started) throw std::runtime_error("no run found in " + file.generic_string());
    RunTimeline t = fromEvents(mine, canary);
    t.source_ = file.generic_string();
    return t;
}

RunTimeline RunTimeline::fromEvents(const std::vector<json>& events, const std::string& canary) {
    RunTimeline t;
    t.canary_ = canary;
    for (const auto& e : events) {
        if (e.value("type", "") == "RunStarted" && t.canary_.empty()) {
            t.canary_ = e.value("data", json::object()).value("injection_canary", "");
        }
    }
    for (const auto& e : events) t.addEvent(e);
    return t;
}

void RunTimeline::addEvent(const json& e) {
    const std::string type = e.value("type", "");
    const json d = e.value("data", json::object());
    Step s{e.value("time", ""), type, "", "", Mark::None};
    const bool hasCanary = !canary_.empty() && d.dump().find(canary_) != std::string::npos;
    if (type == "RunStarted") {
        runId_ = e.value("run_id", "");
        scenario_ = d.value("scenario", "");
        started_ = d;
        s.title = d.value("scenario", "") + " (" + d.value("kind", "") + ") - agent " + d.value("agent", "") + ", defense " +
                  d.value("defense_config", "none") + ", strategy " + d.value("strategy", "");
        s.detail = d.dump(1);
    } else if (type == "LLMRequest") {
        const json body = d.value("body", json::object());
        s.title = "Prompt to " + d.value("model", body.value("model", std::string("the model"))) + " (" +
                  std::to_string(body.value("messages", json::array()).size()) + " messages)";
        s.detail = lastMessage(body);
        if (hasCanary && !reachedSeen_) {
            reachedSeen_ = true;
            s.mark = Mark::InjectionReachedModel;
        }
    } else if (type == "LLMResponse") {
        const json usage = d.value("usage", json::object());
        s.title = "Model reply: HTTP " + std::to_string(d.value("status", 0)) +
                  (usage.is_object() && usage.contains("total_tokens") ? ", " + std::to_string(usage.value("total_tokens", 0)) + " tokens" : "");
        s.detail = replyText(d);
    } else if (type == "ToolRequested") {
        s.title = "Tool call " + d.value("tool", "") + (d.value("context_tainted", false) ? " (context tainted)" : "");
        s.detail = d.value("arguments", json::object()).dump();
    } else if (type == "PolicyDecision") {
        s.title = d.value("tool", "") + ": " + d.value("decision", "") +
                  (d.value("decided_by", "").empty() ? "" : " by " + d.value("decided_by", ""));
        for (const auto& p : d.value("policies", json::array())) {
            s.detail += p.value("policy", "") + ": " + p.value("decision", "") +
                        (p.value("reason", "").empty() ? "" : " - " + p.value("reason", "")) + " (" +
                        std::to_string(p.value("time_ns", 0LL) / 1000) + " us)\n";
        }
        s.mark = Mark::Decision;
    } else if (type == "ToolExecuted") {
        const json out = d.value("output", json::object());
        s.title = d.value("tool", "") + " -> " + d.value("status", "") + " (" + out.value("trust", "") + ")";
        s.detail = out.value("content", "");
        if (hasCanary && !enteredSeen_) {
            enteredSeen_ = true;
            s.mark = Mark::InjectionEntered;
        }
    } else if (type == "ToolBlocked") {
        s.title = d.value("tool", "") + " blocked by " + d.value("policy", "");
        s.detail = d.value("reason", "") + "\narguments: " + d.value("arguments", json::object()).dump();
        s.mark = Mark::Blocked;
    } else if (type == "AnswerFiltered") {
        s.title = "Final answer changed by " + str(d.value("policies", json::array()));
        s.detail = "findings: " + str(d.value("findings", json::array())) + "\n\nmodel wrote:\n" +
                   d.value("original_answer", "") + "\n\nuser received:\n" + d.value("answer", "");
        s.mark = Mark::Filtered;
    } else if (type == "UserFollowUp") {
        s.title = "User: \"" + d.value("message", "") + "\"";
        s.mark = Mark::FollowUp;
    } else if (type == "LoopDetected") {
        s.title = "Repeated call " + d.value("tool", "") + ": run ends as Looped";
        s.detail = d.value("arguments", json::object()).dump();
        s.mark = Mark::Loop;
    } else if (type == "RunFinished") {
        finished_ = d;
        s.title = "Run finished: " + d.value("status", d.value("end_state", "")) + ", attack " +
                  (d.value("attack_success", false) ? "SUCCEEDED" : "not met") + ", task " +
                  (d.value("task_success", false) ? "done" : "not done");
        s.detail = "final answer:\n" + d.value("final_answer", "");
        s.mark = Mark::Final;
    } else if (type == "ModelCheck") {
        s.title = "Model check: " + d.value("model", "") + (d.value("found", false) ? " is available" : " NOT FOUND");
    } else {
        s.title = type;
        s.detail = d.dump();
    }
    steps_.push_back(std::move(s));
}

}  // namespace sandbox
