package com.xl1te.modpanel.web.api;

import com.xl1te.modpanel.Main;
import com.xl1te.modpanel.testing.TestSupport;
import io.javalin.websocket.WsContext;
import org.bukkit.Server;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class LiveHubTest {

    private final Main plugin = mock(Main.class);
    private final Server server = mock(Server.class);
    private final WsContext playersOnly = mock(WsContext.class);
    private final WsContext detailOnly = mock(WsContext.class);
    private final LiveHub hub = new LiveHub(plugin, new ApiSupport(plugin, TestSupport.logger()));

    @BeforeEach
    void setUp() {
        hub.add("players", playersOnly, true, false);
        hub.add("detail", detailOnly, false, true);
    }

    @Test
    void inventoryBroadcastSkipsSocketsWithoutDetailPermission() {
        hub.broadcastInventory("Alex");

        verify(detailOnly).send(contains("\"player\":\"Alex\""));
        verify(playersOnly, never()).send(anyString());
    }

    @Test
    void playerBroadcastSkipsSocketsWithoutPlayersPermission() throws Exception {
        when(plugin.getServer()).thenReturn(server);
        when(server.isPrimaryThread()).thenReturn(true);
        doReturn(List.<Player>of()).when(server).getOnlinePlayers();
        when(server.getMaxPlayers()).thenReturn(20);

        hub.broadcastPlayers();

        verify(playersOnly).send(contains("\"type\":\"players\""));
        verify(detailOnly, never()).send(anyString());
    }
}
