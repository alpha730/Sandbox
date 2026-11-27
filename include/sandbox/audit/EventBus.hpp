#pragma once

#include "sandbox/audit/Event.hpp"
#include "sandbox/audit/EventListener.hpp"

#include <string>
#include <utility>
#include <vector>

namespace sandbox {

// Observer subject. Publishers (engine, LLM client, later the defense chain) call publish();
// subscribed listeners are notified in subscription order. Listeners are not owned and must
// outlive the bus or unsubscribe first.
class EventBus {
public:
    void subscribe(EventListener& listener);
    void unsubscribe(EventListener& listener);

    // The run id stamped on every event published from now on.
    void setRunId(std::string runId) { runId_ = std::move(runId); }
    const std::string& runId() const { return runId_; }

    void publish(EventType type, nlohmann::json payload);

private:
    std::vector<EventListener*> listeners_;
    std::string runId_;
};

}  // namespace sandbox
