package com.xl1te.modpanel.database;

import com.xl1te.modpanel.Main;
import com.xl1te.modpanel.testing.H2Database;
import com.xl1te.modpanel.testing.TestSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

class DatabaseManagerTest {

    private H2Database h2;

    @BeforeEach
    void startDatabase() throws Exception {
        h2 = H2Database.create();
    }

    @AfterEach
    void stopDatabase() {
        h2.close();
    }

    @Test
    void repositoriesAndConnectionsAreUnavailableBeforeInitialization() {
        DatabaseManager database = new DatabaseManager(mock(Main.class), TestSupport.logger());

        assertThrows(IllegalStateException.class, database::getUserRepository);
        assertThrows(IllegalStateException.class, database::getPermissionRepository);
        assertThrows(IllegalStateException.class, database::getWebWhitelistRepository);
        assertThrows(IllegalStateException.class, database::getIpBanRepository);
        assertThrows(SQLException.class, database::getConnection);

        database.shutdown();
    }

    @Test
    void initializationCreatesEveryTableAndRepository() throws Exception {
        assertEquals(DatabaseManager.Dialect.H2, h2.database.getDialect());
        assertNotNull(h2.database.getUserRepository());
        assertNotNull(h2.database.getPermissionRepository());
        assertNotNull(h2.database.getWebWhitelistRepository());
        assertNotNull(h2.database.getIpBanRepository());

        for (String table : new String[] { "users", "user_permissions", "password_change_required",
                "web_whitelist", "web_bans", "schema_version" }) {
            try (Connection connection = h2.database.getConnection();
                    Statement statement = connection.createStatement();
                    ResultSet resultSet = statement.executeQuery("SELECT COUNT(*) FROM " + table)) {
                assertTrue(resultSet.next(), table);
            }
        }
    }

    @Test
    void migrationIsRecordedAndIdempotent() throws Exception {
        try (Connection connection = h2.database.getConnection()) {
            new SchemaMigrator().migrate(connection);
            new SchemaMigrator().migrate(connection);

            try (Statement statement = connection.createStatement();
                    ResultSet resultSet = statement
                            .executeQuery("SELECT COUNT(*), MAX(version) FROM schema_version")) {
                assertTrue(resultSet.next());
                assertEquals(1, resultSet.getInt(1));
                assertEquals(SchemaMigrator.SCHEMA_VERSION, resultSet.getInt(2));
            }
        }
    }

    @Test
    void duplicateKeyDetectionRecognisesH2AndMariaDbCodesOnly() {
        assertTrue(DatabaseManager.isDuplicateKey(new SQLException("duplicate", "23505", 23505)));
        assertTrue(DatabaseManager.isDuplicateKey(new SQLException("duplicate", "23000", 1062)));
        assertFalse(DatabaseManager.isDuplicateKey(new SQLException("foreign key", "23506", 23506)));
        assertFalse(DatabaseManager.isDuplicateKey(new SQLException("unknown")));
        assertFalse(DatabaseManager.isDuplicateKey(null));
    }
}
