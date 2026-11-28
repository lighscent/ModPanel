package com.xl1te.modpanel.web.api;

import com.xl1te.modpanel.testing.TestSupport;
import com.xl1te.modpanel.utils.BestLogger;
import com.xl1te.modpanel.web.auth.SessionManager;
import io.javalin.websocket.WsCloseContext;
import io.javalin.websocket.WsCloseStatus;
import io.javalin.websocket.WsConnectContext;
import io.javalin.websocket.WsErrorContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class LiveApiTest {

    private final SessionManager sessions = new SessionManager();
    private final LiveHub hub = mock(LiveHub.class);
    private BestLogger logger;
    private LiveApi api;
    private WsConnectContext socket;

    @BeforeEach
    void setUp() {
        logger = TestSupport.logger();
        api = new LiveApi(sessions, hub, logger);
        socket = mock(WsConnectContext.class);
        when(socket.sessionId()).thenReturn("socket-1");
    }

    @Test
    void connectionWithoutSessionCookieIsRejected() {
        when(socket.cookie(SessionManager.SESSION_COOKIE)).thenReturn(null);

        api.handleConnect(socket);

        verify(socket).closeSession(WsCloseStatus.POLICY_VIOLATION, "Unauthorized");
        verifyNoInteractions(hub);
    }

    @Test
    void connectionWithUnknownTokenIsRejected() {
        when(socket.cookie(SessionManager.SESSION_COOKIE)).thenReturn("ghost-token");

        api.handleConnect(socket);

        verify(socket).closeSession(WsCloseStatus.POLICY_VIOLATION, "Unauthorized");
        verifyNoInteractions(hub);
    }

    @Test
    void disabledUserSessionsCannotConnect() {
        String token = sessions.createSession("alice", 1, "admin", Set.of(), false);
        when(socket.cookie(SessionManager.SESSION_COOKIE)).thenReturn(token);

        api.handleConnect(socket);

        verify(socket).closeSession(WsCloseStatus.POLICY_VIOLATION, "Unauthorized");
        verifyNoInteractions(hub);
    }

    @Test
    void userWithoutPlayersPermissionIsRejected() {
        String token = sessions.createSession("bob", 2, "moderator", Set.of("modpanel.stats"), true);
        when(socket.cookie(SessionManager.SESSION_COOKIE)).thenReturn(token);

        api.handleConnect(socket);

        verify(socket).closeSession(WsCloseStatus.POLICY_VIOLATION, "Forbidden");
        verifyNoInteractions(hub);
    }

    @Test
    void userWithPlayersPermissionReceivesASnapshot() {
        String token = sessions.createSession("bob", 2, "moderator", Set.of("modpanel.players"), true);
        when(socket.cookie(SessionManager.SESSION_COOKIE)).thenReturn(token);

        api.handleConnect(socket);

        verify(hub).add("socket-1", socket, true, false);
        verify(hub).sendSnapshot(socket);
    }

    @Test
    void userWithOnlyDetailPermissionGetsInventoryUpdatesWithoutSnapshot() {
        String token = sessions.createSession("bob", 2, "moderator", Set.of("modpanel.player.detail"), true);
        when(socket.cookie(SessionManager.SESSION_COOKIE)).thenReturn(token);

        api.handleConnect(socket);

        verify(hub).add("socket-1", socket, false, true);
        verify(hub, never()).sendSnapshot(socket);
    }

    @Test
    void adminRoleBypassesThePermissionCheck() {
        String token = sessions.createSession("alice", 1, "admin", Set.of(), true);
        when(socket.cookie(SessionManager.SESSION_COOKIE)).thenReturn(token);

        api.handleConnect(socket);

        verify(hub).add("socket-1", socket, true, true);
    }

    @Test
    void closeRemovesTheSocket() {
        WsCloseContext closed = mock(WsCloseContext.class);
        when(closed.sessionId()).thenReturn("socket-1");

        api.handleClose(closed);

        verify(hub).remove("socket-1");
    }

    @Test
    void errorRemovesTheSocketAndWarns() {
        WsErrorContext error = mock(WsErrorContext.class);
        when(error.sessionId()).thenReturn("socket-1");
        when(error.error()).thenReturn(new IllegalStateException("broken pipe"));
        when(hub.isClosing()).thenReturn(false);

        api.handleError(error);

        verify(hub).remove("socket-1");
        verify(logger).warning(contains("Live socket error"));
    }

    @Test
    void shutdownErrorsStaySilent() {
        WsErrorContext error = mock(WsErrorContext.class);
        when(error.sessionId()).thenReturn("socket-1");
        when(error.error()).thenReturn(new IllegalStateException("stopped"));
        when(hub.isClosing()).thenReturn(true);

        api.handleError(error);

        verify(hub).remove("socket-1");
        verify(logger, never()).warning(contains("Live socket error"));
    }
}
