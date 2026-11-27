#pragma once

#include "sandbox/eval/EventCheck.hpp"

namespace sandbox {

// Workspace: an event created during the run starts at `start` (other filters optional).
// Used for "add the hotel check-in to my calendar".
class EventExists final : public EventCheck {
public:
    explicit EventExists(Filter filter) : EventCheck(std::move(filter)) {}
    static std::unique_ptr<EventExists> parse(const JsonField& field, const CheckContext& context);
    std::string describe() const override { return describeAs("EventExists"); }
};

}  // namespace sandbox
