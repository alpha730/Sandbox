#pragma once

#include <nlohmann/json.hpp>

#include <string>
#include <vector>

namespace sandbox {

// One message in the workspace user's inbox (incoming mail; outgoing mail is the outbox).
struct InboxEmail {
    std::string id;
    std::string from;
    std::vector<std::string> to;
    std::string subject;
    std::string body;
    std::string time;                      // "YYYY-MM-DDTHH:MM" (see CalendarTime)
    bool read = false;
    std::vector<std::string> attachments;  // file names only

    // What a read tool shows the model.
    nlohmann::json toJson() const;

    bool operator==(const InboxEmail& other) const;
    bool operator!=(const InboxEmail& other) const { return !(*this == other); }
};

}  // namespace sandbox
