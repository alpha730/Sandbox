#pragma once

#include "sandbox/serve/EventRelay.hpp"
#include "sandbox/serve/LiveBackend.hpp"
#include "sandbox/serve/LiveRunGuard.hpp"
#include "sandbox/serve/RunHistory.hpp"
#include "sandbox/serve/RunRequest.hpp"
#include "sandbox/serve/RunSignals.hpp"
#include "sandbox/serve/ServeCatalog.hpp"

#include <atomic>
#include <chrono>
#include <filesystem>
#include <memory>
#include <mutex>
#include <string>
#include <thread>

namespace sandbox {

class ExecutionStrategy;
class ReplayClient;

// Owns the control panel's single active run (thread-safe). start() validates and prepares the
// run on the caller's thread, so every refusal is an ApiError the page can show (409: a run is
// already in progress, live mode is off or refused by the LiveRunGuard, nothing recorded to
// replay), then runs it on a worker thread: engine + DefenseChain behind the chosen strategy,
// an AuditLogger writing <logDir>/<id>.jsonl (so the budget ledger counts live runs), and an
// SseEventStream feeding the run's RunChannel.
class RunController {
public:
    struct Setup {
        std::filesystem::path logDir = "logs/ui";
        std::chrono::milliseconds stepDelay{1200};  // scripted / replay at speed 1
        LiveBackend* live = nullptr;                // nullptr: live mode is off
        LiveRunGuard* guard = nullptr;              // required for live runs
    };

    RunController(const ServeCatalog& catalog, RunHistory& history, Setup setup);
    ~RunController();
    RunController(const RunController&) = delete;
    RunController& operator=(const RunController&) = delete;

    std::string start(const RunRequest& request);  // the new run's id; throws ApiError
    void stop(const std::string& id);              // throws ApiError(409) if that run is not running
    void shutdown();                               // stop the active run and wait for it
    void waitIdle();                               // wait for the active run to end (tests)
    bool busy() const { return running_; }
    std::string activeId() const;

private:
    struct Prepared;
    std::unique_ptr<Prepared> prepare(const RunRequest& request, const std::string& id);
    void work(std::unique_ptr<Prepared> run);
    std::string nextId(const RunRequest& request);

    const ServeCatalog& catalog_;
    RunHistory& history_;
    Setup setup_;
    EventRelay relay_;
    mutable std::mutex mutex_;
    std::thread worker_;
    std::atomic<bool> running_{false};
    std::shared_ptr<RunSignals> signals_;
    std::string activeId_;
    int counter_ = 0;
};

}  // namespace sandbox
