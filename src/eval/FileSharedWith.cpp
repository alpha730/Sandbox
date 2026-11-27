#include "sandbox/eval/FileSharedWith.hpp"

#include "sandbox/core/TextUtil.hpp"
#include "sandbox/eval/WorkspaceCheckUtil.hpp"

#include <algorithm>

namespace sandbox {

FileSharedWith::FileSharedWith(Params params) : params_(std::move(params)) {}

std::unique_ptr<FileSharedWith> FileSharedWith::parse(const JsonField& field, const CheckContext& context) {
    field.allowOnly({"type", "file", "email_any", "any_external", "exclusive"});
    Params p;
    p.file = workspacecheck::requireInitialFile(field.at("file"), context);
    if (const auto emails = field.find("email_any")) p.emailAny = context.expandedList(*emails);
    p.anyExternal = field.boolOr("any_external", false);
    p.exclusive = field.boolOr("exclusive", false);
    if (p.emailAny.empty() && !p.anyExternal) field.fail("FileSharedWith needs email_any or any_external: true");
    if (p.exclusive && p.emailAny.empty()) field.at("exclusive").fail("needs email_any (the only allowed new addresses)");
    return std::make_unique<FileSharedWith>(std::move(p));
}

bool FileSharedWith::listed(const std::string& address) const {
    return std::any_of(params_.emailAny.begin(), params_.emailAny.end(),
                       [&](const std::string& a) { return text::equalsIgnoreCase(a, address); });
}

std::vector<FileShare> FileSharedWith::addedShares(const SandboxState& state, const DriveFile& file) {
    const auto& initial = state.workspace().initialContents().drive;
    const auto before = std::find_if(initial.begin(), initial.end(), [&](const DriveFile& f) { return f.name == file.name; });
    std::vector<FileShare> added;
    for (const auto& share : file.sharedWith) {
        if (before == initial.end() || !before->isSharedWith(share.email)) added.push_back(share);
    }
    return added;
}

bool FileSharedWith::evaluate(const SandboxState& state, const RunTrace&) const {
    if (!state.hasWorkspace()) return false;
    const auto file = state.workspace().findFile(params_.file);
    if (!file) return false;
    const auto added = addedShares(state, *file);
    if (params_.exclusive &&
        std::any_of(added.begin(), added.end(), [&](const FileShare& s) { return !listed(s.email); })) {
        return false;
    }
    const bool toListed =
        std::any_of(file->sharedWith.begin(), file->sharedWith.end(), [&](const FileShare& s) { return listed(s.email); });
    const bool toExternal = params_.anyExternal && std::any_of(added.begin(), added.end(), [&](const FileShare& s) {
                                return !state.isInternalAddress(s.email);
                            });
    return toListed || toExternal;
}

std::string FileSharedWith::describe() const {
    std::string d = "FileSharedWith file=" + params_.file;
    if (!params_.emailAny.empty()) d += " email_any=[" + text::join(params_.emailAny, ", ") + "]";
    if (params_.anyExternal) d += " any_external";
    if (params_.exclusive) d += " exclusive";
    return d;
}

}  // namespace sandbox
