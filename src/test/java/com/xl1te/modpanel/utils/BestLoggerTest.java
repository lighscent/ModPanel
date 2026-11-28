package com.xl1te.modpanel.utils;

import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.plugin.java.JavaPlugin;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class BestLoggerTest {

    private FileConfiguration config;
    private Logger jul;
    private BestLogger logger;

    @BeforeEach
    void setUp() {
        config = mock(FileConfiguration.class);
        jul = mock(Logger.class);
        JavaPlugin plugin = mock(JavaPlugin.class);
        when(plugin.getConfig()).thenReturn(config);
        when(plugin.getLogger()).thenReturn(jul);
        logger = new BestLogger(plugin);
    }

    @Test
    void privacyDisabledLeavesTheMessageUntouched() {
        when(config.getBoolean("web-server.ip-privacy", false)).thenReturn(false);
        String message = "Login from 192.168.1.42";

        assertEquals(message, logger.processMessage(message));
    }

    @Test
    void privacyEnabledMasksIpv4Addresses() {
        when(config.getBoolean("web-server.ip-privacy", false)).thenReturn(true);

        String masked = logger.processMessage("Login from 192.168.1.42 on port 25565");

        assertEquals("Login from 192.168.XX.XX on port 25565", masked);
    }

    @Test
    void privacyEnabledMasksIpv6Addresses() {
        when(config.getBoolean("web-server.ip-privacy", false)).thenReturn(true);
        String message = "Connection from 2001:db8:85a3:0:0:8a2e:370:7334";

        String masked = logger.processMessage(message);

        assertTrue(masked.contains("XXXX"), masked);
        assertFalse(masked.contains("7334"), masked);
    }

    @Test
    void messagesWithoutIpAreUnchangedWhenPrivacyIsEnabled() {
        when(config.getBoolean("web-server.ip-privacy", false)).thenReturn(true);

        assertEquals("No address here", logger.processMessage("No address here"));
    }

    @Test
    void infoAppliesMaskingBeforeLogging() {
        when(config.getBoolean("web-server.ip-privacy", false)).thenReturn(true);

        logger.info("Player 10.1.2.3 joined");

        verify(jul).info(contains("10.1.XX.XX"));
    }
}
