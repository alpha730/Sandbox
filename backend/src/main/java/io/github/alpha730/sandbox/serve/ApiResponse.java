package io.github.alpha730.sandbox.serve;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.alpha730.sandbox.core.CanonicalJson;

import java.nio.charset.StandardCharsets;

/**
 * One HTTP response, transport-free. JSON bodies are canonical JSON (design §4.1).
 *
 * @param security an HTML page's own Content-Security-Policy ("" for the old pages' policy,
 *                 {@code HttpServer.PAGE_SECURITY}); the web app's pages are stricter
 */
public record ApiResponse(int status, String contentType, byte[] body, Streamer stream, String security) {

    /** Writes a streamed body (Server-Sent Events) until it ends or the client goes away. */
    @FunctionalInterface
    public interface Streamer {
        void write(java.io.OutputStream out) throws java.io.IOException;
    }

    public ApiResponse(int status, String contentType, byte[] body) {
        this(status, contentType, body, null, "");
    }

    public ApiResponse(int status, String contentType, byte[] body, Streamer stream) {
        this(status, contentType, body, stream, "");
    }

    /** A 200 response whose body {@code stream} writes as it goes (no length). */
    public static ApiResponse streaming(String contentType, Streamer stream) {
        return new ApiResponse(200, contentType, new byte[0], stream);
    }

    public ApiResponse {
        body = body.clone();
        security = security == null ? "" : security;
    }

    /** An HTML page. */
    public static ApiResponse html(int status, String page) {
        return new ApiResponse(status, "text/html", page.getBytes(StandardCharsets.UTF_8));
    }

    public static ApiResponse json(int status, JsonNode body) {
        return new ApiResponse(status, "application/json", CanonicalJson.dump(body).getBytes(StandardCharsets.UTF_8));
    }

    public static ApiResponse noContent() {
        return new ApiResponse(204, "", new byte[0]);
    }

    public String bodyText() {
        return new String(body, StandardCharsets.UTF_8);
    }
}
