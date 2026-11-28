package com.xl1te.modpanel.web.auth;

import com.xl1te.modpanel.database.DatabaseManager;
import com.xl1te.modpanel.database.repository.WebWhitelistRepository;
import com.xl1te.modpanel.testing.FakeHttpContext;
import com.xl1te.modpanel.testing.TestSupport;
import com.xl1te.modpanel.utils.BestLogger;
import io.javalin.http.Context;
import io.javalin.http.ForbiddenResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.sql.SQLException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class IPWhitelistTest {

    private DatabaseManager database;
    private WebWhitelistRepository repository;
    private BestLogger logger;
    private ConnectionLimiter permissiveLimiter;

    @BeforeEach
    void setUp() {
        logger = TestSupport.logger();
        database = mock(DatabaseManager.class);
        repository = mock(WebWhitelistRepository.class);
        when(database.getWebWhitelistRepository()).thenReturn(repository);
        permissiveLimiter = new ConnectionLimiter(false, 10, 60, 60, 2);
    }

    private IPWhitelist guard(boolean enabled, boolean proxyMode, String... configWhitelist) {
        return new IPWhitelist(permissiveLimiter, database, logger, proxyMode,
                enabled, List.of(configWhitelist));
    }

    private static Context context(String ip) {
        return FakeHttpContext.get("/dashboard").remoteAddr(ip).ctx();
    }

    @Test
    void disabledGuardLetsEveryIpThrough() {
        IPWhitelist guard = guard(false, false);

        assertDoesNotThrow(() -> guard.handle(context("10.0.0.5")));
        verifyNoInteractions(database);
    }

    @Test
    void configListedIpIsAllowedWithoutDatabaseLookup() {
        IPWhitelist guard = guard(true, false, "10.0.0.5");

        assertDoesNotThrow(() -> guard.handle(context("10.0.0.5")));
        verifyNoInteractions(database);
    }

    @Test
    void databaseWhitelistedIpIsAllowed() throws SQLException {
        when(repository.exists("10.0.0.5")).thenReturn(true);
        IPWhitelist guard = guard(true, false);

        assertDoesNotThrow(() -> guard.handle(context("10.0.0.5")));
    }

    @Test
    void unknownIpIsForbidden() throws SQLException {
        when(repository.exists(anyString())).thenReturn(false);
        IPWhitelist guard = guard(true, false);

        ForbiddenResponse error = assertThrows(ForbiddenResponse.class,
                () -> guard.handle(context("10.0.0.5")));
        assertTrue(error.getMessage().contains("not whitelisted"));
    }

    @Test
    void databaseFailureStillDeniesAccess() throws SQLException {
        when(repository.exists(anyString())).thenThrow(new SQLException("connection lost"));
        IPWhitelist guard = guard(true, false);

        assertThrows(ForbiddenResponse.class, () -> guard.handle(context("10.0.0.5")));
        verify(logger).warning(contains("Database error"));
    }

    @Test
    void allowedIpIsServedFromCache() throws SQLException {
        when(repository.exists("10.0.0.5")).thenReturn(true);
        IPWhitelist guard = guard(true, false);

        assertDoesNotThrow(() -> guard.handle(context("10.0.0.5")));
        when(repository.exists("10.0.0.5")).thenReturn(false);
        assertDoesNotThrow(() -> guard.handle(context("10.0.0.5")));

        verify(repository, times(1)).exists("10.0.0.5");
    }

    @Test
    void deniedIpIsServedFromCache() throws SQLException {
        when(repository.exists("10.0.0.5")).thenReturn(false);
        IPWhitelist guard = guard(true, false);

        assertThrows(ForbiddenResponse.class, () -> guard.handle(context("10.0.0.5")));
        when(repository.exists("10.0.0.5")).thenReturn(true);
        assertThrows(ForbiddenResponse.class, () -> guard.handle(context("10.0.0.5")));

        verify(repository, times(1)).exists("10.0.0.5");
    }

    @Test
    void invalidatingCachePicksUpNewWhitelistEntry() throws SQLException {
        when(repository.exists("10.0.0.5")).thenReturn(false);
        IPWhitelist guard = guard(true, false);
        assertThrows(ForbiddenResponse.class, () -> guard.handle(context("10.0.0.5")));

        guard.invalidateCache("10.0.0.5");
        when(repository.exists("10.0.0.5")).thenReturn(true);

        assertDoesNotThrow(() -> guard.handle(context("10.0.0.5")));
        verify(repository, times(2)).exists("10.0.0.5");
    }

    @Test
    void repeatedDenialsTriggerTheConnectionLimiter() throws SQLException {
        when(repository.exists(anyString())).thenReturn(false);
        ConnectionLimiter limiter = new ConnectionLimiter(true, 2, 60, 60, 5);
        IPWhitelist guard = new IPWhitelist(limiter, database, logger, false, true, List.of());

        assertThrows(ForbiddenResponse.class, () -> guard.handle(context("10.0.0.5")));
        ForbiddenResponse banned = assertThrows(ForbiddenResponse.class,
                () -> guard.handle(context("10.0.0.5")));

        assertTrue(banned.getMessage().contains("Too many requests"));
        verify(repository, times(1)).exists("10.0.0.5");
    }

    @Test
    void proxyModeUsesTheFirstForwardedForAddress() {
        IPWhitelist guard = guard(true, true, "203.0.113.9");
        Context ctx = FakeHttpContext.get("/dashboard")
                .remoteAddr("10.0.0.5")
                .requestHeader("X-Forwarded-For", "203.0.113.9, 10.1.1.1")
                .ctx();

        assertDoesNotThrow(() -> guard.handle(ctx));
        verifyNoInteractions(database);
    }

    @Test
    void withoutProxyModeForwardedForIsIgnored() {
        IPWhitelist guard = guard(true, false, "203.0.113.9");
        Context ctx = FakeHttpContext.get("/dashboard")
                .remoteAddr("10.0.0.5")
                .requestHeader("X-Forwarded-For", "203.0.113.9")
                .ctx();

        assertThrows(ForbiddenResponse.class, () -> guard.handle(ctx));
    }
}
