#pragma once

#include "sandbox/serve/ApiMessage.hpp"
#include "sandbox/serve/BudgetMonitor.hpp"
#include "sandbox/serve/LiveBackend.hpp"
#include "sandbox/serve/RunController.hpp"
#include "sandbox/serve/RunHistory.hpp"
#include "sandbox/serve/ServeCatalog.hpp"

#include <string>

namespace sandbox {

// Maps the control panel's HTTP API onto the catalog, the run controller, the history and the
// budget monitor. Transport-free (ApiRequest -> ApiResponse), so it is tested without sockets.
//
//   GET  /  and /live.html          the control panel page
//   GET  /api/status                busy?, active run, live mode on/off (and why), model
//   GET  /api/scenarios | /api/configs | /api/budget | /api/runs
//   POST /api/runs                  {scenario, defense, agent, mode, confirmOnce, replaySpeed} -> {id}
//   POST /api/runs/{id}/stop
//   GET  /api/runs/{id}/events      Server-Sent Events (from Last-Event-ID + 1 on a reconnect)
//   GET  /api/runs/{id}/viewer      the finished run as an Agent Run Viewer page
//
// Every request must name this server in Host (127.0.0.1 or localhost, so a DNS-rebinding page
// cannot reach it); a POST must also come from this page (Origin, if sent) with a JSON body,
// so another web site cannot start runs. Errors are {"error": "..."} with 400/403/404/409/500.
class ApiRouter {
public:
    struct Context {
        const ServeCatalog& catalog;
        RunController& runs;
        RunHistory& history;
        BudgetMonitor& budget;
        const LiveBackend* live = nullptr;
        int port = 8080;
        std::string livePage;  // HTML of the control panel
    };

    explicit ApiRouter(Context context) : c_(std::move(context)) {}

    ApiResponse handle(const ApiRequest& request) const;

    static ApiResponse reply(int status, const nlohmann::json& body);
    static ApiResponse error(int status, const std::string& message) { return reply(status, {{"error", message}}); }

private:
    ApiResponse route(const ApiRequest& request) const;
    ApiResponse runRoute(const ApiRequest& request, const std::string& id, const std::string& action) const;
    ApiResponse status() const;
    ApiResponse viewerPage(const std::string& id) const;
    bool hostAllowed(const std::string& host) const;
    bool originAllowed(const std::string& origin) const;

    Context c_;
};

}  // namespace sandbox
