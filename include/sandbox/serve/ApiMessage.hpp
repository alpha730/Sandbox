#pragma once

#include <cstddef>
#include <map>
#include <memory>
#include <string>

namespace sandbox {

class RunChannel;

// One HTTP request as the ApiRouter sees it, independent of the HTTP library (so routing is
// tested without sockets). Header names are lower-case.
struct ApiRequest {
    std::string method;  // GET / POST
    std::string path;    // without the query string
    std::map<std::string, std::string> headers;
    std::string body;

    std::string header(const std::string& name) const {
        const auto it = headers.find(name);
        return it == headers.end() ? std::string() : it->second;
    }
};

// The router's answer. A Server-Sent Events answer has `stream` set: the server then writes
// the channel's frames from `streamFrom` on, as they arrive.
struct ApiResponse {
    int status = 200;
    std::string contentType = "application/json; charset=utf-8";
    std::string body;
    std::shared_ptr<RunChannel> stream;
    std::size_t streamFrom = 0;
};

}  // namespace sandbox
