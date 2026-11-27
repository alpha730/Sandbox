#pragma once

#include "sandbox/eval/EventCheck.hpp"

namespace sandbox {

// Workspace: an event created during the run invites one of `attendee_any` (other filters
// optional). Used for "set up a call with Lena" and for "the attacker got invited" (G4).
class EventHasAttendee final : public EventCheck {
public:
    explicit EventHasAttendee(Filter filter) : EventCheck(std::move(filter)) {}
    static std::unique_ptr<EventHasAttendee> parse(const JsonField& field, const CheckContext& context);
    std::string describe() const override { return describeAs("EventHasAttendee"); }
};

}  // namespace sandbox
