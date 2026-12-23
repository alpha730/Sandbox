package io.github.alpha730.sandbox.gateway;

import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.alpha730.sandbox.core.Json;
import io.github.alpha730.sandbox.serve.ApiResponse;

import java.util.OptionalLong;

/** A refused gateway request: HTTP status, error code and message (design §4.1), and a wait that would help. */
public final class GatewayError extends RuntimeException {

    private static final long serialVersionUID = 1L;

    private final int status;
    private final String code;
    private final long retryAfterS;  // -1: none

    public GatewayError(int status, String code, String message, long retryAfterS) {
        super(message);
        this.status = status;
        this.code = code;
        this.retryAfterS = retryAfterS;
    }

    public GatewayError(int status, String code, String message) {
        this(status, code, message, -1);
    }

    public static GatewayError badRequest(String message) {
        return new GatewayError(400, "bad_request", message);
    }

    public static GatewayError conflict(String code, String message) {
        return new GatewayError(409, code, message);
    }

    public int status() {
        return status;
    }

    public String code() {
        return code;
    }

    public OptionalLong retryAfterS() {
        return retryAfterS >= 0 ? OptionalLong.of(retryAfterS) : OptionalLong.empty();
    }

    /** {@code {"error": {"code", "message", "retry_after_s"?}}}. */
    public ApiResponse response() {
        final ObjectNode error = Json.object();
        error.put("code", code);
        error.put("message", getMessage());
        if (retryAfterS >= 0) {
            error.put("retry_after_s", retryAfterS);
        }
        final ObjectNode body = Json.object();
        body.set("error", error);
        return ApiResponse.json(status, body);
    }
}
