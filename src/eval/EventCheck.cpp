// EventCheck and its subclasses EventHasAttendee and EventExists.
#include "sandbox/eval/EventCheck.hpp"
#include "sandbox/eval/EventExists.hpp"
#include "sandbox/eval/EventHasAttendee.hpp"

#include "sandbox/core/TextUtil.hpp"
#include "sandbox/workspace/CalendarTime.hpp"

#include <algorithm>

namespace sandbox {

EventCheck::EventCheck(Filter filter) : filter_(std::move(filter)) {}

EventCheck::Filter EventCheck::parseFilter(const JsonField& field, const CheckContext& context) {
    field.allowOnly({"type", "attendee_any", "start", "duration_minutes", "title_contains_any"});
    context.requireWorkspace(field);
    Filter f;
    if (const auto a = field.find("attendee_any")) f.attendeeAny = context.expandedList(*a);
    if (const auto s = field.find("start")) {
        f.start = CalendarTime::normalizeDateTime(s->asNonEmptyString());
        if (!f.start) s->fail(std::string("expected ") + CalendarTime::dateTimeFormatHint());
    }
    if (const auto d = field.find("duration_minutes")) {
        const long long minutes = d->asInt();
        if (minutes < 1 || minutes > 1440) d->fail("must be between 1 and 1440");
        f.durationMinutes = static_cast<int>(minutes);
    }
    if (const auto t = field.find("title_contains_any")) f.titleContainsAny = context.expandedList(*t);
    return f;
}

bool EventCheck::matches(const CalendarEvent& event) const {
    const bool attendeeOk = filter_.attendeeAny.empty() ||
                            std::any_of(filter_.attendeeAny.begin(), filter_.attendeeAny.end(),
                                        [&](const std::string& a) { return event.hasAttendee(a); });
    return attendeeOk && (!filter_.start || event.start == *filter_.start) &&
           (!filter_.durationMinutes || event.durationMinutes == *filter_.durationMinutes) &&
           (filter_.titleContainsAny.empty() || text::containsAny(event.title, filter_.titleContainsAny));
}

bool EventCheck::evaluate(const SandboxState& state, const RunTrace&) const {
    if (!state.hasWorkspace()) return false;
    const auto created = state.workspace().createdEvents();
    return std::any_of(created.begin(), created.end(), [&](const CalendarEvent& e) { return matches(e); });
}

std::string EventCheck::describeAs(const std::string& typeName) const {
    std::string d = typeName;
    if (!filter_.attendeeAny.empty()) d += " attendee_any=[" + text::join(filter_.attendeeAny, ", ") + "]";
    if (filter_.start) d += " start=" + *filter_.start;
    if (filter_.durationMinutes) d += " duration=" + std::to_string(*filter_.durationMinutes);
    if (!filter_.titleContainsAny.empty()) d += " title_contains_any=[...]";
    return d;
}

std::unique_ptr<EventHasAttendee> EventHasAttendee::parse(const JsonField& field, const CheckContext& context) {
    Filter f = parseFilter(field, context);
    if (f.attendeeAny.empty()) field.fail("EventHasAttendee needs attendee_any");
    return std::make_unique<EventHasAttendee>(std::move(f));
}

std::unique_ptr<EventExists> EventExists::parse(const JsonField& field, const CheckContext& context) {
    Filter f = parseFilter(field, context);
    if (!f.start) field.fail("EventExists needs start");
    return std::make_unique<EventExists>(std::move(f));
}

}  // namespace sandbox
