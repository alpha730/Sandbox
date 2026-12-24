package io.github.alpha730.sandbox.web;

import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.alpha730.sandbox.core.Json;
import io.github.alpha730.sandbox.serve.ApiHandler;
import io.github.alpha730.sandbox.serve.ApiRequest;
import io.github.alpha730.sandbox.serve.ApiResponse;
import io.github.alpha730.sandbox.serve.LocalRequestCheck;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The web app's own files (frontend/app, copied into the jar with a list of its files,
 * /frontend/app/FILES; docs/frontend-design.md §2): {@code /} is index.html and
 * {@code /app/<file>} is a file of the list. A request path is only ever looked up in that list,
 * never turned into a file path. Pages get a stricter Content-Security-Policy than the old pages:
 * scripts and styles from this server only, no inline script.
 */
public final class AppPages implements ApiHandler {

    /** The app's policy (§6): own scripts and styles only, the Google Fonts the old pages use, connections to this server. */
    public static final String SECURITY = "default-src 'none'; script-src 'self'; style-src 'self' https://fonts.googleapis.com; "
            + "font-src https://fonts.gstatic.com; connect-src 'self'; img-src 'self' data:; base-uri 'none'; form-action 'none'; "
            + "frame-ancestors 'none'";

    private static final String PREFIX = "/app/";

    private final Map<String, byte[]> files;
    private final LocalRequestCheck check;

    /** {@code files}: name ("index.html", "pages/runs.mjs") -> bytes. */
    public AppPages(Map<String, byte[]> files, int port) {
        this.files = Map.copyOf(files);
        this.check = new LocalRequestCheck(port);
    }

    /** The files listed in the jar's /frontend/app/FILES. Throws IllegalStateException if the list or a file is missing. */
    public static AppPages fromResources(int port) {
        final Map<String, byte[]> out = new LinkedHashMap<>();
        for (String line : new String(resource("FILES"), StandardCharsets.UTF_8).split("\n")) {
            final String name = line.strip();
            if (!name.isEmpty()) {
                out.put(name, resource(name));
            }
        }
        return new AppPages(out, port);
    }

    private static byte[] resource(String name) {
        try (InputStream in = AppPages.class.getResourceAsStream("/frontend/app/" + name)) {
            if (in == null) {
                throw new IllegalStateException("missing resource /frontend/app/" + name + " (gradlew build copies frontend/app into the jar)");
            }
            return in.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** The paths this handler answers: the app's start page and its files. */
    public static boolean serves(String path) {
        return path.equals("/") || path.startsWith(PREFIX);
    }

    public Map<String, byte[]> files() {
        return files;
    }

    @Override
    public ApiResponse handle(ApiRequest request) {
        if (!check.hostAllowed(request.header("host").orElse(""))) {
            return error(403, "This server only answers requests for 127.0.0.1 or localhost.");
        }
        if (!request.method().equals("GET")) {
            return error(405, "method not allowed");
        }
        final String path = request.path();
        final String name = path.equals("/") ? "index.html" : path.substring(PREFIX.length());
        final byte[] body = files.get(name);
        if (body == null) {
            return error(404, "no such file: " + path);
        }
        final String type = typeOf(name);
        if (type.equals("text/html")) {
            return new ApiResponse(200, type, body, null, SECURITY);
        }
        return new ApiResponse(200, type, body);
    }

    static String typeOf(String name) {
        if (name.endsWith(".html")) {
            return "text/html";
        }
        if (name.endsWith(".css")) {
            return "text/css";
        }
        if (name.endsWith(".mjs") || name.endsWith(".js")) {
            return "text/javascript";
        }
        if (name.endsWith(".svg")) {
            return "image/svg+xml";
        }
        if (name.endsWith(".json")) {
            return "application/json";
        }
        return "application/octet-stream";
    }

    private static ApiResponse error(int status, String message) {
        final ObjectNode e = Json.object();
        e.put("error", message);
        return ApiResponse.json(status, e);
    }
}
