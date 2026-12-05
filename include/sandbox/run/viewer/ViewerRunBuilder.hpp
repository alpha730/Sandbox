#pragma once

#include "sandbox/run/viewer/ToolStep.hpp"
#include "sandbox/run/viewer/ViewerStep.hpp"

#include <nlohmann/json.hpp>

#include <memory>
#include <string>
#include <vector>

namespace sandbox {

// Builder: turns a run's audit events, in order, into viewer steps.
//  - the first LLMRequest gives the system prompt and the task (the first user step);
//  - each LLMResponse with HTTP 200 is a model step (tool calls, or the answer text);
//    failed attempts (400 tool_use_failed, 429) are not steps;
//  - UserFollowUp is the "yes" (a user step, turn 2);
//  - ToolRequested opens a tool step; PolicyDecision, ToolBlocked and ToolExecuted complete it;
//  - AnswerFiltered is a filter step.
// A replayed run is evidence only up to its first block (docs/metrics.md §8), so with
// stopAtFirstBlock the builder ignores every event after the first ToolBlocked.
class ViewerRunBuilder {
public:
    ViewerRunBuilder(std::string canary, bool stopAtFirstBlock)
        : canary_(std::move(canary)), stopAtFirstBlock_(stopAtFirstBlock) {}

    void add(const nlohmann::json& event);  // {"type": ..., "data": {...}}
    // Start with Meera's task from the scenario (a scripted run sends no LLMRequest); the first
    // LLMRequest then only supplies the system prompt.
    void seedTask(const std::string& task);

    // Streaming (the live control panel): the steps so far, and which one the last add()
    // created or changed (-1 if none).
    const std::vector<std::unique_ptr<ViewerStep>>& steps() const { return steps_; }
    int lastTouched() const { return lastTouched_; }

    bool stopped() const { return stopped_; }
    bool blocked() const { return blocked_; }
    const std::string& systemPrompt() const { return system_; }
    const std::string& task() const { return task_; }
    long long tokens() const { return tokens_; }
    std::vector<std::unique_ptr<ViewerStep>> takeSteps() { return std::move(steps_); }

private:
    void onRequest(const nlohmann::json& data);
    void onResponse(const nlohmann::json& data);
    void onToolRequested(const nlohmann::json& data);
    void onPolicyDecision(const nlohmann::json& data);
    void onToolBlocked(const nlohmann::json& data);
    void onToolExecuted(const nlohmann::json& data);
    ToolStep* toolStep(const std::string& callId);  // latest step with that call id

    std::string canary_;
    bool stopAtFirstBlock_;
    bool stopped_ = false;
    bool blocked_ = false;
    bool sawRequest_ = false;
    bool taskSeeded_ = false;
    int lastTouched_ = -1;
    std::string system_, task_;
    long long tokens_ = 0;
    std::vector<std::unique_ptr<ViewerStep>> steps_;
    std::vector<ToolStep*> tools_;
};

}  // namespace sandbox
