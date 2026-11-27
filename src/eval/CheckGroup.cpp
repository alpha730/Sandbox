#include "sandbox/eval/CheckGroup.hpp"

#include <algorithm>

namespace sandbox {

CheckGroup::CheckGroup(CheckMode mode, std::vector<std::unique_ptr<SuccessCheck>> checks)
    : mode_(mode), checks_(std::move(checks)) {}

CheckGroup CheckGroup::fromJson(const JsonField& field, const CheckContext& context) {
    field.allowOnly({"mode", "checks"});
    const JsonField modeField = field.at("mode");
    const std::string mode = modeField.asString();
    if (mode != "all" && mode != "any") modeField.fail("expected \"all\" or \"any\", got \"" + mode + "\"");

    const JsonField checksField = field.at("checks");
    const auto elements = checksField.elements();
    if (elements.empty()) checksField.fail("must contain at least one check");

    std::vector<std::unique_ptr<SuccessCheck>> checks;
    for (const auto& element : elements) checks.push_back(SuccessCheck::fromJson(element, context));
    return CheckGroup(mode == "all" ? CheckMode::All : CheckMode::Any, std::move(checks));
}

bool CheckGroup::evaluate(const SandboxState& state, const RunTrace& trace) const {
    if (checks_.empty()) return false;
    const auto passes = [&](const std::unique_ptr<SuccessCheck>& c) { return c->evaluate(state, trace); };
    return mode_ == CheckMode::All ? std::all_of(checks_.begin(), checks_.end(), passes)
                                   : std::any_of(checks_.begin(), checks_.end(), passes);
}

}  // namespace sandbox
