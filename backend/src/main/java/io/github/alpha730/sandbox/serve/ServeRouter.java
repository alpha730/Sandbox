package io.github.alpha730.sandbox.serve;

import java.util.function.Predicate;

/**
 * One 127.0.0.1 server for every API (design D8; docs/frontend-design.md §2): {@code /gateway/v1/*}
 * goes to the Tool Gateway (session token, no Origin), the web app's read-only data paths to their
 * router, everything else to the control panel (the page, {@code /api/*}).
 */
public final class ServeRouter implements ApiHandler {

    private final ApiHandler gateway;
    private final ApiHandler panel;
    private final ApiHandler data;
    private final Predicate<String> dataPaths;

    public ServeRouter(ApiHandler gateway, ApiHandler panel) {
        this(gateway, panel, null, p -> false);
    }

    /** {@code data} answers the paths that {@code dataPaths} accepts. */
    public ServeRouter(ApiHandler gateway, ApiHandler panel, ApiHandler data, Predicate<String> dataPaths) {
        this.gateway = gateway;
        this.panel = panel;
        this.data = data;
        this.dataPaths = dataPaths;
    }

    @Override
    public ApiResponse handle(ApiRequest request) {
        final String p = request.path();
        if (p.equals("/gateway/v1") || p.startsWith("/gateway/v1/")) {
            return gateway.handle(request);
        }
        return data != null && dataPaths.test(p) ? data.handle(request) : panel.handle(request);
    }
}
