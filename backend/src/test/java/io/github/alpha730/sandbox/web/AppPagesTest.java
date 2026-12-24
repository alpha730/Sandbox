package io.github.alpha730.sandbox.web;

import io.github.alpha730.sandbox.serve.ApiRequest;
import io.github.alpha730.sandbox.serve.ApiResponse;
import io.github.alpha730.sandbox.testing.TestPaths;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The web app's files: the jar holds exactly frontend/app (tests left out), served from that list only. */
class AppPagesTest {

    private static final int PORT = 8080;

    private static ApiRequest req(String method, String path, String... headers) {
        final Map<String, String> h = new HashMap<>();
        h.put("host", "127.0.0.1:" + PORT);
        for (int i = 0; i < headers.length; i += 2) {
            h.put(headers[i], headers[i + 1]);
        }
        return new ApiRequest(method, path, Map.of(), h, new byte[0]);
    }

    @Test
    void theJarHoldsEveryAppFileButTheTestsByteForByte() throws Exception {
        final Path app = TestPaths.root().resolve("frontend/app");
        final List<Path> files;
        try (Stream<Path> walk = Files.walk(app)) {
            files = walk.filter(Files::isRegularFile).filter(p -> !app.relativize(p).startsWith("test")).sorted().toList();
        }
        final AppPages pages = AppPages.fromResources(PORT);
        assertEquals(files.size(), pages.files().size());
        for (Path f : files) {
            final String name = app.relativize(f).toString().replace('\\', '/');
            assertArrayEquals(Files.readAllBytes(f), pages.files().get(name), name);
        }
        assertTrue(pages.files().containsKey("index.html"));
        assertTrue(pages.files().keySet().stream().noneMatch(n -> n.startsWith("test/")));
    }

    @Test
    void theStartPageHasTheStrictPolicyAndModulesTheirType() {
        final AppPages pages = AppPages.fromResources(PORT);
        final ApiResponse index = pages.handle(req("GET", "/"));
        assertEquals(200, index.status());
        assertEquals("text/html", index.contentType());
        assertEquals(AppPages.SECURITY, index.security());
        assertTrue(AppPages.SECURITY.contains("script-src 'self';"));
        assertTrue(!AppPages.SECURITY.contains("unsafe-inline"));
        assertTrue(index.bodyText().contains("Java + Python"));
        final ApiResponse main = pages.handle(req("GET", "/app/main.mjs"));
        assertEquals("text/javascript", main.contentType());
        assertEquals("", main.security());
        assertEquals("text/css", pages.handle(req("GET", "/app/app.css")).contentType());
        assertEquals(200, pages.handle(req("GET", "/app/pages/runs.mjs")).status());
    }

    @Test
    void onlyListedFilesGetMethodAndThisHost() {
        final AppPages pages = new AppPages(Map.of("index.html", "<p>x</p>".getBytes(StandardCharsets.UTF_8)), PORT);
        assertEquals(404, pages.handle(req("GET", "/app/FILES")).status());
        assertEquals(404, pages.handle(req("GET", "/app/../live.html")).status());
        assertEquals(404, pages.handle(req("GET", "/app/")).status());
        assertEquals(404, pages.handle(req("GET", "/app/test/steps.test.mjs")).status());
        assertEquals(200, pages.handle(req("GET", "/app/index.html")).status());
        assertEquals(405, pages.handle(req("POST", "/")).status());
        assertEquals(403, pages.handle(req("GET", "/", "host", "evil.example:8080")).status());
        assertTrue(AppPages.serves("/"));
        assertTrue(AppPages.serves("/app/x"));
        assertTrue(!AppPages.serves("/live.html"));
        assertTrue(!AppPages.serves("/apps"));
        assertEquals("application/octet-stream", AppPages.typeOf("x.bin"));
        assertEquals("image/svg+xml", AppPages.typeOf("i.svg"));
    }
}
