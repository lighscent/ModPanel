package com.xl1te.modpanel.web.api;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.xl1te.modpanel.Main;
import com.xl1te.modpanel.testing.FakeHttpContext;
import com.xl1te.modpanel.testing.TestSupport;
import com.xl1te.modpanel.web.auth.SessionManager.Session;
import io.javalin.http.Context;
import org.bukkit.Server;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public class ApiSupportTest {

    private final ApiSupport support = new ApiSupport(mock(Main.class), TestSupport.logger());

    @Test
    void strReadsValuesAndIgnoresNulls() {
        Map<String, Object> body = Map.of("username", "alice", "count", 3);

        assertEquals("alice", ApiSupport.str(body, "username"));
        assertEquals("3", ApiSupport.str(body, "count"));
        assertNull(ApiSupport.str(body, "missing"));
        Map<String, Object> withNull = new java.util.HashMap<>();
        withNull.put("username", null);
        assertNull(ApiSupport.str(withNull, "username"));
    }

    @Test
    void tryParseUuidAcceptsOnlyValidUuids() {
        UUID uuid = UUID.randomUUID();

        assertEquals(uuid, ApiSupport.tryParseUuid(uuid.toString()));
        assertNull(ApiSupport.tryParseUuid("not-a-uuid"));
        assertNull(ApiSupport.tryParseUuid(""));
        assertNull(ApiSupport.tryParseUuid(null));
    }

    @Test
    void asIntAcceptsJsonNumbersAndLegacyStrings() {
        assertEquals(7, ApiSupport.asInt(7));
        assertEquals(7, ApiSupport.asInt(7.0d));
        assertEquals(7, ApiSupport.asInt(7L));
        assertEquals(7, ApiSupport.asInt("7"));
        assertNull(ApiSupport.asInt(7.5d));
        assertNull(ApiSupport.asInt("7.5"));
        assertNull(ApiSupport.asInt("abc"));
        assertNull(ApiSupport.asInt(null));
    }

    @Test
    void usernamePatternEnforcesSchemaBounds() {
        assertTrue(ApiSupport.USERNAME_PATTERN.matcher("abc").matches());
        assertTrue(ApiSupport.USERNAME_PATTERN.matcher("a".repeat(50)).matches());
        assertTrue(ApiSupport.USERNAME_PATTERN.matcher("Alice_1.2-3").matches());

        assertFalse(ApiSupport.USERNAME_PATTERN.matcher("ab").matches());
        assertFalse(ApiSupport.USERNAME_PATTERN.matcher("a".repeat(51)).matches());
        assertFalse(ApiSupport.USERNAME_PATTERN.matcher("bad name").matches());
        assertFalse(ApiSupport.USERNAME_PATTERN.matcher("bad/name").matches());
        assertFalse(ApiSupport.USERNAME_PATTERN.matcher("").matches());
    }

    @Test
    void roleAndPermissionPatternsEnforceSchemaBounds() {
        assertTrue(ApiSupport.ROLE_PATTERN.matcher("moderator").matches());
        assertTrue(ApiSupport.ROLE_PATTERN.matcher("a".repeat(20)).matches());
        assertFalse(ApiSupport.ROLE_PATTERN.matcher("a".repeat(21)).matches());
        assertFalse(ApiSupport.ROLE_PATTERN.matcher("bad role").matches());
        assertFalse(ApiSupport.ROLE_PATTERN.matcher("").matches());

        assertTrue(ApiSupport.PERMISSION_PATTERN.matcher("modpanel.users.manage").matches());
        assertTrue(ApiSupport.PERMISSION_PATTERN.matcher("modpanel.*").matches());
        assertFalse(ApiSupport.PERMISSION_PATTERN.matcher("bad perm").matches());
        assertFalse(ApiSupport.PERMISSION_PATTERN.matcher("a".repeat(101)).matches());
        assertFalse(ApiSupport.PERMISSION_PATTERN.matcher("").matches());
    }

    @Test
    void hasPermissionHonoursRoleDisabledFlagAndGrantedPermission() {
        assertTrue(ApiSupport.hasPermission(session("admin", Set.of(), true), "anything"));
        assertTrue(ApiSupport.hasPermission(session("owner", Set.of(), true), "anything"));
        assertTrue(ApiSupport.hasPermission(session("moderator", Set.of("modpanel.stats"), true),
                "modpanel.stats"));
        assertFalse(ApiSupport.hasPermission(session("moderator", Set.of(), true), "modpanel.stats"));
        assertFalse(ApiSupport.hasPermission(session("admin", Set.of(), false), "anything"));
    }

    @Test
    void jsonBodyParsesValidJsonAndFallsBackToEmptyMap() {
        Context valid = FakeHttpContext.post("/")
                .body("{\"username\":\"alice\",\"enabled\":false}")
                .ctx();
        Map<String, Object> body = support.jsonBody(valid);
        assertEquals("alice", body.get("username"));
        assertEquals(Boolean.FALSE, body.get("enabled"));

        assertEquals(Map.of(), support.jsonBody(FakeHttpContext.post("/").body("not json").ctx()));
        assertEquals(Map.of(), support.jsonBody(FakeHttpContext.post("/").ctx()));
    }

    @Test
    void errorWritesStatusAndJsonMessage() {
        FakeHttpContext http = FakeHttpContext.get("/");

        ApiSupport.error(http.ctx(), 403, "Permission denied");

        assertEquals(403, http.status());
        JsonObject json = JsonParser.parseString(http.body()).getAsJsonObject();
        assertEquals("Permission denied", json.get("error").getAsString());
    }

    @Test
    void okWritesTheSuccessBody() {
        FakeHttpContext http = FakeHttpContext.get("/");

        ApiSupport.ok(http.ctx());

        assertEquals("{\"ok\":true}", http.body());
    }

    @Test
    void getTpsFallsBackWhenTheServerDoesNotExposeIt() {
        Main plugin = mock(Main.class);
        when(plugin.getServer()).thenReturn(mock(Server.class));
        ApiSupport apiSupport = new ApiSupport(plugin, TestSupport.logger());

        assertEquals(20.0, apiSupport.getTPS());
    }

    @Test
    void getTpsReadsPaperStyleDoubleArray() {
        Server server = mock(Server.class, org.mockito.Mockito.withSettings()
                .extraInterfaces(DoubleArrayTps.class));
        when(((DoubleArrayTps) server).getTPS()).thenReturn(new double[] { 19.5, 19.0, 18.0 });
        Main plugin = mock(Main.class);
        when(plugin.getServer()).thenReturn(server);

        assertEquals(19.5, new ApiSupport(plugin, TestSupport.logger()).getTPS());
    }

    @Test
    void getTpsReadsPaperStyleListAndIgnoresEmptyOnes() {
        Server server = mock(Server.class, org.mockito.Mockito.withSettings()
                .extraInterfaces(ListTps.class));
        when(((ListTps) server).getTPS()).thenReturn(List.of(18.25));
        Main plugin = mock(Main.class);
        when(plugin.getServer()).thenReturn(server);
        assertEquals(18.25, new ApiSupport(plugin, TestSupport.logger()).getTPS());

        when(((ListTps) server).getTPS()).thenReturn(List.of());
        assertEquals(20.0, new ApiSupport(plugin, TestSupport.logger()).getTPS());
    }

    private static Session session(String role, Set<String> permissions, boolean enabled) {
        return new Session("alice", System.currentTimeMillis(), 1, role, permissions, enabled);
    }

    public interface DoubleArrayTps {
        double[] getTPS();
    }

    public interface ListTps {
        List<Double> getTPS();
    }
}
