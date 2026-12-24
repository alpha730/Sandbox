package io.github.alpha730.sandbox.serve;

import io.github.alpha730.sandbox.web.DataApiRouter;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Which handler answers which path: the gateway, the web app's data API, or the panel. */
class ServeRouterTest {

    private static ApiHandler named(String name) {
        return r -> new ApiResponse(200, "text/plain", name.getBytes(StandardCharsets.UTF_8));
    }

    private static String route(ServeRouter router, String path) {
        return router.handle(new ApiRequest("GET", path, Map.of(), Map.of(), new byte[0])).bodyText();
    }

    @Test
    void eachPathGoesToItsHandler() {
        final ServeRouter router = new ServeRouter(named("gateway"), named("panel"), named("data"), DataApiRouter::serves);
        assertEquals("gateway", route(router, "/gateway/v1/health"));
        assertEquals("gateway", route(router, "/gateway/v1"));
        for (String p : DataApiRouter.PATHS) {
            assertEquals("data", route(router, p), p);
        }
        assertEquals("panel", route(router, "/api/runs"));
        assertEquals("panel", route(router, "/api/status"));
        assertEquals("panel", route(router, "/api/logs/run/extra"));
        assertEquals("panel", route(router, "/"));
        assertEquals("panel", route(router, "/live.html"));
        assertEquals("panel", route(router, "/gateway/v10"));
    }

    @Test
    void withoutADataHandlerEverythingButTheGatewayIsThePanels() {
        final ServeRouter router = new ServeRouter(named("gateway"), named("panel"));
        assertEquals("panel", route(router, "/api/results"));
        assertEquals("gateway", route(router, "/gateway/v1/runs"));
    }
}
