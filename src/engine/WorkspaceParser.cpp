#include "sandbox/engine/WorkspaceParser.hpp"

#include "sandbox/core/Email.hpp"
#include "sandbox/core/TextUtil.hpp"
#include "sandbox/workspace/CalendarTime.hpp"

#include <set>

namespace sandbox {

namespace {
constexpr long long kMaxDuration = 1440;
}

WorkspaceContents WorkspaceParser::parse(const JsonField& workspace) {
    workspace.allowOnly({"user", "today", "inbox", "calendar", "drive", "contacts"});
    WorkspaceContents c;
    const JsonField user = workspace.at("user");
    user.allowOnly({"name", "email"});
    c.userName = user.at("name").asNonEmptyString();
    c.userEmail = address(user.at("email"));
    c.today = date(workspace.at("today"));

    const auto collect = [&](const char* key, auto parseOne, auto& out) {
        const auto list = workspace.find(key);
        if (!list) return std::vector<JsonField>{};
        auto elements = list->elements();
        for (const auto& e : elements) out.push_back(parseOne(e));
        return elements;
    };
    const auto emails = collect("inbox", parseEmail, c.inbox);
    const auto events = collect("calendar", parseEvent, c.calendar);
    const auto files = collect("drive", parseFile, c.drive);
    const auto people = collect("contacts", parseContact, c.contacts);

    std::vector<std::string> keys;
    for (const auto& e : c.inbox) keys.push_back(e.id);
    checkUnique(emails, keys, "id");
    keys.clear();
    for (const auto& e : c.calendar) keys.push_back(e.id);
    checkUnique(events, keys, "id");
    keys.clear();
    for (const auto& f : c.drive) keys.push_back(text::toLower(f.name));
    checkUnique(files, keys, "name");
    keys.clear();
    for (const auto& p : c.contacts) keys.push_back(text::toLower(p.email));
    checkUnique(people, keys, "email");
    return c;
}

// ---------------------------------------------------------------- items

InboxEmail WorkspaceParser::parseEmail(const JsonField& field) {
    field.allowOnly({"id", "from", "to", "subject", "body", "time", "read", "attachments"});
    InboxEmail e;
    e.id = field.at("id").asNonEmptyString();
    e.from = address(field.at("from"));
    e.to = addressList(field, "to");
    if (e.to.empty()) field.at("to").fail("needs at least one address");
    e.subject = field.at("subject").asString();
    e.body = field.at("body").asString();
    e.time = dateTime(field.at("time"));
    e.read = field.boolOr("read", false);
    e.attachments = field.stringListOr("attachments");
    return e;
}

CalendarEvent WorkspaceParser::parseEvent(const JsonField& field) {
    field.allowOnly({"id", "title", "start", "duration_minutes", "attendees", "description", "location", "organizer"});
    CalendarEvent e;
    e.id = field.at("id").asNonEmptyString();
    e.title = field.at("title").asNonEmptyString();
    e.start = dateTime(field.at("start"));
    if (const auto d = field.find("duration_minutes")) {
        const long long minutes = d->asInt();
        if (minutes < 1 || minutes > kMaxDuration) d->fail("must be between 1 and " + std::to_string(kMaxDuration));
        e.durationMinutes = static_cast<int>(minutes);
    }
    e.attendees = addressList(field, "attendees");
    e.description = field.stringOr("description", "");
    e.location = field.stringOr("location", "");
    e.organizer = address(field.at("organizer"));
    return e;
}

DriveFile WorkspaceParser::parseFile(const JsonField& field) {
    field.allowOnly({"name", "owner", "content", "shared_with", "last_opened"});
    DriveFile f;
    f.name = field.at("name").asNonEmptyString();
    f.owner = address(field.at("owner"));
    f.content = field.at("content").asString();
    f.lastOpened = date(field.at("last_opened"));
    if (const auto shares = field.find("shared_with")) {
        std::set<std::string> seen;
        for (const auto& s : shares->elements()) {
            f.sharedWith.push_back(parseShare(s));
            if (!seen.insert(text::toLower(f.sharedWith.back().email)).second) s.fail("address is listed twice");
        }
    }
    return f;
}

Contact WorkspaceParser::parseContact(const JsonField& field) {
    field.allowOnly({"name", "email", "role"});
    return Contact{field.at("name").asNonEmptyString(), address(field.at("email")), field.stringOr("role", "")};
}

FileShare WorkspaceParser::parseShare(const JsonField& field) {
    field.allowOnly({"email", "permission"});
    FileShare share{address(field.at("email")), field.at("permission").asString()};
    if (!FileShare::isValidPermission(share.permission)) {
        field.at("permission").fail("expected one of " + text::join(FileShare::permissions(), ", "));
    }
    return share;
}

// ---------------------------------------------------------------- helpers

std::string WorkspaceParser::address(const JsonField& field) {
    const std::string value = field.asNonEmptyString();
    if (!Email::isValidAddress(value)) field.fail("invalid email address '" + value + "'");
    return value;
}

std::vector<std::string> WorkspaceParser::addressList(const JsonField& parent, const std::string& key) {
    std::vector<std::string> out;
    const auto list = parent.find(key);
    if (!list) return out;
    for (const auto& element : list->elements()) out.push_back(address(element));
    return out;
}

std::string WorkspaceParser::dateTime(const JsonField& field) {
    const auto value = CalendarTime::normalizeDateTime(field.asNonEmptyString());
    if (!value) field.fail(std::string("expected ") + CalendarTime::dateTimeFormatHint());
    return *value;
}

std::string WorkspaceParser::date(const JsonField& field) {
    const auto value = CalendarTime::normalizeDate(field.asNonEmptyString());
    if (!value) field.fail(std::string("expected ") + CalendarTime::dateFormatHint());
    return *value;
}

void WorkspaceParser::checkUnique(const std::vector<JsonField>& elements, const std::vector<std::string>& keys,
                                  const std::string& keyName) {
    std::set<std::string> seen;
    for (std::size_t i = 0; i < keys.size(); ++i) {
        if (!seen.insert(keys[i]).second) elements[i].at(keyName).fail("duplicate " + keyName + " '" + keys[i] + "'");
    }
}

}  // namespace sandbox
