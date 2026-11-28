package com.xl1te.modpanel.web.api;

import com.xl1te.modpanel.Main;
import com.xl1te.modpanel.database.DatabaseManager;
import com.xl1te.modpanel.database.models.User;
import com.xl1te.modpanel.database.repository.PermissionRepository;
import com.xl1te.modpanel.database.repository.UserRepository;
import com.xl1te.modpanel.testing.FakeHttpContext;
import com.xl1te.modpanel.testing.TestSupport;
import com.xl1te.modpanel.web.auth.LoginRateLimiter;
import com.xl1te.modpanel.web.auth.PasswordHasher;
import com.xl1te.modpanel.web.auth.SessionManager;
import com.xl1te.modpanel.web.auth.SessionManager.Session;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AuthApiTest {

    private static final String PASSWORD = "s3cret";
    private static String passwordHash;

    private UserRepository users;
    private PermissionRepository permissions;
    private SessionManager sessions;
    private LoginRateLimiter limiter;
    private Main plugin;
    private AuthApi api;
    private User alice;

    @BeforeAll
    static void hashOnce() {
        passwordHash = PasswordHasher.hash(PASSWORD);
    }

    @BeforeEach
    void setUp() throws Exception {
        users = mock(UserRepository.class);
        permissions = mock(PermissionRepository.class);
        DatabaseManager database = mock(DatabaseManager.class);
        when(database.getUserRepository()).thenReturn(users);
        when(database.getPermissionRepository()).thenReturn(permissions);
        plugin = TestSupport.plugin(database);

        sessions = new SessionManager();
        limiter = new LoginRateLimiter(true, 5, 300);
        api = new AuthApi(plugin, sessions, new ApiSupport(plugin, TestSupport.logger()), limiter, false);

        alice = new User(7, "alice", passwordHash, "moderator", true, LocalDateTime.now(), null);
        when(users.findByUsername("alice")).thenReturn(Optional.of(alice));
        when(permissions.getPermissions(7)).thenReturn(Set.of("modpanel.stats"));
    }

    private AuthApi apiWithLimiter(LoginRateLimiter customLimiter) {
        return new AuthApi(plugin, sessions, new ApiSupport(plugin, TestSupport.logger()), customLimiter, false);
    }

    private FakeHttpContext login(String username, String password) throws Exception {
        FakeHttpContext http = FakeHttpContext.post("/api/auth/login").body(json(username, password));
        api.handleLogin(http.ctx());
        return http;
    }

    private static String json(String username, String password) {
        return new com.google.gson.Gson().toJson(Map.of("username", username, "password", password));
    }

    private static String tokenFrom(FakeHttpContext http) {
        String cookie = http.responseHeader("Set-Cookie");
        assertNotNull(cookie, "Set-Cookie absent");
        String prefix = SessionManager.SESSION_COOKIE + "=";
        assertTrue(cookie.startsWith(prefix), cookie);
        return cookie.substring(prefix.length(), cookie.indexOf(';'));
    }

    @Test
    void loginCreatesSessionAndSetsCookie() throws Exception {
        FakeHttpContext http = login("alice", PASSWORD);

        assertEquals(200, http.status());
        String token = tokenFrom(http);
        Session session = sessions.getSession(token);
        assertNotNull(session);
        assertEquals("alice", session.username());
        assertEquals(7, session.userId());
        assertEquals("moderator", session.role());
        assertEquals(Set.of("modpanel.stats"), session.permissions());
        assertTrue(http.body().contains("\"username\":\"alice\""));
        assertTrue(http.body().contains("\"role\":\"moderator\""));
        verify(users).updateLastLogin("alice");
    }

    @Test
    void loginRejectsWrongPassword() throws Exception {
        FakeHttpContext http = login("alice", "wrong");

        assertEquals(401, http.status());
        assertTrue(http.body().contains("Invalid credentials"));
        assertNull(http.responseHeader("Set-Cookie"));
        verify(users, never()).updateLastLogin(anyString());
    }

    @Test
    void loginRejectsUnknownUserWithoutRevealingIt() throws Exception {
        when(users.findByUsername("ghost")).thenReturn(Optional.empty());

        FakeHttpContext http = login("ghost", PASSWORD);

        assertEquals(401, http.status());
        assertTrue(http.body().contains("Invalid credentials"));
    }

    @Test
    void loginRejectsDisabledAccount() throws Exception {
        User disabled = new User(8, "bob", passwordHash, "moderator", false, LocalDateTime.now(), null);
        when(users.findByUsername("bob")).thenReturn(Optional.of(disabled));

        FakeHttpContext http = login("bob", PASSWORD);

        assertEquals(401, http.status());
        assertNull(http.responseHeader("Set-Cookie"));
    }

    @Test
    void loginValidatesRequiredFieldsAndFormats() throws Exception {
        for (String body : new String[] { "{}", "{\"username\":\"alice\"}", "{\"password\":\"x\"}",
                "{\"username\":\" \",\"password\":\"x\"}", "not json" }) {
            FakeHttpContext http = FakeHttpContext.post("/api/auth/login").body(body);
            api.handleLogin(http.ctx());
            assertEquals(400, http.status(), body);
        }

        FakeHttpContext longName = FakeHttpContext.post("/api/auth/login")
                .body(json("a".repeat(51), PASSWORD));
        api.handleLogin(longName.ctx());
        assertEquals(400, longName.status());

        FakeHttpContext longPassword = FakeHttpContext.post("/api/auth/login")
                .body(json("alice", "p".repeat(129)));
        api.handleLogin(longPassword.ctx());
        assertEquals(400, longPassword.status());
    }

    @Test
    void tooManyFailedLoginsAreRateLimited() throws Exception {
        LoginRateLimiter strict = new LoginRateLimiter(true, 1, 300);
        AuthApi limited = apiWithLimiter(strict);

        FakeHttpContext first = FakeHttpContext.post("/api/auth/login").body(json("alice", "wrong"));
        limited.handleLogin(first.ctx());
        assertEquals(401, first.status());

        FakeHttpContext second = FakeHttpContext.post("/api/auth/login").body(json("alice", "wrong"));
        limited.handleLogin(second.ctx());
        assertEquals(429, second.status());
        assertNotNull(second.responseHeader("Retry-After"));
        assertTrue(second.body().contains("Too many login attempts"));
        verify(users, times(1)).findByUsername("alice");
    }

    @Test
    void loginRequiresAPasswordChangeWhenFlagged() throws Exception {
        when(users.isPasswordChangeRequired(7)).thenReturn(true);

        FakeHttpContext http = login("alice", PASSWORD);

        assertEquals(403, http.status());
        assertTrue(http.body().contains("\"mustChangePassword\":true"));
        assertNull(http.responseHeader("Set-Cookie"));
        verify(users, never()).updateLastLogin(anyString());
    }

    @Test
    void logoutRemovesSessionAndClearsCookie() throws Exception {
        String token = sessions.createSession("alice", 7, "moderator", Set.of(), true);
        FakeHttpContext http = FakeHttpContext.post("/api/auth/logout")
                .cookie(SessionManager.SESSION_COOKIE, token);

        api.handleLogout(http.ctx());

        assertEquals(200, http.status());
        assertEquals("{\"ok\":true}", http.body());
        assertNull(sessions.getSession(token));
        assertTrue(http.responseHeader("Set-Cookie").contains("Max-Age=0"));
    }

    @Test
    void logoutWithoutSessionStillSucceeds() throws Exception {
        FakeHttpContext http = FakeHttpContext.post("/api/auth/logout");

        api.handleLogout(http.ctx());

        assertEquals(200, http.status());
        assertNotNull(http.responseHeader("Set-Cookie"));
    }

    @Test
    void sessionEndpointReflectsTheCurrentSession() throws Exception {
        FakeHttpContext missing = FakeHttpContext.get("/api/auth/session");
        api.handleSession(missing.ctx());
        assertEquals(401, missing.status());

        FakeHttpContext disabled = FakeHttpContext.get("/api/auth/session");
        disabled.ctx().attribute(ApiSupport.SESSION_ATTRIBUTE,
                new Session("alice", System.currentTimeMillis(), 7, "admin", Set.of(), false));
        api.handleSession(disabled.ctx());
        assertEquals(401, disabled.status());

        FakeHttpContext valid = FakeHttpContext.get("/api/auth/session");
        valid.ctx().attribute(ApiSupport.SESSION_ATTRIBUTE,
                new Session("alice", System.currentTimeMillis(), 7, "moderator", Set.of(), true));
        api.handleSession(valid.ctx());
        assertEquals(200, valid.status());
        assertTrue(valid.body().contains("\"username\":\"alice\""));
        assertTrue(valid.body().contains("\"role\":\"moderator\""));
    }

    @Test
    void passwordChangeRehashesStoresAndRevokesSessions() throws Exception {
        String token = sessions.createSession("alice", 7, "moderator", Set.of(), true);

        FakeHttpContext http = FakeHttpContext.post("/api/auth/password").body(
                jsonForPasswordChange("alice", PASSWORD, "brand-new-pass"));
        api.handlePasswordChange(http.ctx());

        assertEquals(200, http.status());
        assertEquals("{\"ok\":true}", http.body());

        org.mockito.ArgumentCaptor<User> updated = org.mockito.ArgumentCaptor.forClass(User.class);
        verify(users).update(updated.capture());
        User stored = updated.getValue();
        assertEquals(7, stored.getId());
        assertEquals("alice", stored.getUsername());
        assertEquals("moderator", stored.getRole());
        assertTrue(stored.isEnabled());
        assertTrue(PasswordHasher.verify("brand-new-pass", stored.getPasswordHash()));
        assertFalse(PasswordHasher.verify(PASSWORD, stored.getPasswordHash()));
        verify(users).clearPasswordChangeRequired(7);
        assertNull(sessions.getSession(token));
    }

    @Test
    void passwordChangeRejectsWrongCurrentPassword() throws Exception {
        FakeHttpContext http = FakeHttpContext.post("/api/auth/password").body(
                jsonForPasswordChange("alice", "wrong", "brand-new-pass"));

        api.handlePasswordChange(http.ctx());

        assertEquals(401, http.status());
        verify(users, never()).update(any());
    }

    @Test
    void passwordChangeRejectsReusingTheSamePassword() throws Exception {
        FakeHttpContext http = FakeHttpContext.post("/api/auth/password").body(
                jsonForPasswordChange("alice", PASSWORD, PASSWORD));

        api.handlePasswordChange(http.ctx());

        assertEquals(400, http.status());
        verify(users, never()).update(any());
    }

    @Test
    void passwordChangeValidatesFieldsAndBounds() throws Exception {
        for (String body : new String[] { "{}", "{\"username\":\"alice\"}",
                "{\"username\":\"alice\",\"currentPassword\":\"s3cret\"}" }) {
            FakeHttpContext http = FakeHttpContext.post("/api/auth/password").body(body);
            api.handlePasswordChange(http.ctx());
            assertEquals(400, http.status(), body);
        }

        FakeHttpContext longName = FakeHttpContext.post("/api/auth/password")
                .body(jsonForPasswordChange("a".repeat(51), PASSWORD, "newpass"));
        api.handlePasswordChange(longName.ctx());
        assertEquals(400, longName.status());

        FakeHttpContext longPassword = FakeHttpContext.post("/api/auth/password")
                .body(jsonForPasswordChange("alice", PASSWORD, "p".repeat(129)));
        api.handlePasswordChange(longPassword.ctx());
        assertEquals(400, longPassword.status());
    }

    @Test
    void passwordChangeIsRateLimited() throws Exception {
        LoginRateLimiter strict = new LoginRateLimiter(true, 1, 300);
        AuthApi limited = apiWithLimiter(strict);

        FakeHttpContext first = FakeHttpContext.post("/api/auth/password")
                .body(jsonForPasswordChange("alice", "wrong", "newpass"));
        limited.handlePasswordChange(first.ctx());
        assertEquals(401, first.status());

        FakeHttpContext second = FakeHttpContext.post("/api/auth/password")
                .body(jsonForPasswordChange("alice", "wrong", "newpass"));
        limited.handlePasswordChange(second.ctx());
        assertEquals(429, second.status());
        assertNotNull(second.responseHeader("Retry-After"));
    }

    private static String jsonForPasswordChange(String username, String currentPassword, String newPassword) {
        return new com.google.gson.Gson().toJson(Map.of(
                "username", username, "currentPassword", currentPassword, "newPassword", newPassword));
    }
}
