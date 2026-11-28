package com.xl1te.modpanel.database;

import com.xl1te.modpanel.database.models.IPBanEntry;
import com.xl1te.modpanel.database.models.User;
import com.xl1te.modpanel.database.models.WebWhitelistEntry;
import com.xl1te.modpanel.database.repository.IPBanRepository;
import com.xl1te.modpanel.database.repository.PermissionRepository;
import com.xl1te.modpanel.database.repository.UserRepository;
import com.xl1te.modpanel.database.repository.WebWhitelistRepository;
import com.xl1te.modpanel.testing.H2Database;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Intégration réelle des repositories sur H2 (même schéma que la production).
 * Données uniques par test : les tests sont indépendants et parallélisables.
 */
class RepositoryTest {

    private static H2Database h2;
    private static UserRepository users;
    private static PermissionRepository permissions;
    private static WebWhitelistRepository whitelist;
    private static IPBanRepository bans;

    @BeforeAll
    static void openDatabase() throws Exception {
        h2 = H2Database.create();
        users = h2.database.getUserRepository();
        permissions = h2.database.getPermissionRepository();
        whitelist = h2.database.getWebWhitelistRepository();
        bans = h2.database.getIpBanRepository();
    }

    @AfterAll
    static void closeDatabase() {
        h2.close();
    }

    private static final java.util.concurrent.atomic.AtomicInteger IP_SEQUENCE =
            new java.util.concurrent.atomic.AtomicInteger();

    private static String uniqueName() {
        return "u" + UUID.randomUUID().toString().substring(0, 8);
    }

    private static String uniqueIp() {
        int n = IP_SEQUENCE.incrementAndGet();
        return "198.18." + (n / 250) + "." + (n % 250);
    }

    private static User newUser(String username) {
        return new User(0, username, "hash", "moderator", true, LocalDateTime.now(), null);
    }

    @Test
    void userCrudRoundTrip() throws Exception {
        String name = uniqueName();
        int id = users.create(newUser(name));

        assertTrue(id > 0);
        Optional<User> byName = users.findByUsername(name);
        assertTrue(byName.isPresent());
        assertEquals(id, byName.get().getId());
        assertEquals("moderator", byName.get().getRole());
        assertTrue(byName.get().isEnabled());
        assertNotNull(byName.get().getCreatedAt());
        assertNull(byName.get().getLastLogin());

        Optional<User> byId = users.findById(id);
        assertTrue(byId.isPresent());
        assertEquals(name, byId.get().getUsername());
    }

    @Test
    void duplicateUsernameIsRejectedAsDuplicateKey() throws Exception {
        String name = uniqueName();
        users.create(newUser(name));

        SQLException error = assertThrows(SQLException.class, () -> users.create(newUser(name)));
        assertTrue(DatabaseManager.isDuplicateKey(error));
    }

    @Test
    void updateChangesPasswordRoleAndEnabledFlag() throws Exception {
        String name = uniqueName();
        int id = users.create(newUser(name));

        users.update(new User(id, name, "new-hash", "admin", false, LocalDateTime.now(), null));

        User updated = users.findById(id).orElseThrow();
        assertEquals("new-hash", updated.getPasswordHash());
        assertEquals("admin", updated.getRole());
        assertFalse(updated.isEnabled());
    }

    @Test
    void deleteRemovesUserAndCascadesPermissionsAndPasswordFlag() throws Exception {
        String name = uniqueName();
        int id = users.create(newUser(name));
        permissions.grant(id, "modpanel.stats");
        users.setPasswordChangeRequired(id);

        users.delete(name);

        assertTrue(users.findById(id).isEmpty());
        assertTrue(permissions.getPermissions(id).isEmpty());
        assertFalse(users.isPasswordChangeRequired(id));
    }

    @Test
    void listContainsCreatedUsers() throws Exception {
        String first = uniqueName();
        String second = uniqueName();
        users.create(newUser(first));
        users.create(newUser(second));

        Set<String> names = new java.util.HashSet<>();
        for (User user : users.list()) {
            names.add(user.getUsername());
        }

        assertTrue(names.contains(first));
        assertTrue(names.contains(second));
    }

    @Test
    void updateLastLoginSetsTheTimestamp() throws Exception {
        String name = uniqueName();
        int id = users.create(newUser(name));
        assertNull(users.findById(id).orElseThrow().getLastLogin());

        users.updateLastLogin(name);

        assertNotNull(users.findById(id).orElseThrow().getLastLogin());
    }

    @Test
    void passwordChangeRequiredFlagIsIdempotentAndClearable() throws Exception {
        String name = uniqueName();
        int id = users.create(newUser(name));
        assertFalse(users.isPasswordChangeRequired(id));

        users.setPasswordChangeRequired(id);
        users.setPasswordChangeRequired(id); // doublon silencieux
        assertTrue(users.isPasswordChangeRequired(id));

        users.clearPasswordChangeRequired(id);
        assertFalse(users.isPasswordChangeRequired(id));
    }

    @Test
    void permissionGrantGetRevokeAndClear() throws Exception {
        int first = users.create(newUser(uniqueName()));
        int second = users.create(newUser(uniqueName()));

        permissions.grant(first, "modpanel.stats");
        permissions.grant(first, "modpanel.players");
        assertEquals(Set.of("modpanel.stats", "modpanel.players"), permissions.getPermissions(first));

        permissions.revoke(first, "modpanel.stats");
        assertEquals(Set.of("modpanel.players"), permissions.getPermissions(first));

        permissions.clearAll(first);
        assertTrue(permissions.getPermissions(first).isEmpty());
        assertTrue(permissions.getPermissions(second).isEmpty());
    }

    @Test
    void duplicateGrantIsIgnored() throws Exception {
        int id = users.create(newUser(uniqueName()));

        permissions.grant(id, "modpanel.stats");
        permissions.grant(id, "modpanel.stats");

        assertEquals(Set.of("modpanel.stats"), permissions.getPermissions(id));
    }

    @Test
    void revokingUnknownPermissionIsNoOp() throws Exception {
        int id = users.create(newUser(uniqueName()));

        permissions.revoke(id, "modpanel.unknown");

        assertTrue(permissions.getPermissions(id).isEmpty());
    }

    @Test
    void whitelistAddExistsRemoveRoundTrip() throws Exception {
        String ip = uniqueIp();

        whitelist.add(ip);
        assertTrue(whitelist.exists(ip));

        List<WebWhitelistEntry> entries = whitelist.list();
        assertTrue(entries.stream().anyMatch(entry -> entry.getIp().equals(ip)));

        whitelist.remove(ip);
        assertFalse(whitelist.exists(ip));
    }

    @Test
    void addingTheSameWhitelistIpTwiceKeepsOneEntry() throws Exception {
        String ip = uniqueIp();

        whitelist.add(ip);
        whitelist.add(ip);

        long matches = whitelist.list().stream().filter(entry -> entry.getIp().equals(ip)).count();
        assertEquals(1, matches);
    }

    @Test
    void removingUnknownWhitelistIpIsNoOp() throws Exception {
        whitelist.remove("192.0.2.250");
    }

    @Test
    void banSaveInsertsThenUpdates() throws Exception {
        String ip = uniqueIp();
        Instant until = Instant.parse("2030-01-01T00:00:00Z");

        bans.save(new IPBanEntry(ip, 3, 1, until, false));
        IPBanEntry stored = bans.findByIp(ip).orElseThrow();
        assertEquals(3, stored.getFailureCount());
        assertEquals(1, stored.getBanCount());
        assertEquals(until, stored.getBannedUntil());
        assertFalse(stored.isPermanent());

        bans.save(new IPBanEntry(ip, 5, 2, null, true));
        IPBanEntry updated = bans.findByIp(ip).orElseThrow();
        assertEquals(5, updated.getFailureCount());
        assertEquals(2, updated.getBanCount());
        assertNull(updated.getBannedUntil());
        assertTrue(updated.isPermanent());
    }

    @Test
    void banDeleteRemovesTheRow() throws Exception {
        String ip = uniqueIp();
        bans.save(new IPBanEntry(ip, 1, 0, null, false));

        bans.delete(ip);

        assertTrue(bans.findByIp(ip).isEmpty());
    }
}
