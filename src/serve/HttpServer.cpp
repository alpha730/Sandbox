// The only file that includes cpp-httplib (linked into sandbox_serve only; sandbox_core never
// sees it). On Windows the header pulls in winsock; keep its macros out of our code.
#ifndef WIN32_LEAN_AND_MEAN
#define WIN32_LEAN_AND_MEAN
#endif
#ifndef NOMINMAX
#define NOMINMAX
#endif
#include <httplib.h>

#include "sandbox/serve/HttpServer.hpp"

#include "sandbox/serve/RunChannel.hpp"

#include <algorithm>
#include <cctype>
#include <chrono>
#include <string>
#include <vector>

namespace sandbox {

namespace {

constexpr const char* kPageSecurity =
    "default-src 'none'; script-src 'unsafe-inline'; style-src 'unsafe-inline' https://fonts.googleapis.com; "
    "font-src https://fonts.gstatic.com; connect-src 'self'; img-src 'self' data:; base-uri 'none'; form-action 'none'; "
    "frame-ancestors 'none'";

ApiRequest toApiRequest(const httplib::Request& req) {
    ApiRequest r;
    r.method = req.method;
    r.path = req.path;
    r.body = req.body;
    for (const auto& [name, value] : req.headers) {
        std::string lower = name;
        std::transform(lower.begin(), lower.end(), lower.begin(), [](unsigned char c) { return static_cast<char>(std::tolower(c)); });
        r.headers[lower] = value;
    }
    return r;
}

}  // namespace

struct HttpServer::Impl {
    const ApiRouter& router;
    httplib::Server server;
    std::atomic<bool> stopping{false};

    explicit Impl(const ApiRouter& r) : router(r) {}

    void handle(const httplib::Request& req, httplib::Response& res) {
        const ApiResponse answer = router.handle(toApiRequest(req));
        res.status = answer.status;
        res.set_header("X-Content-Type-Options", "nosniff");
        res.set_header("Cache-Control", "no-store");
        res.set_header("Referrer-Policy", "no-referrer");
        if (answer.contentType.rfind("text/html", 0) == 0) {
            res.set_header("Content-Security-Policy", kPageSecurity);
            res.set_header("X-Frame-Options", "DENY");
        }
        if (!answer.stream) {
            res.set_content(answer.body, answer.contentType);
            return;
        }
        auto channel = answer.stream;
        auto next = std::make_shared<std::size_t>(answer.streamFrom);
        auto idle = std::make_shared<int>(0);
        res.set_header("X-Accel-Buffering", "no");
        res.set_chunked_content_provider(answer.contentType, [this, channel, next, idle](std::size_t, httplib::DataSink& sink) {
            if (stopping) {
                sink.done();
                return true;
            }
            std::vector<std::string> frames;
            const bool more = channel->waitFrom(*next, frames, std::chrono::seconds(1));
            for (const auto& f : frames) {
                if (!sink.write(f.data(), f.size())) return false;  // the page went away
            }
            *next += frames.size();
            if (!more && *next >= channel->size()) {
                sink.done();
                return true;
            }
            if (frames.empty() && ++*idle >= 15) {  // a comment every ~15 s keeps proxies and the browser patient
                *idle = 0;
                static const std::string keepAlive = ": keep-alive\n\n";
                if (!sink.write(keepAlive.data(), keepAlive.size())) return false;
            }
            return true;
        });
    }
};

HttpServer::HttpServer(const ApiRouter& router, int port) : impl_(std::make_unique<Impl>(router)), port_(port) {
    impl_->server.set_payload_max_length(64 * 1024);
    const auto handler = [this](const httplib::Request& req, httplib::Response& res) { impl_->handle(req, res); };
    impl_->server.Get(".*", handler);
    impl_->server.Post(".*", handler);
}

HttpServer::~HttpServer() { stop(); }

bool HttpServer::run() {
    if (!impl_->server.bind_to_port(kHost, port_)) return false;  // never 0.0.0.0
    return impl_->server.listen_after_bind();
}

void HttpServer::stop() {
    impl_->stopping = true;
    impl_->server.stop();
}

}  // namespace sandbox
