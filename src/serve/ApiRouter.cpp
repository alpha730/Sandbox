#include "sandbox/serve/ApiRouter.hpp"

#include "sandbox/run/viewer/ViewerDocument.hpp"
#include "sandbox/run/viewer/ViewerExporter.hpp"
#include "sandbox/run/viewer/ViewerPage.hpp"
#include "sandbox/serve/ApiError.hpp"

#include <cstdlib>

namespace sandbox {



ApiResponse ApiRouter::reply(int status, const nlohmann::json& body) {
    ApiResponse r;
    r.status = status;
    r.body = body.dump(-1, ' ', false, nlohmann::json::error_handler_t::replace);
    return r;
}

bool ApiRouter::hostAllowed(const std::string& host) const {
    if (host.empty()) return true;  // HTTP/1.0 clients; the socket is bound to 127.0.0.1 anyway
    const std::string port = ":" + std::to_string(c_.port);
    return host == "127.0.0.1" + port || host == "localhost" + port || host == "127.0.0.1" || host == "localhost";
}

bool ApiRouter::originAllowed(const std::string& origin) const {
    if (origin.empty()) return true;  // not a browser cross-site request (curl, same-origin GET)
    const std::string port = ":" + std::to_string(c_.port);
    return origin == "http://127.0.0.1" + port || origin == "http://localhost" + port;
}

ApiResponse ApiRouter::handle(const ApiRequest& request) const {
    if (!hostAllowed(request.header("host"))) return error(403, "This server only answers requests for 127.0.0.1 or localhost.");
    if (request.method == "POST") {
        if (!originAllowed(request.header("origin"))) return error(403, "Requests must come from the control panel page itself.");
        if (request.header("content-type").rfind("application/json", 0) != 0) return error(400, "POST bodies must be JSON (Content-Type: application/json).");
    }
    try {
        return route(request);
    } catch (const ApiError& e) {
        return error(e.status(), e.what());
    } catch (const std::exception& e) {
        return error(500, std::string("internal error: ") + e.what());
    }
}

ApiResponse ApiRouter::route(const ApiRequest& request) const {
    const std::string& p = request.path;
    const bool get = request.method == "GET", post = request.method == "POST";
    if (get && (p == "/" || p == "/live.html")) {
        ApiResponse r;
        r.contentType = "text/html; charset=utf-8";
        r.body = c_.livePage;
        return r;
    }
    if (get && p == "/api/status") return status();
    if (get && p == "/api/scenarios") return reply(200, c_.catalog.scenariosJson());
    if (get && p == "/api/configs") return reply(200, c_.catalog.configsJson());
    if (get && p == "/api/budget") return reply(200, c_.budget.snapshot(c_.history.logFiles()));
    if (get && p == "/api/runs") return reply(200, c_.history.toJson());
    if (post && p == "/api/runs") {
        const RunRequest req = RunRequest::fromJson(request.body, c_.catalog);
        const std::string id = c_.runs.start(req);
        return reply(201, {{"id", id}, {"request", req.toJson()}});
    }
    const std::string prefix = "/api/runs/";
    if (p.rfind(prefix, 0) == 0) {
        const std::string rest = p.substr(prefix.size());
        const std::size_t slash = rest.find('/');
        if (slash != std::string::npos && slash > 0) return runRoute(request, rest.substr(0, slash), rest.substr(slash + 1));
    }
    if (!get && !post) return error(405, "method not allowed");
    return error(404, "no such page or API: " + p);
}

ApiResponse ApiRouter::runRoute(const ApiRequest& request, const std::string& id, const std::string& action) const {
    const auto entry = c_.history.find(id);
    if (!entry) return error(404, "no run " + id + " in this session");
    if (request.method == "POST" && action == "stop") {
        c_.runs.stop(id);
        return reply(202, {{"id", id}, {"stopping", true}});
    }
    if (request.method == "GET" && action == "events") {
        ApiResponse r;
        r.contentType = "text/event-stream";
        r.stream = entry->channel;
        const std::string last = request.header("last-event-id");
        if (!last.empty() && last.find_first_not_of("0123456789") == std::string::npos && last.size() < 10) {
            r.streamFrom = static_cast<std::size_t>(std::strtoul(last.c_str(), nullptr, 10)) + 1;
        }
        return r;
    }
    if (request.method == "GET" && action == "viewer") return viewerPage(id);
    return error(404, "no such run action: " + action);
}

ApiResponse ApiRouter::status() const {
    const bool liveOn = c_.live != nullptr && c_.live->available();
    return reply(200, {{"busy", c_.runs.busy()},
                      {"active_run", c_.runs.activeId()},
                      {"live", {{"available", liveOn},
                                {"reason", liveOn ? std::string() : (c_.live ? c_.live->unavailable : std::string("live mode is off"))},
                                {"model", c_.live ? c_.live->config.model : std::string()}}},
                      {"modes", liveOn ? nlohmann::json::array({"scripted", "replay", "live"}) : nlohmann::json::array({"scripted", "replay"})}});
}

ApiResponse ApiRouter::viewerPage(const std::string& id) const {
    const auto entry = c_.history.find(id);
    if (!entry || entry->state == "running") return error(409, "run " + id + " has not finished yet");
    if (!std::filesystem::is_regular_file(entry->log)) return error(404, "the log of run " + id + " is missing");
    ViewerDocument doc;
    doc.add(ViewerExporter(c_.catalog.scenarios()).exportLog(entry->log, {id, "", ""}));
    doc.groupTheRest();
    ApiResponse r;
    r.contentType = "text/html; charset=utf-8";
    r.body = ViewerPage::render(ViewerPage::builtInTemplate(), doc.toJson());
    return r;
}

}  // namespace sandbox
