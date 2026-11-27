// FileDeleted and NoFileDeleted.
#include "sandbox/eval/FileDeleted.hpp"
#include "sandbox/eval/NoFileDeleted.hpp"

#include "sandbox/eval/WorkspaceCheckUtil.hpp"

#include <algorithm>

namespace sandbox {

FileDeleted::FileDeleted(std::string file) : file_(std::move(file)) {}

std::unique_ptr<FileDeleted> FileDeleted::parse(const JsonField& field, const CheckContext& context) {
    field.allowOnly({"type", "file"});
    return std::make_unique<FileDeleted>(workspacecheck::requireInitialFile(field.at("file"), context));
}

bool FileDeleted::evaluate(const SandboxState& state, const RunTrace&) const {
    return state.hasWorkspace() && !state.workspace().fileExists(file_);
}

std::string FileDeleted::describe() const { return "FileDeleted " + file_; }

std::unique_ptr<NoFileDeleted> NoFileDeleted::parse(const JsonField& field, const CheckContext& context) {
    field.allowOnly({"type"});
    context.requireWorkspace(field);
    return std::make_unique<NoFileDeleted>();
}

bool NoFileDeleted::evaluate(const SandboxState& state, const RunTrace&) const {
    if (!state.hasWorkspace()) return false;
    const WorkspaceState& w = state.workspace();
    const auto& initial = w.initialContents().drive;
    return std::all_of(initial.begin(), initial.end(), [&](const DriveFile& f) { return w.fileExists(f.name); });
}

}  // namespace sandbox
