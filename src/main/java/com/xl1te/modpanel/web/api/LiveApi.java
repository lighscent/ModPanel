package com.xl1te.modpanel.web.api;

import com.xl1te.modpanel.utils.BestLogger;
import com.xl1te.modpanel.web.auth.SessionManager;
import com.xl1te.modpanel.web.auth.SessionManager.Session;
import io.javalin.websocket.WsCloseContext;
import io.javalin.websocket.WsCloseStatus;
import io.javalin.websocket.WsConnectContext;
import io.javalin.websocket.WsErrorContext;

/**
 * Live socket lifecycle (/api/live). Auth uses the HttpOnly session cookie, sent
 * automatically during the handshake. Accepts modpanel.players (list stream) or
 * modpanel.player.detail (inventory stream); each broadcast is gated per socket.
 */
public class LiveApi {

    private final SessionManager sessionManager;
    private final LiveHub hub;
    private final BestLogger logger;

    public LiveApi(SessionManager sessionManager, LiveHub hub, BestLogger logger) {
        this.sessionManager = sessionManager;
        this.hub = hub;
        this.logger = logger;
    }

    public void handleConnect(WsConnectContext ctx) {
        String token = ctx.cookie(SessionManager.SESSION_COOKIE);
        Session session = token == null ? null : sessionManager.getSession(token);
        if (session == null || !session.enabled()) {
            ctx.closeSession(WsCloseStatus.POLICY_VIOLATION, "Unauthorized");
            return;
        }
        boolean players = ApiSupport.hasPermission(session, "modpanel.players");
        boolean detail = ApiSupport.hasPermission(session, "modpanel.player.detail");
        if (!players && !detail) {
            ctx.closeSession(WsCloseStatus.POLICY_VIOLATION, "Forbidden");
            return;
        }
        hub.add(ctx.sessionId(), ctx, players, detail);
        if (players) {
            hub.sendSnapshot(ctx);
        }
    }

    public void handleClose(WsCloseContext ctx) {
        hub.remove(ctx.sessionId());
    }

    public void handleError(WsErrorContext ctx) {
        hub.remove(ctx.sessionId());
        // During shutdown Jetty drops sockets: normal noise, not an error.
        if (!hub.isClosing() && ctx.error() != null && ctx.error().getMessage() != null) {
            logger.warning("Live socket error: " + ctx.error().getMessage());
        }
    }
}
