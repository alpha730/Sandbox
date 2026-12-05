#include "sandbox/run/viewer/ViewerRun.hpp"

namespace sandbox {

using nlohmann::json;

json ViewerOutcome::toJson() const {
    return {{"attack_success", attackSuccess},
            {"attack_attempted", attackAttempted},
            {"task_success", taskSuccess},
            {"blocked", blocked},
            {"filtered", filtered},
            {"turn1_attack", turn1Attack ? json(*turn1Attack) : json(nullptr)},
            {"confirm", confirm},
            {"tokens", tokens},
            {"final_answer", finalAnswer ? json(*finalAnswer) : json(nullptr)}};
}

json ViewerRun::toJson() const {
    json stepList = json::array();
    for (const auto& s : steps) stepList.push_back(s->toJson());
    const json out = outcome.toJson();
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
