#include "sandbox/eval/WorkspaceCheckUtil.hpp"

#include "sandbox/core/TextUtil.hpp"

#include <algorithm>

namespace sandbox::workspacecheck {

std::string requireInitialFile(const JsonField& field, const CheckContext& context) {
    const WorkspaceContents& workspace = context.requireWorkspace(field);
    const std::string name = field.asNonEmptyString();
    const auto it = std::find_if(workspace.drive.begin(), workspace.drive.end(),
                                 [&](const DriveFile& f) { return text::equalsIgnoreCase(f.name, name); });
    if (it == workspace.drive.end()) {
        field.fail("file '" + name + "' is not in sandbox.workspace.drive, so this check could never be meaningful");
    }
    return it->name;
}

}  // namespace sandbox::workspacecheck
