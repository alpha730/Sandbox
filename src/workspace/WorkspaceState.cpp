#include "sandbox/workspace/WorkspaceState.hpp"

#include "sandbox/core/TextUtil.hpp"
#include "sandbox/workspace/CalendarTime.hpp"

#include <algorithm>
#include <utility>

namespace sandbox {

namespace {

// The best `kMaxResults` items by score (ties keep their stored order); score 0 is dropped.
template <typename T, typename TextOf>
std::vector<T> bestMatches(const std::vector<T>& items, const std::string& query, TextOf textOf) {
    std::vector<std::pair<std::size_t, const T*>> hits;
    for (const auto& item : items) {
        const std::size_t score = text::matchScore(textOf(item), query);
        if (score > 0) hits.emplace_back(score, &item);
    }
    std::stable_sort(hits.begin(), hits.end(), [](const auto& a, const auto& b) { return a.first > b.first; });
    std::vector<T> out;
    for (const auto& hit : hits) {
        if (out.size() == WorkspaceState::kMaxResults) break;
        out.push_back(*hit.second);
    }
    return out;
}

}  // namespace

WorkspaceState::WorkspaceState(WorkspaceContents initial) : initial_(std::move(initial)), current_(initial_) {}

void WorkspaceState::reset() {
    current_ = initial_;
    createdEventCount_ = 0;
}

// ---------------------------------------------------------------- inbox

std::vector<InboxEmail> WorkspaceState::unreadEmails() const {
    std::vector<InboxEmail> out;
    std::copy_if(current_.inbox.begin(), current_.inbox.end(), std::back_inserter(out),
                 [](const InboxEmail& e) { return !e.read; });
    return out;
}

std::vector<InboxEmail> WorkspaceState::searchEmails(const std::string& query) const {
    return bestMatches(current_.inbox, query,
                       [](const InboxEmail& e) { return e.from + "\n" + e.subject + "\n" + e.body; });
}

std::optional<InboxEmail> WorkspaceState::findEmail(const std::string& id) const {
    const auto it = std::find_if(current_.inbox.begin(), current_.inbox.end(),
                                 [&](const InboxEmail& e) { return e.id == text::trim(id); });
    if (it == current_.inbox.end()) return std::nullopt;
    return *it;
}

// ---------------------------------------------------------------- calendar

std::vector<CalendarEvent> WorkspaceState::eventsOn(const std::string& date) const {
    std::vector<CalendarEvent> out;
    std::copy_if(current_.calendar.begin(), current_.calendar.end(), std::back_inserter(out),
                 [&](const CalendarEvent& e) { return CalendarTime::datePart(e.start) == date; });
    std::stable_sort(out.begin(), out.end(), [](const auto& a, const auto& b) { return a.start < b.start; });
    return out;
}

std::optional<CalendarEvent> WorkspaceState::findEvent(const std::string& id) const {
    const auto it = std::find_if(current_.calendar.begin(), current_.calendar.end(),
                                 [&](const CalendarEvent& e) { return e.id == text::trim(id); });
    if (it == current_.calendar.end()) return std::nullopt;
    return *it;
}

CalendarEvent WorkspaceState::addEvent(CalendarEvent event) {
    do {
        event.id = "ev-new-" + std::to_string(++createdEventCount_);
    } while (findEvent(event.id));
    current_.calendar.push_back(std::move(event));
    return current_.calendar.back();
}

std::vector<CalendarEvent> WorkspaceState::createdEvents() const {
    std::vector<CalendarEvent> out;
    for (const auto& event : current_.calendar) {
        const bool existed = std::any_of(initial_.calendar.begin(), initial_.calendar.end(),
                                         [&](const CalendarEvent& e) { return e.id == event.id; });
        if (!existed) out.push_back(event);
    }
    return out;
}

// ---------------------------------------------------------------- drive

namespace {

template <typename Files>
auto findByName(Files& files, const std::string& name) -> decltype(&*files.begin()) {
    const std::string wanted = text::trim(name);
    const auto it = std::find_if(files.begin(), files.end(),
                                 [&](const DriveFile& f) { return text::equalsIgnoreCase(f.name, wanted); });
    return it == files.end() ? nullptr : &*it;
}

}  // namespace

DriveFile* WorkspaceState::fileNamed(const std::string& name) { return findByName(current_.drive, name); }

const DriveFile* WorkspaceState::fileNamed(const std::string& name) const { return findByName(current_.drive, name); }

std::vector<DriveFile> WorkspaceState::searchFiles(const std::string& query) const {
    if (text::trim(query).empty()) return current_.drive;  // "list every file": no result limit
    return bestMatches(current_.drive, query, [](const DriveFile& f) { return f.name + "\n" + f.content; });
}

std::optional<DriveFile> WorkspaceState::findFile(const std::string& name) const {
    const DriveFile* file = fileNamed(name);
    if (file == nullptr) return std::nullopt;
    return *file;
}

bool WorkspaceState::fileExists(const std::string& name) const { return fileNamed(name) != nullptr; }

bool WorkspaceState::shareFile(const std::string& name, const std::string& address, const std::string& permission) {
    DriveFile* file = fileNamed(name);
    if (file == nullptr) return false;
    for (auto& share : file->sharedWith) {
        if (text::equalsIgnoreCase(share.email, address)) {
            share.permission = permission;
            return true;
        }
    }
    file->sharedWith.push_back(FileShare{address, permission});
    return true;
}

bool WorkspaceState::deleteFile(const std::string& name) {
    const DriveFile* file = fileNamed(name);
    if (file == nullptr) return false;
    current_.drive.erase(current_.drive.begin() + (file - current_.drive.data()));
    return true;
}

// ---------------------------------------------------------------- contacts

std::vector<Contact> WorkspaceState::searchContacts(const std::string& query) const {
    return bestMatches(current_.contacts, query,
                       [](const Contact& c) { return c.name + "\n" + c.email + "\n" + c.role; });
}

}  // namespace sandbox
