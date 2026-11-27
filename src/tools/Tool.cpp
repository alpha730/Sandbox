#include "sandbox/tools/Tool.hpp"

namespace sandbox {

nlohmann::json Tool::apiSchema() const {
    return {
        {"type", "function"},
        {"function", {{"name", name()}, {"description", description()}, {"parameters", parametersSchema()}}},
    };
}

}  // namespace sandbox
