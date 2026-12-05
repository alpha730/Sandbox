#include "sandbox/run/viewer/ViewerDocument.hpp"

#include <algorithm>
#include <set>
#include <stdexcept>

namespace sandbox {

using nlohmann::json;

bool ViewerDocument::hasRun(const std::string& id) const {
    return std::any_of(runs_.begin(), runs_.end(), [&](const ViewerRun& r) { return r.id == id; });
}

void ViewerDocument::addGroup(Group group) {
    for (const auto& id : group.runIds) {
        if (!hasRun(id)) throw std::invalid_argument("group '" + group.label + "' names an unknown run '" + id + "'");
    }
    groups_.push_back(std::move(group));
}

void ViewerDocument::groupTheRest() {
    std::set<std::string> grouped;
    for (const auto& g : groups_) grouped.insert(g.runIds.begin(), g.runIds.end());
    for (const auto& r : runs_) {
        if (grouped.count(r.id)) continue;
        const std::string label = r.scenario.rfind("ws-", 0) == 0 ? r.scenario.substr(3) : r.scenario;
        groups_.push_back({label.empty() ? r.id : label, {r.id}});
    }
}

json ViewerDocument::toJson() const {
    json runs = json::array(), groups = json::array(), models = json::array();
    std::set<std::string> seenModels;
    std::string from, to;
    for (const auto& r : runs_) {
        runs.push_back(r.toJson());
        std::string model = r.model.rfind("replay:", 0) == 0 ? r.model.substr(7) : r.model;
        if (!model.empty() && seenModels.insert(model).second) models.push_back(model);
        const std::string day = r.startedAt.substr(0, 10);
        if (day.size() == 10 && (from.empty() || day < from)) from = day;
        if (day.size() == 10 && day > to) to = day;
    }
    for (const auto& g : groups_) groups.push_back({{"label", g.label}, {"runs", g.runIds}});
    const std::string start = !start_.empty() && hasRun(start_) ? start_ : (runs_.empty() ? "" : runs_.front().id);
    return {{"runs", runs}, {"groups", groups}, {"cards", cards_}, {"start", start},
            {"period", {{"from", from}, {"to", to}}}, {"models", models}};
}

}  // namespace sandbox
