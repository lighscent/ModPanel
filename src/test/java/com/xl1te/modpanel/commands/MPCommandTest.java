package com.xl1te.modpanel.commands;

import com.xl1te.modpanel.Main;
import com.xl1te.modpanel.database.DatabaseManager;
import com.xl1te.modpanel.database.repository.WebWhitelistRepository;
import com.xl1te.modpanel.testing.TestSupport;
import com.xl1te.modpanel.utils.BestLogger;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class MPCommandTest {

    @TempDir
    Path dataFolder;

    private Main plugin;
    private BestLogger logger;
    private MPCommand command;
    private List<String> messages;
    private CommandSender sender;

    @BeforeEach
    void setUp() {
        DatabaseManager database = mock(DatabaseManager.class);
        when(database.getWebWhitelistRepository()).thenReturn(mock(WebWhitelistRepository.class));
        plugin = TestSupport.plugin(database);
        when(plugin.getDataFolder()).thenReturn(dataFolder.toFile());
        when(plugin.getResource("config.yml")).thenReturn(null);

        logger = TestSupport.logger();
        command = new MPCommand(plugin, logger);
        messages = new ArrayList<>();
        sender = TestSupport.recordingSender(messages);
    }

    private String output() {
        return String.join("\n", messages);
    }

    @Test
    void noArgumentsPrintsUsage() {
        command.onCommand(sender, mock(Command.class), "mp", new String[0]);

        assertTrue(output().contains("Usage: /mp <subcommand>"), output());
    }

    @Test
    void unknownSubcommandIsReported() {
        command.onCommand(sender, mock(Command.class), "mp", new String[] { "dance" });

        assertTrue(output().contains("Unknown subcommand: dance"), output());
    }

    @Test
    void reloadSucceedsWhenConfigFileIsMissing() {
        when(plugin.getWebServer()).thenReturn(null);

        command.onCommand(sender, mock(Command.class), "mp", new String[] { "reload" });

        assertTrue(output().contains("Configuration reloaded successfully!"), output());
        verify(logger).info(contains("Configuration reloaded by tester"));
    }

    @Test
    void reloadFailureIsReportedInsteadOfCrashing() {
        org.mockito.Mockito.doThrow(new IllegalStateException("disk read-only"))
                .when(plugin).saveDefaultConfig();

        command.onCommand(sender, mock(Command.class), "mp", new String[] { "reload" });

        assertTrue(output().contains("Failed to reload configuration"), output());
        verify(logger).severe(contains("Failed to reload configuration"));
    }

    @Test
    void webSubcommandIsDelegated() throws Exception {
        WebWhitelistRepository repository = mock(WebWhitelistRepository.class);
        when(plugin.getDatabaseManager().getWebWhitelistRepository()).thenReturn(repository);
        when(repository.list()).thenReturn(List.of());

        command.onCommand(sender, mock(Command.class), "mp", new String[] { "web", "whitelist", "list" });

        assertTrue(output().contains("Web whitelist entries (0)"), output());
    }

    @Test
    void tabCompletionSuggestsSubcommandsAndDelegatesToWeb() {
        assertEquals(List.of("reload", "web"),
                command.onTabComplete(sender, mock(Command.class), "mp", new String[] { "" }));
        assertEquals(List.of("reload"),
                command.onTabComplete(sender, mock(Command.class), "mp", new String[] { "re" }));
        assertEquals(List.of("remove", "removeip"),
                command.onTabComplete(sender, mock(Command.class), "mp",
                        new String[] { "web", "whitelist", "remove" }));
    }

    @Test
    void tabCompletionWithUnknownPrefixIsEmpty() {
        assertEquals(List.of(),
                command.onTabComplete(sender, mock(Command.class), "mp", new String[] { "zzz" }));
    }
}
