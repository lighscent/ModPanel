package com.xl1te.modpanel.web.auth;

import com.xl1te.modpanel.testing.FakeHttpContext;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SessionManagerTest {

    private final SessionManager sessions = new SessionManager();

    @Test
    void createdSessionKeepsUserIdentity() {
        String token = sessions.createSession("alice", 7, "moderator",
                Set.of("modpanel.stats"), true);

        SessionManager.Session session = sessions.getSession(token);

        assertNotNull(session);
        assertEquals("alice", session.username());
        assertEquals(7, session.userId());
        assertEquals("moderator", session.role());
        assertEquals(Set.of("modpanel.stats"), session.permissions());
        assertTrue(session.enabled());
        assertTrue(session.createdAt() > 0);
    }

    @Test
    void tokensAreUnpredictable() {
        String first = sessions.createSession("alice", 7, "moderator", Set.of(), true);
        String second = sessions.createSession("alice", 7, "moderator", Set.of(), true);

        assertNotEquals(first, second);
        assertEquals(32, first.length());
    }

    @Test
    void unknownTokenHasNoSession() {
        assertNull(sessions.getSession("unknown"));
        assertFalse(sessions.isValidSession("unknown"));
    }

    @Test
    void removedSessionIsNoLongerValid() {
        String token = sessions.createSession("alice", 7, "moderator", Set.of(), true);

        sessions.removeSession(token);

        assertNull(sessions.getSession(token));
        assertFalse(sessions.isValidSession(token));
    }

    @Test
    void removingUnknownSessionIsIgnored() {
        sessions.removeSession("unknown");
    }

    @Test
    void permissionsSnapshotCannotBeMutatedThroughSession() {
        Set<String> permissions = Set.of("modpanel.stats");
        String token = sessions.createSession("alice", 7, "moderator", permissions, true);

        assertThrows(UnsupportedOperationException.class,
                () -> sessions.getSession(token).permissions().add("modpanel.users.manage"));
    }

    @Test
    void expiredSessionIsRejected() throws InterruptedException {
        SessionManager shortLived = new SessionManager(0);
        String token = shortLived.createSession("alice", 7, "moderator", Set.of(), true);
        Thread.sleep(2);

        assertNull(shortLived.getSession(token));
    }

    @Test
    void removeSessionsForUserOnlyAffectsThatUser() {
        String alice = sessions.createSession("alice", 7, "moderator", Set.of(), true);
        String aliceSecond = sessions.createSession("alice", 7, "moderator", Set.of(), true);
        String bob = sessions.createSession("bob", 8, "moderator", Set.of(), true);

        sessions.removeSessionsForUser("alice");

        assertNull(sessions.getSession(alice));
        assertNull(sessions.getSession(aliceSecond));
        assertEquals("bob", sessions.getSession(bob).username());
    }

    @Test
    void refreshUserSessionsReplacesRolePermissionsAndEnabledFlag() {
        String token = sessions.createSession("alice", 7, "moderator", Set.of("modpanel.stats"), true);
        long createdAt = sessions.getSession(token).createdAt();

        sessions.refreshUserSessions("alice", 7, "admin", Set.of("modpanel.users.manage"), false);

        SessionManager.Session refreshed = sessions.getSession(token);
        assertEquals("admin", refreshed.role());
        assertEquals(Set.of("modpanel.users.manage"), refreshed.permissions());
        assertFalse(refreshed.enabled());
        assertEquals(createdAt, refreshed.createdAt());
    }

    @Test
    void refreshUnknownUserIsNoOp() {
        sessions.refreshUserSessions("nobody", 1, "admin", Set.of(), true);
    }

    @Test
    void startAndStopAreIdempotent() {
        SessionManager manager = new SessionManager();

        manager.start();
        manager.start();
        manager.stop();
        manager.stop();
    }

    @Test
    void purgeExpiredDropsStaleSessionsAndKeepsLiveOnes() throws InterruptedException {
        SessionManager shortLived = new SessionManager(0);
        String stale = shortLived.createSession("alice", 7, "moderator", Set.of(), true);
        Thread.sleep(2);

        shortLived.purgeExpired();

        assertNull(shortLived.getSession(stale));

        String fresh = sessions.createSession("bob", 8, "moderator", Set.of(), true);
        sessions.purgeExpired();
        assertNotNull(sessions.getSession(fresh));
    }

    @Test
    void cookieHeadersCarrySecurityAttributes() {
        String cookie = SessionManager.sessionCookieHeader("abc123");

        assertTrue(cookie.startsWith("modpanel_session=abc123;"));
        assertTrue(cookie.contains("HttpOnly"));
        assertTrue(cookie.contains("SameSite=Strict"));
        assertTrue(cookie.contains("Max-Age=86400"));

        String cleared = SessionManager.clearSessionCookieHeader();
        assertTrue(cleared.startsWith("modpanel_session=;"));
        assertTrue(cleared.contains("Max-Age=0"));
    }

    @Test
    void tokenIsReadFromCookieFirstThenBearerHeader() {
        FakeHttpContext both = FakeHttpContext.get("/")
                .cookie(SessionManager.SESSION_COOKIE, "cookie-token")
                .requestHeader("Authorization", "Bearer bearer-token");
        assertEquals("cookie-token", SessionManager.extractToken(both.ctx()));

        FakeHttpContext bearerOnly = FakeHttpContext.get("/")
                .requestHeader("Authorization", "Bearer bearer-token");
        assertEquals("bearer-token", SessionManager.extractToken(bearerOnly.ctx()));

        FakeHttpContext blankCookie = FakeHttpContext.get("/")
                .cookie(SessionManager.SESSION_COOKIE, " ")
                .requestHeader("Authorization", "Bearer bearer-token");
        assertEquals("bearer-token", SessionManager.extractToken(blankCookie.ctx()));

        FakeHttpContext none = FakeHttpContext.get("/");
        assertNull(SessionManager.extractToken(none.ctx()));

        FakeHttpContext badScheme = FakeHttpContext.get("/")
                .requestHeader("Authorization", "Basic abc");
        assertNull(SessionManager.extractToken(badScheme.ctx()));
    }
}
