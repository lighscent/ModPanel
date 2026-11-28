package com.xl1te.modpanel.listeners;

import com.xl1te.modpanel.Main;
import com.xl1te.modpanel.web.api.LiveHub;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerItemBreakEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Tells player detail pages that an inventory changed (move, drag, drop, pickup,
 * swap, break, consume). Events are coalesced per tick so one action sends one message.
 */
public class InventoryLiveListener implements Listener {

    private final Main plugin;
    private final LiveHub hub;
    private final Set<String> pending = ConcurrentHashMap.newKeySet();
    private boolean scheduled = false;

    public InventoryLiveListener(Main plugin, LiveHub hub) {
        this.plugin = plugin;
        this.hub = hub;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onClick(InventoryClickEvent event) {
        if (event.getWhoClicked() instanceof Player player) {
            queue(player);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDrag(InventoryDragEvent event) {
        if (event.getWhoClicked() instanceof Player player) {
            queue(player);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDrop(PlayerDropItemEvent event) {
        queue(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPickup(EntityPickupItemEvent event) {
        if (event.getEntity() instanceof Player player) {
            queue(player);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onSwapHands(PlayerSwapHandItemsEvent event) {
        queue(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onBreak(PlayerItemBreakEvent event) {
        queue(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onConsume(PlayerItemConsumeEvent event) {
        queue(event.getPlayer());
    }

    private void queue(Player player) {
        pending.add(player.getName());
        if (scheduled) {
            return;
        }
        scheduled = true;
        plugin.getServer().getScheduler().runTask(plugin, this::flush);
    }

    private void flush() {
        scheduled = false;
        if (pending.isEmpty()) {
            return;
        }
        String[] names = pending.toArray(new String[0]);
        pending.clear();
        for (String name : names) {
            hub.broadcastInventory(name);
        }
    }
}
