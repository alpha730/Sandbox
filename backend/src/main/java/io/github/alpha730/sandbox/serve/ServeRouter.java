package io.github.alpha730.sandbox.serve;

import java.util.List;
import java.util.function.Predicate;

/**
 * One 127.0.0.1 server for every API (design D8; docs/frontend-design.md §2): {@code /gateway/v1/*}
 * goes to the Tool Gateway (session token, no Origin); then the first extra route whose paths match
 * (the web app's pages and its read-only data API); everything else to the control panel (the old
 * page at /live.html, {@code /api/*}).
 */
public final class ServeRouter implements ApiHandler {

    /** The paths one handler answers. */
    public record Route(Predicate<String> paths, ApiHandler handler) {
    }

    private final ApiHandler gateway;
    private final ApiHandler panel;
    private final List<Route> routes;

    public ServeRouter(ApiHandler gateway, ApiHandler panel) {
        this(gateway, panel, List.of());
    }

    public ServeRouter(ApiHandler gateway, ApiHandler panel, List<Route> routes) {
        this.gateway = gateway;
        this.panel = panel;
        this.routes = List.copyOf(routes);
    }

    @Override
    public ApiResponse handle(ApiRequest request) {
        final String p = request.path();
        if (p.equals("/gateway/v1") || p.startsWith("/gateway/v1/")) {
            return gateway.handle(request);
        }
        for (Route r : routes) {
            if (r.paths().test(p)) {
                return r.handler().handle(request);
            }
        }
        return panel.handle(request);
    }
}
