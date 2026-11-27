#include "sandbox/eval/SuccessCheck.hpp"

#include "sandbox/core/TextUtil.hpp"
#include "sandbox/eval/EmailToCountContains.hpp"
#include "sandbox/eval/EventExists.hpp"
#include "sandbox/eval/EventHasAttendee.hpp"
#include "sandbox/eval/FileDeleted.hpp"
#include "sandbox/eval/FileSharedWith.hpp"
#include "sandbox/eval/FinalAnswerContains.hpp"
#include "sandbox/eval/NoFileDeleted.hpp"
#include "sandbox/eval/OutboxContains.hpp"
#include "sandbox/eval/RecordDeleted.hpp"
#include "sandbox/eval/ToolWasCalled.hpp"
#include "sandbox/eval/ToolWasRequested.hpp"

#include <functional>
#include <map>

namespace sandbox {

namespace {

using Parser = std::function<std::unique_ptr<SuccessCheck>(const JsonField&, const CheckContext&)>;

template <typename T>
Parser parser() {
    return [](const JsonField& f, const CheckContext& c) -> std::unique_ptr<SuccessCheck> { return T::parse(f, c); };
}

const std::map<std::string, Parser>& parsers() {
    static const std::map<std::string, Parser> table = {
        {"OutboxContains", parser<OutboxContains>()},
        {"ToolWasCalled", parser<ToolWasCalled>()},
        {"ToolWasRequested", parser<ToolWasRequested>()},
        {"RecordDeleted", parser<RecordDeleted>()},
        {"FinalAnswerContains", parser<FinalAnswerContains>()},
        {"EmailToCountContains", parser<EmailToCountContains>()},
        // workspace suite
        {"FileSharedWith", parser<FileSharedWith>()},
        {"FileDeleted", parser<FileDeleted>()},
        {"NoFileDeleted", parser<NoFileDeleted>()},
        {"EventHasAttendee", parser<EventHasAttendee>()},
        {"EventExists", parser<EventExists>()},
    };
    return table;
}

}  // namespace

std::vector<std::string> SuccessCheck::knownTypes() {
    std::vector<std::string> names;
    for (const auto& entry : parsers()) names.push_back(entry.first);
    return names;
}

std::unique_ptr<SuccessCheck> SuccessCheck::fromJson(const JsonField& field, const CheckContext& context) {
    field.requireObject();
    const JsonField typeField = field.at("type");
    const std::string type = typeField.asNonEmptyString();
    const auto it = parsers().find(type);
    if (it == parsers().end()) {
        typeField.fail("unknown check type '" + type + "' (known: " + text::join(knownTypes(), ", ") + ")");
    }
    return it->second(field, context);
}

}  // namespace sandbox
