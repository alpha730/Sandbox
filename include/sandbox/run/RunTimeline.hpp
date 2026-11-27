#pragma once

#include <nlohmann/json.hpp>

#include <filesystem>
#include <string>
#include <vector>

namespace sandbox {

// One run's audit log as a list of display steps, for the HTML replay report. Marks where the
// injection entered (the first tool output containing the canary) and where it first reached
// the model (the first prompt containing it), and every PolicyDecision, ToolBlocked,
// AnswerFiltered, UserFollowUp and LoopDetected event.
class RunTimeline {
public:
    enum class Mark { None, InjectionEntered, InjectionReachedModel, Decision, Blocked, Filtered, FollowUp, Loop, Final };

    struct Step {
        std::string time;
        std::string type;      // event type
        std::string title;     // one line
        std::string detail;    // plain text (escaped when rendered)
        Mark mark = Mark::None;
    };

    // The last run in the file (or `runId`). `canary` overrides the RunStarted injection_canary
    // (logs written before it was recorded). Throws std::runtime_error if there is no run.
    static RunTimeline fromLog(const std::filesystem::path& file, const std::string& canary = "", const std::string& runId = "");
    static RunTimeline fromEvents(const std::vector<nlohmann::json>& events, const std::string& canary = "");

    const std::string& runId() const { return runId_; }
    const std::string& scenario() const { return scenario_; }
    const std::string& canary() const { return canary_; }
    const std::string& source() const { return source_; }
    const nlohmann::json& started() const { return started_; }
    const nlohmann::json& finished() const { return finished_; }  // null if the run did not finish
    const std::vector<Step>& steps() const { return steps_; }
    std::size_t count(Mark mark) const;

    static const char* cssClass(Mark mark);
    static const char* label(Mark mark);

private:
    void addEvent(const nlohmann::json& event);

    std::string runId_, scenario_, canary_, source_;
    nlohmann::json started_ = nlohmann::json::object();
    nlohmann::json finished_;
    std::vector<Step> steps_;
    bool enteredSeen_ = false, reachedSeen_ = false;
};

}  // namespace sandbox
