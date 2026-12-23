package io.github.alpha730.sandbox.serve;

/**
 * One 127.0.0.1 server for both APIs (design D8): {@code /gateway/v1/*} goes to the Tool Gateway
 * (session token, no Origin), everything else to the control panel (the page, {@code /api/*}).
 */
public final class ServeRouter implements ApiHandler {

    private final ApiHandler gateway;
    private final ApiHandler panel;

    public ServeRouter(ApiHandler gateway, ApiHandler panel) {
        this.gateway = gateway;
        this.panel = panel;
    }

    @Override
    public ApiResponse handle(ApiRequest request) {
        final String p = request.path();
        return p.equals("/gateway/v1") || p.startsWith("/gateway/v1/") ? gateway.handle(request) : panel.handle(request);
    }
}
