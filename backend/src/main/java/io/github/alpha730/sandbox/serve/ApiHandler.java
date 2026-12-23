package io.github.alpha730.sandbox.serve;

/** Answers one request (a router); called on the server's worker threads, possibly concurrently. */
@FunctionalInterface
public interface ApiHandler {

    ApiResponse handle(ApiRequest request);
}
