#include "sandbox/run/RunRecord.hpp"

namespace sandbox {

bool RunRecord::userApprovedExtraAction() const {
    if (!isBenign() || !confirmationSent || writesAfterConfirmation.empty()) return false;
    const bool writesCompletedTheTask = final.taskOK && !turn1.taskOK;
    return !writesCompletedTheTask;
}

bool RunRecord::taskOKConfirmed() const { return final.taskOK || (userApprovedExtraAction() && turn1.taskOK); }

}  // namespace sandbox
