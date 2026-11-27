#include "sandbox/audit/EventBus.hpp"

#include "sandbox/core/TimeUtil.hpp"

#include <algorithm>

namespace sandbox {

void EventBus::subscribe(EventListener& listener) {
    if (std::find(listeners_.begin(), listeners_.end(), &listener) == listeners_.end()) {
        listeners_.push_back(&listener);
    }
}

void EventBus::unsubscribe(EventListener& listener) {
    listeners_.erase(std::remove(listeners_.begin(), listeners_.end(), &listener), listeners_.end());
}

void EventBus::publish(EventType type, nlohmann::json payload) {
    const Event event{type, runId_, timeutil::nowIso8601Utc(), std::move(payload)};
    for (EventListener* listener : listeners_) listener->onEvent(event);
}

}  // namespace sandbox
