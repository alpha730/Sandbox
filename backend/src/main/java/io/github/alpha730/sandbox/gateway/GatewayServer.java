package io.github.alpha730.sandbox.gateway;

import io.github.alpha730.sandbox.serve.HttpServer;
import io.github.alpha730.sandbox.serve.RunController;

import java.util.concurrent.atomic.AtomicReference;

/**
 * The Tool Gateway on a real socket: the {@link HttpServer} on 127.0.0.1 with a
 * {@link GatewayRouter}. Port 0 picks a free port; the router then expects that port in the Host
 * header.
 */
public final class GatewayServer implements AutoCloseable {

    private final HttpServer http;
    private final GatewayRouter router;

    public GatewayServer(GatewayConfig config, GatewayToken token) {
        final AtomicReference<GatewayRouter> ref = new AtomicReference<>();
        http = new HttpServer(config.port(), GatewayRouter.MAX_BODY_BYTES, request -> ref.get().handle(request));
        router = new GatewayRouter(config.withPort(http.port()), token, new RunController());
        ref.set(router);
        http.start();
    }

    public int port() {
        return http.port();
    }

    public GatewayRouter router() {
        return router;
    }

    @Override
    public void close() {
        http.close();
    }
}
