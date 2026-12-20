package com.startmywedding.modules.auth.ratelimit;

import jakarta.servlet.http.HttpServletRequest;

/**
 * The client IP used for rate limits (SMW-106).
 * Only the connection's address: X-Forwarded-For is written by the client, so trusting it would let
 * anyone fake an IP. Behind a proxy, configure Tomcat's remote IP valve
 * (server.forward-headers-strategy=native + server.tomcat.remoteip.internal-proxies) and this stays the same.
 */
public final class ClientIp {

    private ClientIp() {
    }

    public static String of(HttpServletRequest request) {
        return request.getRemoteAddr();
    }
}
