#pragma once

#include "sandbox/serve/ApiRouter.hpp"

#include <atomic>
#include <memory>

namespace sandbox {

// The control panel's HTTP server (cpp-httplib, used only here). Always bound to 127.0.0.1:
// there is no option to listen on another address. Every answer comes from the ApiRouter; a
// Server-Sent Events answer is written frame by frame from the run's RunChannel, with a
// keep-alive comment while nothing happens. Adds no-store / nosniff / CSP headers.
class HttpServer {
public:
    static constexpr const char* kHost = "127.0.0.1";

    HttpServer(const ApiRouter& router, int port);
    ~HttpServer();
    HttpServer(const HttpServer&) = delete;
    HttpServer& operator=(const HttpServer&) = delete;

    bool run();   // blocks until stop(); false if 127.0.0.1:<port> cannot be bound
    void stop();  // thread-safe; also ends the open event streams
    int port() const { return port_; }

private:
    struct Impl;
    std::unique_ptr<Impl> impl_;
    int port_;
};

}  // namespace sandbox
