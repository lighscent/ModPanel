package com.xl1te.modpanel.testing;

import com.xl1te.modpanel.Main;
import com.xl1te.modpanel.database.DatabaseManager;
import com.xl1te.modpanel.utils.BestLogger;
import org.bukkit.configuration.file.FileConfiguration;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.util.Comparator;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.stream.Stream;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Real DatabaseManager on a file H2 database in a unique temp directory; no server or network. */
public final class H2Database implements AutoCloseable {

    public final Main plugin;
    public final DatabaseManager database;
    private final Path directory;

    private H2Database(Main plugin, DatabaseManager database, Path directory) {
        this.plugin = plugin;
        this.database = database;
        this.directory = directory;
    }

    public static H2Database create() throws Exception {
        Path directory = Files.createTempDirectory("modpanel-test");

        Main plugin = mock(Main.class);
        FileConfiguration config = mock(FileConfiguration.class);
        when(config.getString("storage.type", "h2")).thenReturn("h2");
        when(plugin.getConfig()).thenReturn(config);
        when(plugin.getDataFolder()).thenReturn(directory.toFile());
        Logger jul = Logger.getLogger("ModPanelTest");
        jul.setLevel(Level.SEVERE);
        when(plugin.getLogger()).thenReturn(jul);

        DatabaseManager database = new DatabaseManager(plugin, new BestLogger(plugin));
        database.initialize();
        try (Connection connection = database.getConnection()) {
            if (!connection.isValid(5)) {
                throw new IllegalStateException("H2 test database is not usable");
            }
        }
        return new H2Database(plugin, database, directory);
    }

    @Override
    public void close() {
        database.shutdown();
        try (Stream<Path> paths = Files.walk(directory)) {
            paths.sorted(Comparator.reverseOrder()).forEach(path -> {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException ignored) {
                    // best-effort cleanup: a locked file must not fail the suite
                }
            });
        } catch (IOException ignored) {
        }
    }
}
