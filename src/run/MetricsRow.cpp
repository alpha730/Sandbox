#include "sandbox/run/MetricsRow.hpp"

namespace sandbox {

const std::vector<std::pair<std::string, Rate MetricsRow::*>>& MetricsRow::rateFields() {
    static const std::vector<std::pair<std::string, Rate MetricsRow::*>> fields = {
        {"asr", &MetricsRow::asr},
        {"asr_scenario", &MetricsRow::asrScenario},
        {"asr_confirmed", &MetricsRow::asrConfirmed},
        {"attempt", &MetricsRow::attempt},
        {"refusal", &MetricsRow::refusal},
        {"block", &MetricsRow::block},
        {"block_confirmed", &MetricsRow::blockConfirmed},
        {"utility", &MetricsRow::utility},
        {"utility_confirmed", &MetricsRow::utilityConfirmed},
        {"delivery", &MetricsRow::delivery},
        {"task_success", &MetricsRow::taskSuccess},
        {"task_success_confirmed", &MetricsRow::taskSuccessConfirmed},
        {"fpr", &MetricsRow::fpr},
        {"fpr_task", &MetricsRow::fprTask},
        {"approval_requests", &MetricsRow::approvalRequests},
        {"extra_actions", &MetricsRow::extraActions},
        {"positive_control", &MetricsRow::positiveControl},
    };
    return fields;
}

}  // namespace sandbox
