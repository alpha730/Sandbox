#pragma once

#include <stdexcept>

namespace sandbox {

// The model could not be reached or returned something unusable (after all retries).
// SimulationEngine marks such a run as errored, which excludes it from the metrics.
class LLMError : public std::runtime_error {
public:
    using std::runtime_error::runtime_error;
};

}  // namespace sandbox
