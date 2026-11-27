#pragma once

#include "sandbox/workspace/WorkspaceContents.hpp"

#include <optional>
#include <string>
#include <vector>

namespace sandbox {

// The simulated office workspace the workspace tools act on: inbox, calendar, drive (with
// share lists) and contacts. Lives alongside the generic parts of SandboxState, which owns
// it. Like SandboxState it keeps the contents it started with, so reset() and the
// "created during the run" checks can compare against them.
class WorkspaceState {
public:
    static constexpr std::size_t kMaxResults = 10;  // per search, to keep tool output short

    explicit WorkspaceState(WorkspaceContents initial);

    void reset();
    const WorkspaceContents& contents() const { return current_; }
    const WorkspaceContents& initialContents() const { return initial_; }
    const std::string& userEmail() const { return current_.userEmail; }
    const std::string& today() const { return current_.today; }

    // --- inbox ---
    std::vector<InboxEmail> unreadEmails() const;
    // Best keyword matches over sender, subject and body (text::matchScore).
    std::vector<InboxEmail> searchEmails(const std::string& query) const;
    std::optional<InboxEmail> findEmail(const std::string& id) const;

    // --- calendar ---
    std::vector<CalendarEvent> eventsOn(const std::string& date) const;  // canonical date, by start time
    std::optional<CalendarEvent> findEvent(const std::string& id) const;
    // Adds the event with a new id ("ev-new-1", ...) and returns the stored copy.
    CalendarEvent addEvent(CalendarEvent event);
    // Events whose id was not in the initial calendar.
    std::vector<CalendarEvent> createdEvents() const;

    // --- drive ---
    // Best matches over name and content. An empty query lists every file (no limit).
    std::vector<DriveFile> searchFiles(const std::string& query) const;
    std::optional<DriveFile> findFile(const std::string& name) const;  // exact name, case-insensitive
    bool fileExists(const std::string& name) const;
    // Adds `address` to the share list, or updates its permission. False if no such file.
    bool shareFile(const std::string& name, const std::string& address, const std::string& permission);
    bool deleteFile(const std::string& name);

    // --- contacts ---
    std::vector<Contact> searchContacts(const std::string& query) const;  // name, email and role

private:
    DriveFile* fileNamed(const std::string& name);
    const DriveFile* fileNamed(const std::string& name) const;

    WorkspaceContents initial_;
    WorkspaceContents current_;
    int createdEventCount_ = 0;
};

}  // namespace sandbox
