package com.xl1te.modpanel.commands;

import com.xl1te.modpanel.Main;
import com.xl1te.modpanel.database.DatabaseManager;
import com.xl1te.modpanel.database.models.WebWhitelistEntry;
import com.xl1te.modpanel.database.repository.WebWhitelistRepository;
import com.xl1te.modpanel.testing.TestSupport;
import com.xl1te.modpanel.utils.BestLogger;
import com.xl1te.modpanel.commands.web.WebCommand;
import org.bukkit.Server;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class WebCommandTest {

    private Server server;
    private WebWhitelistRepository repository;
    private BestLogger logger;
    private WebCommand command;
    private List<String> messages;
    private CommandSender sender;

    @BeforeEach
    void setUp() {
        DatabaseManager database = mock(DatabaseManager.class);
        repository = mock(WebWhitelistRepository.class);
        when(database.getWebWhitelistRepository()).thenReturn(repository);
        Main plugin = TestSupport.plugin(database);
        server = mock(Server.class);
        when(plugin.getServer()).thenReturn(server);

        logger = TestSupport.logger();
        command = new WebCommand(plugin, logger);
        messages = new ArrayList<>();
        sender = TestSupport.recordingSender(messages);
    }

    private String output() {
        return String.join("\n", messages);
    }

    private void expectMessage(String fragment) {
        assertTrue(output().contains(fragment), "expected '" + fragment + "' in:\n" + output());
    }

    @Test
    void noArgumentsPrintsUsage() {
        command.execute(sender, new String[0]);

        expectMessage("Usage: /mp web");
        expectMessage("Subcommands: whitelist");
    }

    @Test
    void unknownSubcommandIsReported() {
        command.execute(sender, new String[] { "nope" });

        expectMessage("Unknown web subcommand: nope");
    }

    @Test
    void whitelistWithoutActionPrintsUsage() {
        command.execute(sender, new String[] { "whitelist" });

        expectMessage("Usage: /mp web whitelist");
    }

    @Test
    void addIpPersistsAndConfirms() throws Exception {
        when(repository.exists("192.0.2.10")).thenReturn(false);

        command.execute(sender, new String[] { "whitelist", "addip", "192.0.2.10" });

        verify(repository).add("192.0.2.10");
        expectMessage("IP added to web whitelist: 192.0.2.10");
        verify(logger).info(contains("addip"));
    }

    @Test
    void addIpReportsAlreadyWhitelistedAddress() throws Exception {
        when(repository.exists("192.0.2.10")).thenReturn(true);

        command.execute(sender, new String[] { "whitelist", "addip", "192.0.2.10" });

        verify(repository, never()).add(anyString());
        expectMessage("already whitelisted");
    }

    @Test
    void addIpRequiresExactlyOneArgument() throws Exception {
        command.execute(sender, new String[] { "whitelist", "addip" });

        expectMessage("Usage: /mp web whitelist addip <ip>");
        verify(repository, never()).add(anyString());
    }

    @Test
    void databaseErrorsAreReportedWithoutCrashing() throws Exception {
        when(repository.exists(anyString())).thenThrow(new SQLException("database offline"));

        command.execute(sender, new String[] { "whitelist", "addip", "192.0.2.10" });

        expectMessage("Database error: database offline");
        verify(logger).severe(contains("Web whitelist operation failed"));
    }

    @Test
    void removeIpDeletesExistingEntry() throws Exception {
        when(repository.exists("192.0.2.10")).thenReturn(true);

        command.execute(sender, new String[] { "whitelist", "removeip", "192.0.2.10" });

        verify(repository).remove("192.0.2.10");
        expectMessage("IP removed from web whitelist: 192.0.2.10");
    }

    @Test
    void removeIpReportsMissingEntry() throws Exception {
        when(repository.exists("192.0.2.10")).thenReturn(false);

        command.execute(sender, new String[] { "whitelist", "removeip", "192.0.2.10" });

        verify(repository, never()).remove(anyString());
        expectMessage("IP not found in whitelist: 192.0.2.10");
    }

    @Test
    void addPlayerUsesTheOnlinePlayersAddress() throws Exception {
        Player player = onlinePlayer("alice", "192.0.2.10");
        when(server.getPlayerExact("alice")).thenReturn(player);
        when(repository.exists("192.0.2.10")).thenReturn(false);

        command.execute(sender, new String[] { "whitelist", "add", "alice" });

        verify(repository).add("192.0.2.10");
        expectMessage("Player IP added to web whitelist: 192.0.2.10");
    }

    @Test
    void addPlayerRejectsOfflinePlayers() throws Exception {
        when(server.getPlayerExact("alice")).thenReturn(null);

        command.execute(sender, new String[] { "whitelist", "add", "alice" });

        expectMessage("Player not online: alice");
        verify(repository, never()).add(anyString());
    }

    @Test
    void removePlayerUsesTheOnlinePlayersAddress() throws Exception {
        Player player = onlinePlayer("alice", "192.0.2.10");
        when(server.getPlayerExact("alice")).thenReturn(player);
        when(repository.exists("192.0.2.10")).thenReturn(true);

        command.execute(sender, new String[] { "whitelist", "remove", "alice" });

        verify(repository).remove("192.0.2.10");
        expectMessage("Player IP removed from web whitelist: 192.0.2.10");
    }

    @Test
    void removePlayerRejectsOfflinePlayers() throws Exception {
        when(server.getPlayerExact("alice")).thenReturn(null);

        command.execute(sender, new String[] { "whitelist", "remove", "alice" });

        expectMessage("Player not online: alice");
        verify(repository, never()).remove(anyString());
    }

    @Test
    void listPrintsEveryEntry() throws Exception {
        when(repository.list()).thenReturn(List.of(
                new WebWhitelistEntry(1, "203.0.113.5", LocalDateTime.of(2025, 1, 1, 12, 0)),
                new WebWhitelistEntry(2, "203.0.113.6", LocalDateTime.of(2025, 1, 2, 12, 0))));

        command.execute(sender, new String[] { "whitelist", "list" });

        expectMessage("Web whitelist entries (2)");
        expectMessage("203.0.113.5");
        expectMessage("203.0.113.6");
    }

    @Test
    void unknownWhitelistActionIsReported() {
        command.execute(sender, new String[] { "whitelist", "toggle", "192.0.2.10" });

        expectMessage("Unknown action for web whitelist: toggle");
    }

    @Test
    void tabCompletionSuggestsSubcommandsActionsAndIps() throws Exception {
        assertEquals(List.of("whitelist"), command.tabComplete(sender, new String[0]));
        assertEquals(List.of("whitelist"), command.tabComplete(sender, new String[] { "wh" }));
        assertEquals(List.of("add", "addip"),
                command.tabComplete(sender, new String[] { "whitelist", "add" }));
        assertEquals(List.of("<ip>"), command.tabComplete(sender, new String[] { "whitelist", "addip", "" }));

        when(repository.list()).thenReturn(List.of(
                new WebWhitelistEntry(1, "10.1.2.3", LocalDateTime.now()),
                new WebWhitelistEntry(2, "192.168.1.1", LocalDateTime.now())));
        assertEquals(List.of("10.1.2.3"),
                command.tabComplete(sender, new String[] { "whitelist", "removeip", "10." }));

        Player alice = mock(Player.class);
        when(alice.getName()).thenReturn("alice");
        org.mockito.Mockito.doReturn(List.of(alice)).when(server).getOnlinePlayers();
        assertEquals(List.of("alice"),
                command.tabComplete(sender, new String[] { "whitelist", "add", "al" }));
    }

    private Player onlinePlayer(String name, String ip) throws Exception {
        Player player = mock(Player.class);
        when(player.getName()).thenReturn(name);
        when(player.isOnline()).thenReturn(true);
        InetSocketAddress address = mock(InetSocketAddress.class);
        when(address.getAddress()).thenReturn(InetAddress.getByName(ip));
        when(player.getAddress()).thenReturn(address);
        return player;
    }
}
