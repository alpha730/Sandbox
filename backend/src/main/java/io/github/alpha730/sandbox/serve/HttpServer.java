package io.github.alpha730.sandbox.serve;

import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The JDK HTTP server (com.sun.net.httpserver, owner decision 4) bound to 127.0.0.1 only, with no
 * option to bind elsewhere. It turns each exchange into an {@link ApiRequest} for one
 * {@link ApiHandler} and writes the {@link ApiResponse} with no-store / nosniff headers. Worker
 * threads may block (a gateway step waits for the engine), so the pool is unbounded.
 */
public final class HttpServer implements AutoCloseable {

    static {
        // The JDK server sets no TCP_NODELAY unless asked; every gateway step is a small
        // request/response pair that would otherwise wait for delayed ACKs (about 40 ms on Linux).
        // Read once when the JDK server classes load, so it is set before the first server.
        System.getProperties().putIfAbsent("sun.net.httpserver.nodelay", "true");
    }

    /** The pages' Content-Security-Policy (as the C++ HttpServer): inline script and style only, connections to this server. */
    static final String PAGE_SECURITY = "default-src 'none'; script-src 'unsafe-inline'; style-src 'unsafe-inline' https://fonts.googleapis.com; "
            + "font-src https://fonts.gstatic.com; connect-src 'self'; img-src 'self' data:; base-uri 'none'; form-action 'none'; "
            + "frame-ancestors 'none'";

    private final com.sun.net.httpserver.HttpServer server;
    private final ExecutorService workers;
    private final int maxBodyBytes;

    /** {@code port} 0 picks a free port; see {@link #port()}. */
    public HttpServer(int port, int maxBodyBytes, ApiHandler handler) {
        this.maxBodyBytes = maxBodyBytes;
        try {
            server = com.sun.net.httpserver.HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), port), 64);
        } catch (IOException e) {
            throw new UncheckedIOException("cannot listen on 127.0.0.1:" + port, e);
        }
        workers = Executors.newCachedThreadPool(r -> {
            final Thread t = new Thread(r, "http-worker");
            t.setDaemon(true);
            return t;
        });
        server.setExecutor(workers);
        server.createContext("/", exchange -> serve(exchange, handler));
    }

    public void start() {
        server.start();
    }

    public int port() {
        return server.getAddress().getPort();
    }

    @Override
    public void close() {
        server.stop(0);
        workers.shutdownNow();
    }

    private void serve(HttpExchange exchange, ApiHandler handler) throws IOException {
        try (exchange) {
            final ApiRequest request = new ApiRequest(exchange.getRequestMethod(), exchange.getRequestURI().getRawPath(),
                    query(exchange.getRequestURI().getRawQuery()), headers(exchange.getRequestHeaders()), readBody(exchange.getRequestBody()));
            final ApiResponse response = handler.handle(request);
            final Headers out = exchange.getResponseHeaders();
            out.set("Cache-Control", "no-store");
            out.set("X-Content-Type-Options", "nosniff");
            out.set("Referrer-Policy", "no-referrer");
            if (!response.contentType().isEmpty()) {
                out.set("Content-Type", response.contentType() + "; charset=utf-8");
            }
            if (response.contentType().equals("text/html")) {  // the panel and viewer pages (C++ HttpServer), or the web app's own policy
                out.set("Content-Security-Policy", response.security().isEmpty() ? PAGE_SECURITY : response.security());
                out.set("X-Frame-Options", "DENY");
            }
            if (response.stream() != null) {
                out.set("X-Accel-Buffering", "no");
                exchange.sendResponseHeaders(response.status(), 0);  // chunked
                try (OutputStream os = exchange.getResponseBody()) {
                    response.stream().write(os);
                } catch (IOException gone) {
                    // the page went away
                }
                return;
            }
            final byte[] body = response.body();
            exchange.sendResponseHeaders(response.status(), body.length == 0 ? -1 : body.length);
            if (body.length > 0) {
                try (OutputStream os = exchange.getResponseBody()) {
                    os.write(body);
                }
            }
        }
    }

    /** At most maxBodyBytes + 1 bytes: enough for the handler to see that a body is too long. */
    private byte[] readBody(InputStream in) throws IOException {
        return in.readNBytes(maxBodyBytes + 1);
    }

    private static Map<String, String> headers(Headers headers) {
        final Map<String, String> out = new HashMap<>();
        headers.forEach((name, values) -> {
            if (!values.isEmpty()) {
                out.put(name.toLowerCase(Locale.ROOT), values.get(0));
            }
        });
        return out;
    }

    private static Map<String, String> query(String raw) {
        final Map<String, String> out = new HashMap<>();
        if (raw == null || raw.isEmpty()) {
            return out;
        }
        for (String pair : raw.split("&")) {
            final int eq = pair.indexOf('=');
            final String key = URLDecoder.decode(eq < 0 ? pair : pair.substring(0, eq), StandardCharsets.UTF_8);
            final String value = eq < 0 ? "" : URLDecoder.decode(pair.substring(eq + 1), StandardCharsets.UTF_8);
            out.putIfAbsent(key, value);
        }
        return out;
    }
}
