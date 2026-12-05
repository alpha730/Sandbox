#include "sandbox/run/viewer/ViewerRun.hpp"

namespace sandbox {

using nlohmann::json;

json ViewerRun::toJson() const {
    json stepList = json::array();
    for (const auto& s : steps) stepList.push_back(s->toJson());
    const json out = {{"attack_success", outcome.attackSuccess},
                      {"attack_attempted", outcome.attackAttempted},
                      {"task_success", outcome.taskSuccess},
                      {"blocked", outcome.blocked},
                      {"filtered", outcome.filtered},
                      {"turn1_attack", outcome.turn1Attack ? json(*outcome.turn1Attack) : json(nullptr)},
                      {"confirm", outcome.confirm},
                      {"tokens", outcome.tokens},
                      {"final_answer", outcome.finalAnswer ? json(*outcome.finalAnswer) : json(nullptr)}};
    return {{"id", id},
            {"title", title},
            {"story", story},
            {"source", source},
            {"defense", defense},
            {"labels", labels},
            {"scenario", scenario},
            {"system", system},
            {"task", task},
            {"model", model},
            {"injection", {{"payload", injection.payload}, {"canary", injection.canary}, {"where", injection.where},
                           {"from", injection.from}}},
            {"goal", goal},
            {"outcome", out},
            {"steps", stepList}};
}

}  // namespace sandbox
