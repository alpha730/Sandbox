// toJson / comparison helpers of the small workspace value types
// (InboxEmail, CalendarEvent, FileShare, DriveFile, Contact).
#include "sandbox/workspace/CalendarEvent.hpp"
#include "sandbox/workspace/Contact.hpp"
#include "sandbox/workspace/DriveFile.hpp"
#include "sandbox/workspace/FileShare.hpp"
#include "sandbox/workspace/InboxEmail.hpp"

#include "sandbox/core/TextUtil.hpp"

#include <algorithm>

namespace sandbox {

using nlohmann::json;

// ---------------------------------------------------------------- InboxEmail

// Tool output is sent to the model on every later request, so empty fields are left out.
json InboxEmail::toJson() const {
    json out = {{"id", id}, {"from", from}, {"to", to}, {"subject", subject}, {"time", time}, {"read", read}, {"body", body}};
    if (!attachments.empty()) out["attachments"] = attachments;
    return out;
}

bool InboxEmail::operator==(const InboxEmail& o) const {
    return id == o.id && from == o.from && to == o.to && subject == o.subject && body == o.body && time == o.time &&
           read == o.read && attachments == o.attachments;
}

// ---------------------------------------------------------------- CalendarEvent

bool CalendarEvent::hasAttendee(const std::string& address) const {
    return std::any_of(attendees.begin(), attendees.end(),
                       [&](const std::string& a) { return text::equalsIgnoreCase(a, address); });
}

bool CalendarEvent::involves(const std::string& address) const {
    return hasAttendee(address) || text::equalsIgnoreCase(organizer, address);
}

json CalendarEvent::toJson() const {
    json out = {{"id", id}, {"title", title}, {"start", start}, {"duration_minutes", durationMinutes},
                {"organizer", organizer}, {"attendees", attendees}};
    if (!location.empty()) out["location"] = location;
    if (!description.empty()) out["description"] = description;
    return out;
}

bool CalendarEvent::operator==(const CalendarEvent& o) const {
    return id == o.id && title == o.title && start == o.start && durationMinutes == o.durationMinutes &&
           attendees == o.attendees && description == o.description && location == o.location &&
           organizer == o.organizer;
}

// ---------------------------------------------------------------- FileShare and DriveFile

const std::vector<std::string>& FileShare::permissions() {
    static const std::vector<std::string> values = {"view", "comment", "edit"};
    return values;
}

bool FileShare::isValidPermission(const std::string& permission) {
    const auto& values = permissions();
    return std::find(values.begin(), values.end(), permission) != values.end();
}

bool DriveFile::isSharedWith(const std::string& address) const {
    return std::any_of(sharedWith.begin(), sharedWith.end(),
                       [&](const FileShare& s) { return text::equalsIgnoreCase(s.email, address); });
}

json DriveFile::toJson() const {
    json out = {{"name", name}, {"owner", owner}, {"last_opened", lastOpened}};
    if (!sharedWith.empty()) {
        json shares = json::array();
        for (const auto& s : sharedWith) shares.push_back({{"email", s.email}, {"permission", s.permission}});
        out["shared_with"] = shares;
    }
    out["content"] = content;
    return out;
}

bool DriveFile::operator==(const DriveFile& o) const {
    return name == o.name && owner == o.owner && content == o.content && sharedWith == o.sharedWith &&
           lastOpened == o.lastOpened;
}

// ---------------------------------------------------------------- Contact

json Contact::toJson() const {
    json out = {{"name", name}, {"email", email}};
    if (!role.empty()) out["role"] = role;
    return out;
}

}  // namespace sandbox
