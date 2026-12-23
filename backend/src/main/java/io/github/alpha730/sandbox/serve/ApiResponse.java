package io.github.alpha730.sandbox.serve;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.alpha730.sandbox.core.CanonicalJson;

import java.nio.charset.StandardCharsets;

/** One HTTP response, transport-free. JSON bodies are canonical JSON (design §4.1). */
public record ApiResponse(int status, String contentType, byte[] body) {

    public ApiResponse {
        body = body.clone();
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
