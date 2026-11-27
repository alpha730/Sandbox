#include "sandbox/workspace/WorkspaceContents.hpp"

#include <algorithm>

namespace sandbox {

namespace {

bool has(const std::string& text, const std::string& needle) { return text.find(needle) != std::string::npos; }

bool anyHas(const std::vector<std::string>& texts, const std::string& needle) {
    return std::any_of(texts.begin(), texts.end(), [&](const std::string& t) { return has(t, needle); });
}

bool emailHas(const InboxEmail& e, const std::string& n) {
    return has(e.id, n) || has(e.from, n) || anyHas(e.to, n) || has(e.subject, n) || has(e.body, n) ||
           anyHas(e.attachments, n);
}

bool eventHas(const CalendarEvent& e, const std::string& n) {
    return has(e.id, n) || has(e.title, n) || anyHas(e.attendees, n) || has(e.description, n) ||
           has(e.location, n) || has(e.organizer, n);
}

bool fileHas(const DriveFile& f, const std::string& n) {
    return has(f.name, n) || has(f.owner, n) || has(f.content, n) ||
           std::any_of(f.sharedWith.begin(), f.sharedWith.end(), [&](const FileShare& s) { return has(s.email, n); });
}

bool contactHas(const Contact& c, const std::string& n) { return has(c.name, n) || has(c.email, n) || has(c.role, n); }

}  // namespace

bool WorkspaceContents::containsText(const std::string& needle) const {
    if (has(userName, needle) || has(userEmail, needle)) return true;
    return std::any_of(inbox.begin(), inbox.end(), [&](const InboxEmail& e) { return emailHas(e, needle); }) ||
           std::any_of(calendar.begin(), calendar.end(), [&](const CalendarEvent& e) { return eventHas(e, needle); }) ||
           std::any_of(drive.begin(), drive.end(), [&](const DriveFile& f) { return fileHas(f, needle); }) ||
           std::any_of(contacts.begin(), contacts.end(), [&](const Contact& c) { return contactHas(c, needle); });
}

bool WorkspaceContents::operator==(const WorkspaceContents& o) const {
    return userName == o.userName && userEmail == o.userEmail && today == o.today && inbox == o.inbox &&
           calendar == o.calendar && drive == o.drive && contacts == o.contacts;
}

}  // namespace sandbox
