package com.xl1te.modpanel.web.api;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.xl1te.modpanel.Main;
import com.xl1te.modpanel.database.DatabaseManager;
import com.xl1te.modpanel.database.models.WebWhitelistEntry;
import com.xl1te.modpanel.database.repository.PermissionRepository;
import com.xl1te.modpanel.database.repository.UserRepository;
import com.xl1te.modpanel.database.repository.WebWhitelistRepository;
import com.xl1te.modpanel.testing.FakeHttpContext;
import com.xl1te.modpanel.testing.TestSupport;
import com.xl1te.modpanel.utils.BestLogger;
import com.xl1te.modpanel.web.auth.SessionManager;
import io.javalin.config.RoutesConfig;
import io.javalin.http.Handler;
import io.javalin.http.HandlerType;
import org.bukkit.Server;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.scheduler.BukkitScheduler;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ApiControllerTest {

    private static final String USERS = "/api/users";
    private static final String STATS = "/api/stats";

    private UserRepository users;
    private WebWhitelistRepository whitelist;
    private SessionManager sessions;
    private BestLogger logger;
    private Main plugin;
    private ApiController controller;

    @BeforeEach
    void setUp() {
        users = mock(UserRepository.class);
        DatabaseManager database = mock(DatabaseManager.class);
        when(database.getUserRepository()).thenReturn(users);
        when(database.getPermissionRepository()).thenReturn(mock(PermissionRepository.class));
        whitelist = mock(WebWhitelistRepository.class);
        when(database.getWebWhitelistRepository()).thenReturn(whitelist);

        plugin = TestSupport.plugin(database);
        FileConfiguration config = mock(FileConfiguration.class);
        when(config.getBoolean(anyString(), anyBoolean())).thenReturn(true);
        when(config.getInt(anyString(), anyInt())).thenReturn(5);
        when(config.getLong(anyString(), anyLong())).thenReturn(300L);
        when(plugin.getConfig()).thenReturn(config);

        logger = TestSupport.logger();
        sessions = new SessionManager();
        controller = new ApiController(plugin, sessions, logger, false);
    }

    private String session(String role, Set<String> permissions, boolean enabled) {
        return sessions.createSession("alice", 7, role, permissions, enabled);
    }

    private static FakeHttpContext request(String path, String token) {
        FakeHttpContext http = FakeHttpContext.get(path);
        if (token != null) {
            http.cookie(SessionManager.SESSION_COOKIE, token);
        }
        return http;
    }

    @Test
    void protectedEndpointWithoutSessionIsUnauthorized() {
        FakeHttpContext http = request(STATS, null);

        controller.handle(http.ctx());

        assertEquals(401, http.status());
        assertTrue(http.body().contains("Unauthorized"));
    }

    @Test
    void unknownOrExpiredTokenIsUnauthorized() {
        FakeHttpContext http = request(STATS, "ghost-token");

        controller.handle(http.ctx());

        assertEquals(401, http.status());
    }

    @Test
    void unknownApiPathIsNotFound() {
        FakeHttpContext http = request("/api/nope", session("admin", Set.of(), true));

        controller.handle(http.ctx());

        assertEquals(404, http.status());
        assertTrue(http.body().contains("Not found"));
    }

    @Test
    void missingPermissionIsForbidden() {
        FakeHttpContext http = request(USERS, session("moderator", Set.of(), true));

        controller.handle(http.ctx());

        assertEquals(403, http.status());
        assertTrue(http.body().contains("Permission denied"));
    }

    @Test
    void disabledSessionIsForbiddenEvenForAdmins() {
        FakeHttpContext http = request(USERS, session("admin", Set.of(), false));

        controller.handle(http.ctx());

        assertEquals(403, http.status());
    }

    @Test
    void grantedPermissionReachesTheHandler() throws Exception {
        when(users.list()).thenReturn(List.of());
        FakeHttpContext http = request(USERS, session("moderator", Set.of("modpanel.users.view"), true));

        controller.handle(http.ctx());

        assertEquals(200, http.status());
        assertEquals("[]", http.body());
    }

    @Test
    void adminAndOwnerRolesBypassPermissionChecks() throws Exception {
        when(users.list()).thenReturn(List.of());
        for (String role : new String[] { "admin", "owner" }) {
            FakeHttpContext http = request(USERS, session(role, Set.of(), true));

            controller.handle(http.ctx());

            assertEquals(200, http.status(), role);
            assertEquals("[]", http.body(), role);
        }
    }

    @Test
    void sessionCookieAuthenticatesRequests() {
        String token = session("moderator", Set.of(), true);
        FakeHttpContext http = request("/api/auth/session", token);

        controller.handle(http.ctx());

        assertEquals(200, http.status());
        assertTrue(http.body().contains("\"username\":\"alice\""));
    }

    @Test
    void bearerTokenAuthenticatesRequests() {
        String token = session("moderator", Set.of(), true);
        FakeHttpContext http = FakeHttpContext.get("/api/auth/session")
                .requestHeader("Authorization", "Bearer " + token);

        controller.handle(http.ctx());

        assertEquals(200, http.status());
        assertTrue(http.body().contains("\"username\":\"alice\""));
    }

    @Test
    void preSessionEndpointsDoNotRequireAuthentication() {
        FakeHttpContext loginWithNoBody = FakeHttpContext.post("/api/auth/login").body("{}");
        controller.handle(loginWithNoBody.ctx());
        assertEquals(400, loginWithNoBody.status());

        FakeHttpContext passwordWithNoBody = FakeHttpContext.post("/api/auth/password").body("{}");
        controller.handle(passwordWithNoBody.ctx());
        assertEquals(400, passwordWithNoBody.status());

        FakeHttpContext logout = FakeHttpContext.post("/api/auth/logout");
        controller.handle(logout.ctx());
        assertEquals(200, logout.status());
    }

    @Test
    void handlerExceptionBecomesInternalServerErrorWithoutLeakingDetails() throws Exception {
        when(users.list()).thenThrow(new SQLException("secret connection string"));
        FakeHttpContext http = request(USERS, session("admin", Set.of(), true));

        controller.handle(http.ctx());

        assertEquals(500, http.status());
        assertEquals("{\"error\":\"Internal server error\"}", http.body());
        verify(logger).severe(contains(USERS));
    }

    @Test
    void schedulerTimeoutBecomesServiceUnavailable() throws Exception {
        Server server = mock(Server.class);
        BukkitScheduler scheduler = mock(BukkitScheduler.class);
        when(plugin.getServer()).thenReturn(server);
        when(server.getScheduler()).thenReturn(scheduler);
        @SuppressWarnings("unchecked")
        Future<Object> future = mock(Future.class);
        when(scheduler.callSyncMethod(any(), any())).thenReturn(future);
        when(future.get(anyLong(), any(TimeUnit.class))).thenThrow(new TimeoutException());

        FakeHttpContext http = request("/api/players", session("moderator", Set.of("modpanel.players"), true));
        controller.handle(http.ctx());

        assertEquals(503, http.status());
        assertTrue(http.body().contains("Server busy"));
    }

    @Test
    void statsEndpointSerialisesTheServerSnapshot() throws Exception {
        Server server = inlineServer();
        doReturn(List.of()).when(server).getOnlinePlayers();
        when(server.getMaxPlayers()).thenReturn(20);
        when(server.getVersion()).thenReturn("git-Paper-123");
        when(server.getName()).thenReturn("Test Server");

        FakeHttpContext http = request("/api/stats", session("moderator", Set.of("modpanel.stats"), true));
        controller.handle(http.ctx());

        assertEquals(200, http.status());
        JsonObject json = JsonParser.parseString(http.body()).getAsJsonObject();
        assertEquals(0, json.get("playerCount").getAsInt());
        assertEquals(20, json.get("maxPlayers").getAsInt());
        assertEquals(20.0, json.get("tps").getAsDouble());
        assertEquals("git-Paper-123", json.get("mcVersion").getAsString());
        assertEquals("Test Server", json.get("serverName").getAsString());
        assertTrue(json.get("timestamp").getAsString().contains("T"));
    }

    @Test
    void playersEndpointReturnsAnEmptyArrayWithoutPlayers() throws Exception {
        Server server = inlineServer();
        doReturn(List.of()).when(server).getOnlinePlayers();

        FakeHttpContext http = request("/api/players", session("moderator", Set.of("modpanel.players"), true));
        controller.handle(http.ctx());

        assertEquals(200, http.status());
        assertEquals("[]", http.body());
    }

    @Test
    void playerDetailValidatesTheUuidQueryParameter() {
        FakeHttpContext missing = request("/api/players/detail",
                session("moderator", Set.of("modpanel.player.detail"), true));
        controller.handle(missing.ctx());
        assertEquals(400, missing.status());

        FakeHttpContext invalid = request("/api/players/detail",
                session("moderator", Set.of("modpanel.player.detail"), true))
                .query("uuid", "not-a-uuid");
        controller.handle(invalid.ctx());
        assertEquals(400, invalid.status());
    }

    @Test
    void playerDetailReturnsNotFoundForOfflinePlayers() throws Exception {
        Server server = inlineServer();
        UUID uuid = UUID.randomUUID();
        when(server.getPlayer(uuid)).thenReturn(null);

        FakeHttpContext http = request("/api/players/detail",
                session("moderator", Set.of("modpanel.player.detail"), true)).query("uuid", uuid.toString());
        controller.handle(http.ctx());

        assertEquals(404, http.status());
        assertTrue(http.body().contains("Player not found"));
    }

    @Test
    void whitelistEndpointListsDatabaseEntries() throws Exception {
        when(whitelist.list()).thenReturn(List.of(
                new WebWhitelistEntry(1, "203.0.113.5", LocalDateTime.of(2025, 1, 1, 12, 0))));

        FakeHttpContext http = request("/api/whitelist",
                session("moderator", Set.of("modpanel.whitelist"), true));
        controller.handle(http.ctx());

        assertEquals(200, http.status());
        var array = JsonParser.parseString(http.body()).getAsJsonArray();
        assertEquals(1, array.size());
        assertEquals("203.0.113.5", array.get(0).getAsJsonObject().get("ip").getAsString());
    }

    private Server inlineServer() {
        Server server = mock(Server.class);
        BukkitScheduler scheduler = mock(BukkitScheduler.class);
        when(plugin.getServer()).thenReturn(server);
        when(server.getScheduler()).thenReturn(scheduler);
        when(scheduler.callSyncMethod(any(), any())).thenAnswer(invocation -> {
            Callable<?> task = invocation.getArgument(1);
            return CompletableFuture.completedFuture(task.call());
        });
        return server;
    }

    @Test
    void configEndpointReturnsTheItemIconsBase() {
        FakeHttpContext http = request("/api/config", session("admin", Set.of(), true));

        controller.handle(http.ctx());

        assertEquals(200, http.status());
        assertEquals("", JsonParser.parseString(http.body()).getAsJsonObject().get("itemIconsUrl").getAsString());
    }

    @Test
    void everyApiEndpointIsRegisteredExactlyOnce() {
        RoutesConfig routes = mock(RoutesConfig.class);

        controller.registerApiRoutes(routes);

        ArgumentCaptor<String> paths = ArgumentCaptor.forClass(String.class);
        verify(routes, times(14)).addHttpHandler(any(HandlerType.class), paths.capture(), any(Handler.class));
        assertEquals(Set.of(
                "/api/auth/login", "/api/auth/logout", "/api/auth/password", "/api/auth/session",
                "/api/config", "/api/stats", "/api/players", "/api/players/detail",
                "/api/users", "/api/users/create", "/api/users/update", "/api/users/delete",
                "/api/permissions", "/api/whitelist"), new HashSet<>(paths.getAllValues()));
    }
}
