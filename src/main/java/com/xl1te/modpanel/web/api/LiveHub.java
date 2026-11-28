package com.xl1te.modpanel.web.api;

import com.xl1te.modpanel.Main;
import io.javalin.websocket.WsCloseStatus;
import io.javalin.websocket.WsContext;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Live socket registry and permission-gated player/inventory broadcasts. */
public class LiveHub {

    private final Main plugin;
    private final ApiSupport support;
    private final ConcurrentHashMap<String, Client> sockets = new ConcurrentHashMap<>();
    private volatile boolean closing = false;
    private BukkitTask heartbeat;

    public LiveHub(Main plugin, ApiSupport support) {
        this.plugin = plugin;
        this.support = support;
    }

    private record Client(WsContext ctx, boolean players, boolean detail) {
    }

    public void add(String id, WsContext ctx, boolean players, boolean detail) {
        sockets.put(id, new Client(ctx, players, detail));
    }

    public void remove(String id) {
        sockets.remove(id);
    }

    public boolean isClosing() {
        return closing;
    }

    /** Puts the hub back in service after /mp reload; the hub survives a restart. */
    public synchronized void reset() {
        closing = false;
        sockets.clear();
    }

    /**
     * Periodic ping via the Bukkit scheduler (30s) keeps idle connections open
     * behind proxies without a dedicated thread. Cancelled when the plugin is
     * disabled, so there is no classloader leak.
     */
    public synchronized void startHeartbeat() {
        if (heartbeat != null) {
            return;
        }
        heartbeat = plugin.getServer().getScheduler().runTaskTimerAsynchronously(plugin, () -> {
            sockets.forEach((id, client) -> {
                try {
                    client.ctx().sendPing();
                } catch (Exception e) {
                    sockets.remove(id);
                }
            });
        }, 20L * 30, 20L * 30);
    }

    /** Closes every socket before Jetty stops. */
    public void closeAll() {
        closing = true;
        sockets.forEach((id, client) -> {
            try {
                client.ctx().closeSession(WsCloseStatus.SERVICE_RESTART, "Server stopping");
            } catch (Exception ignored) {
            }
        });
        sockets.clear();
    }

    public int size() {
        return sockets.size();
    }

    /** Collects players on the main thread when needed. */
    public List<Map<String, Object>> collectPlayers() throws Exception {
        if (plugin.getServer().isPrimaryThread()) {
            return collectNow();
        }
        return support.callSync(this::collectNow);
    }

    private List<Map<String, Object>> collectNow() {
        List<Map<String, Object>> list = new ArrayList<>();
        for (Player player : plugin.getServer().getOnlinePlayers()) {
            list.add(PlayerData.summary(player, support.logger()::processMessage));
        }
        return list;
    }

    /** Full snapshot: player list plus max slots. */
    public Map<String, Object> snapshot() throws Exception {
        List<Map<String, Object>> players = collectPlayers();
        int maxPlayers = plugin.getServer().getMaxPlayers();
        return Map.of("type", "players", "players", players, "maxPlayers", maxPlayers);
    }

    /** Sends the full player list to one socket on connect. */
    public void sendSnapshot(WsContext ctx) {
        try {
            ctx.send(support.gson().toJson(snapshot()));
        } catch (Exception e) {
            support.logger().warning("Failed to send live snapshot: " + e.getMessage());
        }
    }

    /** Pushes the full player list to sockets holding the players permission. */
    public void broadcastPlayers() {
        if (sockets.isEmpty()) {
            return;
        }
        final String payload;
        try {
            payload = support.gson().toJson(snapshot());
        } catch (Exception e) {
            support.logger().warning("Failed to collect players for live broadcast: " + e.getMessage());
            return;
        }
        sockets.forEach((id, client) -> {
            if (!client.players()) {
                return;
            }
            try {
                client.ctx().send(payload);
            } catch (Exception e) {
                sockets.remove(id);
            }
        });
    }

    /** Signals an inventory change to detail sockets; clients filter by player name. */
    public void broadcastInventory(String playerName) {
        if (sockets.isEmpty() || playerName == null) {
            return;
        }
        final String payload = support.gson().toJson(Map.of("type", "inventory", "player", playerName));
        sockets.forEach((id, client) -> {
            if (!client.detail()) {
                return;
            }
            try {
                client.ctx().send(payload);
            } catch (Exception e) {
                sockets.remove(id);
            }
        });
    }
}
