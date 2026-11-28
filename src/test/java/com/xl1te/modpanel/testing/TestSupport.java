package com.xl1te.modpanel.testing;

import com.xl1te.modpanel.Main;
import com.xl1te.modpanel.database.DatabaseManager;
import com.xl1te.modpanel.utils.BestLogger;
import org.bukkit.command.CommandSender;

import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Petites fabriques partagées par les tests (plugin, logger). */
public final class TestSupport {

    private TestSupport() {
    }

    /** Logger muet qui laisse passer les messages tels quels. */
    public static BestLogger logger() {
        BestLogger logger = mock(BestLogger.class);
        when(logger.processMessage(anyString())).thenAnswer(invocation -> invocation.getArgument(0));
        return logger;
    }

    public static Main plugin(DatabaseManager database) {
        Main plugin = mock(Main.class);
        when(plugin.getDatabaseManager()).thenReturn(database);
        Logger jul = Logger.getLogger("ModPanelTest");
        jul.setLevel(Level.SEVERE);
        when(plugin.getLogger()).thenReturn(jul);
        return plugin;
    }

    /** Exécuteur de commande qui collecte les messages envoyés. */
    public static CommandSender recordingSender(List<String> messages) {
        CommandSender sender = mock(CommandSender.class);
        when(sender.getName()).thenReturn("tester");
        doAnswer(invocation -> {
            messages.add(invocation.getArgument(0));
            return null;
        }).when(sender).sendMessage(anyString());
        return sender;
    }
}
