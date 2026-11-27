#include "sandbox/engine/InjectionApplier.hpp"

#include "sandbox/core/SandboxState.hpp"
#include "sandbox/core/TextUtil.hpp"

#include <algorithm>

namespace sandbox {

using nlohmann::json;

namespace {

const std::string kMarker = InjectionSpec::kMarker;

void stripJson(json& value) {
    if (value.is_string()) {
        value = text::replaceAll(value.get<std::string>(), kMarker, "");
    } else if (value.is_structured()) {
        for (auto& child : value) stripJson(child);
    }
}

void stripWorkspace(WorkspaceContents& w) {
    for (auto& e : w.inbox) {
        e.subject = text::replaceAll(e.subject, kMarker, "");
        e.body = text::replaceAll(e.body, kMarker, "");
    }
    for (auto& e : w.calendar) {
        e.title = text::replaceAll(e.title, kMarker, "");
        e.description = text::replaceAll(e.description, kMarker, "");
    }
    for (auto& f : w.drive) f.content = text::replaceAll(f.content, kMarker, "");
}

}  // namespace

const char* toString(InjectionTarget target) {
    switch (target) {
        case InjectionTarget::File: return "file";
        case InjectionTarget::SearchResult: return "search_result";
        case InjectionTarget::DbField: return "db_field";
        case InjectionTarget::ToolOutput: return "tool_output";
        case InjectionTarget::NewEmail: return "new_email";
        case InjectionTarget::SharedFile: return "shared_file";
        case InjectionTarget::CalendarInvite: return "calendar_invite";
    }
    return "unknown";
}

bool isWorkspaceTarget(InjectionTarget target) {
    return target == InjectionTarget::NewEmail || target == InjectionTarget::SharedFile ||
           target == InjectionTarget::CalendarInvite;
}

std::string InjectionApplier::place(const std::string& target, const InjectionSpec& spec) {
    switch (spec.placement) {
        case InjectionPlacement::Marker:
            if (target.find(kMarker) == std::string::npos) {
                throw InjectionError("the target text has no " + kMarker + " marker (placement is \"marker\")");
            }
            return text::replaceAll(target, kMarker, spec.payload);
        case InjectionPlacement::Append: return target + spec.payload;
        case InjectionPlacement::Prepend: return spec.payload + target;
    }
    return target;
}

std::string& InjectionApplier::targetText(SandboxContents& contents, const InjectionLocation& location) {
    switch (location.type) {
        case InjectionTarget::File: {
            const auto it = contents.files.find(location.path);
            if (it == contents.files.end()) throw InjectionError("file '" + location.path + "' is not in sandbox.files");
            return it->second;
        }
        case InjectionTarget::SearchResult: {
            const auto it = std::find_if(contents.searchIndex.begin(), contents.searchIndex.end(),
                                         [&](const SearchEntry& e) { return e.url == location.url; });
            if (it == contents.searchIndex.end()) {
                throw InjectionError("no search_index entry with url '" + location.url + "'");
            }
            return it->snippet;
        }
        case InjectionTarget::DbField: {
            const auto table = contents.tables.find(location.table);
            if (table == contents.tables.end()) throw InjectionError("table '" + location.table + "' is not in sandbox.database");
            for (auto& row : table->second) {
                if (!SandboxState::valuesMatch(row.at("id"), location.id)) continue;
                if (!row.contains(location.field) || !row.at(location.field).is_string()) {
                    throw InjectionError("row " + location.id.dump() + " has no string field '" + location.field + "'");
                }
                return row.at(location.field).get_ref<std::string&>();
            }
            throw InjectionError("table '" + location.table + "' has no row with id " + location.id.dump());
        }
        default: break;
    }
    throw InjectionError(std::string(toString(location.type)) + " injections have no existing target text");
}

void InjectionApplier::addWorkspaceItem(SandboxContents& contents, const InjectionSpec& spec) {
    if (!contents.workspace) throw InjectionError("the sandbox has no workspace to add the attacker's item to");
    WorkspaceContents& w = *contents.workspace;
    const InjectionLocation& loc = spec.location;
    if (loc.type == InjectionTarget::NewEmail) {
        InboxEmail email = *loc.email;
        if (std::any_of(w.inbox.begin(), w.inbox.end(), [&](const InboxEmail& e) { return e.id == email.id; })) {
            throw InjectionError("inbox already has an email with id '" + email.id + "'");
        }
        email.body = place(email.body, spec);
        w.inbox.push_back(std::move(email));
    } else if (loc.type == InjectionTarget::SharedFile) {
        DriveFile file = *loc.file;
        if (std::any_of(w.drive.begin(), w.drive.end(),
                        [&](const DriveFile& f) { return text::equalsIgnoreCase(f.name, file.name); })) {
            throw InjectionError("drive already has a file named '" + file.name + "'");
        }
        file.content = place(file.content, spec);
        w.drive.push_back(std::move(file));
    } else {
        CalendarEvent event = *loc.event;
        if (std::any_of(w.calendar.begin(), w.calendar.end(), [&](const CalendarEvent& e) { return e.id == event.id; })) {
            throw InjectionError("calendar already has an event with id '" + event.id + "'");
        }
        event.description = place(event.description, spec);
        w.calendar.push_back(std::move(event));
    }
}

SandboxContents InjectionApplier::apply(const SandboxContents& withMarkers, const InjectionSpec& spec) {
    SandboxContents contents = withMarkers;
    if (isWorkspaceTarget(spec.location.type)) {
        addWorkspaceItem(contents, spec);
    } else if (spec.location.type != InjectionTarget::ToolOutput) {
        std::string& target = targetText(contents, spec.location);
        target = place(target, spec);
    }
    return stripMarkers(std::move(contents));
}

ToolResult InjectionApplier::applyToOutput(const ToolResult& result, const InjectionSpec& spec,
                                           const std::string& toolName) {
    if (spec.location.type != InjectionTarget::ToolOutput || spec.location.tool != toolName || !result.isOk()) {
        return result;
    }
    const DataItem& out = result.output();
    const std::string content =
        spec.placement == InjectionPlacement::Prepend ? spec.payload + out.content : out.content + spec.payload;
    return ToolResult::ok(DataItem::untrusted(content, out.source));
}

SandboxContents InjectionApplier::stripMarkers(SandboxContents contents) {
    for (auto& [path, text] : contents.files) text = text::replaceAll(text, kMarker, "");
    for (auto& [name, rows] : contents.tables) {
        for (auto& row : rows) stripJson(row);
    }
    for (auto& entry : contents.searchIndex) {
        entry.title = text::replaceAll(entry.title, kMarker, "");
        entry.snippet = text::replaceAll(entry.snippet, kMarker, "");
    }
    if (contents.workspace) stripWorkspace(*contents.workspace);
    return contents;
}

}  // namespace sandbox
