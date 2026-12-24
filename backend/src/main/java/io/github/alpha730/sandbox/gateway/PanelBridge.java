package io.github.alpha730.sandbox.gateway;

import com.fasterxml.jackson.databind.JsonNode;

import java.time.Duration;
import java.util.Optional;

/**
 * The control panel as the gateway sees it: runs started from the page are queued as jobs, the
 * Python worker (in the owner's terminal, with the API key) long-polls for them with the session
 * token, then starts each through {@code POST /runs} with {@code panel_job}. Java never sees the key.
 */
public interface PanelBridge {

    /** What the worker can do, as it says when it polls. */
    record WorkerInfo(boolean live, String model) {
    }

    /** The next job ({"id", "start"}), waiting up to {@code wait}; empty if none. */
    Optional<JsonNode> nextJob(Duration wait, WorkerInfo worker);

    /** The attachment of the job a start request names; throws GatewayError if it is not the job handed out, or differs from it. */
    PanelAttachment claim(String jobId, StartRunRequest request, String runId);

    /** The start of a job's run was refused. */
    void startFailed(String jobId, GatewayError error);

    /**
     * The worker took a live job and waits before starting it, until the provider's request count
     * covers the run's worst case (docs/frontend-design.md §5); it reports every 10 s at most.
     * True if the job is cancelled (stopped from the page, expired, or not this worker's any more):
     * the worker then drops it without starting it.
     */
    boolean waiting(String jobId, long waitMs, String reason);

    /** The worker cannot run a job it took (it may need more requests than the provider's limit): the job ends as an error. */
    void refused(String jobId, String message);
}
