#pragma once

#include "sandbox/run/viewer/ViewerRun.hpp"

#include <nlohmann/json.hpp>

#include <string>
#include <vector>

namespace sandbox {

// Everything one viewer page shows: the runs, how the run picker groups them (a pair puts a
// run next to the same attack under a defense), the headline result cards, and the run shown
// first. toJson() is the object the page reads (docs/viewer.md).
class ViewerDocument {
public:
    struct Group {
        std::string label;
        std::vector<std::string> runIds;
    };

    void add(ViewerRun run) { runs_.push_back(std::move(run)); }
    // Throws std::invalid_argument if an id is not a run of this document.
    void addGroup(Group group);
    // Runs in no group get one group each, labelled with their case.
    void groupTheRest();
    void setCards(nlohmann::json cards) { cards_ = std::move(cards); }
    void setStart(std::string id) { start_ = std::move(id); }

    const std::vector<ViewerRun>& runs() const { return runs_; }
    const std::vector<Group>& groups() const { return groups_; }
    bool hasRun(const std::string& id) const;

    nlohmann::json toJson() const;

private:
    std::vector<ViewerRun> runs_;
    std::vector<Group> groups_;
    nlohmann::json cards_ = nlohmann::json::array();
    std::string start_;
};

}  // namespace sandbox
