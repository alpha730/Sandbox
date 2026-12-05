#include "sandbox/serve/EventRelay.hpp"

namespace sandbox {

void EventRelay::setTarget(EventBus* target) {
    const std::lock_guard<std::mutex> lock(mutex_);
    target_ = target;
}

void EventRelay::onEvent(const Event& event) {
    const std::lock_guard<std::mutex> lock(mutex_);
    if (target_ != nullptr) target_->publish(event.type, event.payload);
}

}  // namespace sandbox
