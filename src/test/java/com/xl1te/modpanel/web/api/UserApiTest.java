package com.xl1te.modpanel.web.api;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.xl1te.modpanel.Main;
import com.xl1te.modpanel.database.DatabaseManager;
import com.xl1te.modpanel.database.models.User;
import com.xl1te.modpanel.database.repository.PermissionRepository;
import com.xl1te.modpanel.database.repository.UserRepository;
import com.xl1te.modpanel.testing.FakeHttpContext;
import com.xl1te.modpanel.testing.TestSupport;
import com.xl1te.modpanel.web.auth.PasswordHasher;
import com.xl1te.modpanel.web.auth.SessionManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class UserApiTest {

    private UserRepository users;
    private PermissionRepository permissions;
    private SessionManager sessions;
    private UserApi api;
    private User alice;

    @BeforeEach
    void setUp() throws Exception {
        users = mock(UserRepository.class);
        permissions = mock(PermissionRepository.class);
        DatabaseManager database = mock(DatabaseManager.class);
        when(database.getUserRepository()).thenReturn(users);
        when(database.getPermissionRepository()).thenReturn(permissions);
        Main plugin = TestSupport.plugin(database);

        sessions = new SessionManager();
        api = new UserApi(plugin, sessions, new ApiSupport(plugin, TestSupport.logger()));
        alice = new User(7, "alice", "old-hash", "moderator", true,
                LocalDateTime.of(2025, 1, 2, 3, 4), null);
        when(users.findById(7)).thenReturn(Optional.of(alice));
    }

    private static String json(Object... keyValues) {
        Map<String, Object> body = new LinkedHashMap<>();
        for (int i = 0; i < keyValues.length; i += 2) {
            body.put((String) keyValues[i], keyValues[i + 1]);
        }
        return com.xl1te.modpanel.utils.GsonProvider.get().toJson(body);
    }

    private static FakeHttpContext post(String path, String body) {
        return FakeHttpContext.post(path).body(body);
    }

    @Test
    void listSerialisesUsersIncludingMissingDates() throws Exception {
        User bob = new User(8, "bob", "h", "moderator", false,
                LocalDateTime.of(2025, 3, 3, 9, 0), null);
        User carol = new User(9, "carol", "h", "admin", true,
                LocalDateTime.of(2025, 1, 1, 10, 0), LocalDateTime.of(2025, 2, 2, 11, 0));
        when(users.list()).thenReturn(List.of(carol, bob));

        FakeHttpContext http = FakeHttpContext.get("/api/users");
        api.handleUsers(http.ctx());

        JsonArray array = JsonParser.parseString(http.body()).getAsJsonArray();
        assertEquals(2, array.size());
        JsonObject first = array.get(0).getAsJsonObject();
        assertEquals(9, first.get("id").getAsInt());
        assertEquals("carol", first.get("username").getAsString());
        assertEquals("admin", first.get("role").getAsString());
        assertTrue(first.get("enabled").getAsBoolean());
        assertEquals("2025-01-01T10:00", first.get("createdAt").getAsString());
        assertEquals("2025-02-02T11:00", first.get("lastLogin").getAsString());

        JsonObject second = array.get(1).getAsJsonObject();
        assertEquals("", second.get("lastLogin").getAsString());
        assertFalse(second.get("enabled").getAsBoolean());
    }

    @Test
    void createHashesPasswordAndGrantsDefaultPermissions() throws Exception {
        when(users.findByUsername("bob")).thenReturn(Optional.empty());
        when(users.create(any(User.class))).thenReturn(11);

        FakeHttpContext http = post("/api/users/create", json("username", "bob", "password", "secret"));
        api.handleUserCreate(http.ctx());

        assertEquals(200, http.status());
        assertTrue(http.body().contains("\"ok\":true"));
        ArgumentCaptor<User> created = ArgumentCaptor.forClass(User.class);
        verify(users).create(created.capture());
        User stored = created.getValue();
        assertEquals("bob", stored.getUsername());
        assertEquals("moderator", stored.getRole());
        assertTrue(stored.isEnabled());
        assertTrue(PasswordHasher.verify("secret", stored.getPasswordHash()));
        verify(permissions).grant(11, "modpanel.stats");
        verify(permissions).grant(11, "modpanel.players");
    }

    @Test
    void createAcceptsAnExplicitValidRole() throws Exception {
        when(users.findByUsername("boss")).thenReturn(Optional.empty());
        when(users.create(any(User.class))).thenReturn(12);

        FakeHttpContext http = post("/api/users/create",
                json("username", "boss", "password", "secret", "role", "owner"));
        api.handleUserCreate(http.ctx());

        assertEquals(200, http.status());
        ArgumentCaptor<User> created = ArgumentCaptor.forClass(User.class);
        verify(users).create(created.capture());
        assertEquals("owner", created.getValue().getRole());
    }

    @Test
    void createRejectsInvalidInput() throws Exception {
        for (String username : new String[] { "ab", "bad name", "a".repeat(51), "bad/name" }) {
            FakeHttpContext http = post("/api/users/create", json("username", username, "password", "secret"));
            api.handleUserCreate(http.ctx());
            assertEquals(400, http.status(), username);
        }
        for (String password : new String[] { "", " ", "p".repeat(129) }) {
            FakeHttpContext http = post("/api/users/create", json("username", "bob", "password", password));
            api.handleUserCreate(http.ctx());
            assertEquals(400, http.status(), "password length " + password.length());
        }
        for (String role : new String[] { "bad role", "r".repeat(21) }) {
            FakeHttpContext http = post("/api/users/create",
                    json("username", "bob", "password", "secret", "role", role));
            api.handleUserCreate(http.ctx());
            assertEquals(400, http.status(), role);
        }
        verify(users, never()).create(any());
    }

    @Test
    void createRejectsDuplicateUsername() throws Exception {
        when(users.findByUsername("alice")).thenReturn(Optional.of(alice));

        FakeHttpContext http = post("/api/users/create", json("username", "alice", "password", "secret"));
        api.handleUserCreate(http.ctx());

        assertEquals(409, http.status());
        assertTrue(http.body().contains("already taken"));
        verify(users, never()).create(any());
    }

    @Test
    void createMapsDuplicateKeyRaceToConflict() throws Exception {
        when(users.findByUsername("bob")).thenReturn(Optional.empty());
        when(users.create(any(User.class))).thenThrow(new SQLException("duplicate", "23505", 23505));

        FakeHttpContext http = post("/api/users/create", json("username", "bob", "password", "secret"));
        api.handleUserCreate(http.ctx());

        assertEquals(409, http.status());
    }

    @Test
    void createPropagatesUnexpectedDatabaseErrors() throws Exception {
        when(users.findByUsername("bob")).thenReturn(Optional.empty());
        when(users.create(any(User.class))).thenThrow(new SQLException("disk full"));

        FakeHttpContext http = post("/api/users/create", json("username", "bob", "password", "secret"));

        assertThrows(SQLException.class, () -> api.handleUserCreate(http.ctx()));
    }

    @Test
    void updateValidatesIdAndUserExistence() throws Exception {
        FakeHttpContext badId = post("/api/users/update", json("id", "abc"));
        api.handleUserUpdate(badId.ctx());
        assertEquals(400, badId.status());

        FakeHttpContext missingId = post("/api/users/update", "{}");
        api.handleUserUpdate(missingId.ctx());
        assertEquals(400, missingId.status());

        when(users.findById(99)).thenReturn(Optional.empty());
        FakeHttpContext unknown = post("/api/users/update", json("id", 99));
        api.handleUserUpdate(unknown.ctx());
        assertEquals(404, unknown.status());
    }

    @Test
    void updateRejectsInvalidRoleOrEnabledFlag() throws Exception {
        FakeHttpContext badRole = post("/api/users/update", json("id", 7, "role", "bad role"));
        api.handleUserUpdate(badRole.ctx());
        assertEquals(400, badRole.status());

        FakeHttpContext badEnabled = post("/api/users/update", json("id", 7, "enabled", "maybe"));
        api.handleUserUpdate(badEnabled.ctx());
        assertEquals(400, badEnabled.status());
    }

    @Test
    void passwordChangeByAdminForcesChangeAndRevokesSessions() throws Exception {
        String token = sessions.createSession("alice", 7, "moderator", Set.of(), true);

        FakeHttpContext http = post("/api/users/update", json("id", 7, "password", "newpass"));
        api.handleUserUpdate(http.ctx());

        assertEquals(200, http.status());
        ArgumentCaptor<User> updated = ArgumentCaptor.forClass(User.class);
        verify(users).update(updated.capture());
        assertTrue(PasswordHasher.verify("newpass", updated.getValue().getPasswordHash()));
        assertEquals("moderator", updated.getValue().getRole());
        assertTrue(updated.getValue().isEnabled());
        verify(users).setPasswordChangeRequired(7);
        assertNull(sessions.getSession(token));
    }

    @Test
    void plainUpdateKeepsPasswordAndRefreshesSessionSnapshot() throws Exception {
        String token = sessions.createSession("alice", 7, "moderator", Set.of(), true);
        when(permissions.getPermissions(7)).thenReturn(Set.of("modpanel.users.view"));

        FakeHttpContext http = post("/api/users/update", json("id", 7, "role", "admin"));
        api.handleUserUpdate(http.ctx());

        assertEquals(200, http.status());
        ArgumentCaptor<User> updated = ArgumentCaptor.forClass(User.class);
        verify(users).update(updated.capture());
        assertEquals("old-hash", updated.getValue().getPasswordHash());
        assertEquals("admin", updated.getValue().getRole());
        verify(users, never()).setPasswordChangeRequired(anyInt());
        SessionManager.Session session = sessions.getSession(token);
        assertNotNull(session);
        assertEquals("admin", session.role());
        assertTrue(session.permissions().contains("modpanel.users.view"));
    }

    @Test
    void disablingAnAccountRevokesItsSessions() throws Exception {
        String token = sessions.createSession("alice", 7, "moderator", Set.of(), true);

        FakeHttpContext http = post("/api/users/update", json("id", 7, "enabled", false));
        api.handleUserUpdate(http.ctx());

        assertEquals(200, http.status());
        ArgumentCaptor<User> updated = ArgumentCaptor.forClass(User.class);
        verify(users).update(updated.capture());
        assertFalse(updated.getValue().isEnabled());
        assertNull(sessions.getSession(token));
    }

    @Test
    void deleteValidatesUsernameAndRevokesSessions() throws Exception {
        FakeHttpContext missing = post("/api/users/delete", "{}");
        api.handleUserDelete(missing.ctx());
        assertEquals(400, missing.status());

        FakeHttpContext blank = post("/api/users/delete", json("username", " "));
        api.handleUserDelete(blank.ctx());
        assertEquals(400, blank.status());

        String token = sessions.createSession("alice", 7, "moderator", Set.of(), true);
        FakeHttpContext http = post("/api/users/delete", json("username", "alice"));
        api.handleUserDelete(http.ctx());

        assertEquals(200, http.status());
        verify(users).delete("alice");
        assertNull(sessions.getSession(token));
    }

    @Test
    void permissionsEndpointValidatesInput() throws Exception {
        FakeHttpContext badUserId = post("/api/permissions",
                json("action", "grant", "permission", "modpanel.stats"));
        api.handlePermissions(badUserId.ctx());
        assertEquals(400, badUserId.status());

        FakeHttpContext badAction = post("/api/permissions",
                json("userId", 7, "action", "toggle", "permission", "modpanel.stats"));
        api.handlePermissions(badAction.ctx());
        assertEquals(400, badAction.status());

        FakeHttpContext badPermission = post("/api/permissions",
                json("userId", 7, "action", "grant", "permission", "bad perm"));
        api.handlePermissions(badPermission.ctx());
        assertEquals(400, badPermission.status());

        when(users.findById(99)).thenReturn(Optional.empty());
        FakeHttpContext unknownUser = post("/api/permissions",
                json("userId", 99, "action", "grant", "permission", "modpanel.stats"));
        api.handlePermissions(unknownUser.ctx());
        assertEquals(404, unknownUser.status());
    }

    @Test
    void grantAndRevokeRefreshActiveSessions() throws Exception {
        String token = sessions.createSession("alice", 7, "moderator", Set.of(), true);
        when(permissions.getPermissions(7)).thenReturn(Set.of("modpanel.users.view"));

        FakeHttpContext grant = post("/api/permissions",
                json("userId", 7, "action", "grant", "permission", "modpanel.users.view"));
        api.handlePermissions(grant.ctx());

        assertEquals(200, grant.status());
        verify(permissions).grant(7, "modpanel.users.view");
        assertTrue(sessions.getSession(token).permissions().contains("modpanel.users.view"));

        when(permissions.getPermissions(7)).thenReturn(Set.of());
        FakeHttpContext revoke = post("/api/permissions",
                json("userId", 7, "action", "revoke", "permission", "modpanel.users.view"));
        api.handlePermissions(revoke.ctx());

        assertEquals(200, revoke.status());
        verify(permissions).revoke(7, "modpanel.users.view");
        assertTrue(sessions.getSession(token).permissions().isEmpty());
    }
}
