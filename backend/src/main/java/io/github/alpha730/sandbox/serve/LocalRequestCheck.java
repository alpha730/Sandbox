package io.github.alpha730.sandbox.serve;

/**
 * The browser-facing checks of the 127.0.0.1 server (docs/frontend-design.md §6), in one place for
 * the control panel API and the web app's read-only API: the Host header must name this server
 * (against DNS rebinding), and a browser request must come from this server's own pages.
 */
public final class LocalRequestCheck {

    private final int port;

    public LocalRequestCheck(int port) {
        this.port = port;
    }

    /** 127.0.0.1 or localhost, with this port or none; an empty Host (HTTP/1.0) is allowed: the socket is bound to 127.0.0.1 anyway. */
    public boolean hostAllowed(String host) {
        if (host.isEmpty()) {
            return true;
        }
        final String p = ":" + port;
        return host.equals("127.0.0.1" + p) || host.equals("localhost" + p) || host.equals("127.0.0.1") || host.equals("localhost");
    }

    /** No Origin (not a cross-site browser request: curl, a same-origin GET), or this server's own. */
    public boolean originAllowed(String origin) {
        if (origin.isEmpty()) {
            return true;
        }
        final String p = ":" + port;
        return origin.equals("http://127.0.0.1" + p) || origin.equals("http://localhost" + p);
    }

    /**
     * The read-only API's rule: the Origin (if sent) is this server's, and {@code Sec-Fetch-Site}
     * (if the browser sends it) says the request comes from this server's pages or from the user
     * typing the address ("same-origin" or "none"), never from another site.
     */
    public boolean sameSite(ApiRequest request) {
        if (!originAllowed(request.header("origin").orElse(""))) {
            return false;
        }
        final String site = request.header("sec-fetch-site").orElse("");
        return site.isEmpty() || site.equals("same-origin") || site.equals("none");
    }
}
