#pragma once

#include <stdexcept>
#include <string>

namespace sandbox {

// A request the control panel's API refuses: the HTTP status and a message meant for the page.
class ApiError : public std::runtime_error {
public:
    ApiError(int status, const std::string& message) : std::runtime_error(message), status_(status) {}
    int status() const { return status_; }

private:
    int status_;
};

}  // namespace sandbox
