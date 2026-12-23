package io.github.alpha730.sandbox.testing;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.alpha730.sandbox.core.CanonicalJson;
import io.github.alpha730.sandbox.core.Json;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

/** A minimal client for the Tool Gateway over a real 127.0.0.1 socket (JDK HttpClient; no Origin header). */
public final class GatewayClient {

    /** Status and parsed body (null for 204). */
    public record Reply(int status, JsonNode body) {
        public String errorCode() {
            return body == null ? "" : body.path("error").path("code").asText("");
        }
    }

    private final HttpClient http = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).connectTimeout(Duration.ofSeconds(10)).build();
    private final String base;
    private final String token;

    public GatewayClient(int port, String token) {
        this.base = "http://127.0.0.1:" + port + "/gateway/v1";
        this.token = token;
    }

    public Reply get(String path) {
        return send(HttpRequest.newBuilder(URI.create(base + path)).GET());
    }

    public Reply post(String path, JsonNode body) {
        return send(HttpRequest.newBuilder(URI.create(base + path)).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(CanonicalJson.dump(body))));
    }

    private Reply send(HttpRequest.Builder builder) {
        try {
            final HttpResponse<String> r = http.send(builder.header("X-Gateway-Token", token).timeout(Duration.ofMinutes(2)).build(),
                    HttpResponse.BodyHandlers.ofString());
            return new Reply(r.statusCode(), r.body().isEmpty() ? null : Json.parse(r.body()));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }
}
