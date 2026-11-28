package com.xl1te.modpanel.web.api;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import org.bukkit.attribute.Attribute;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

/**
 * Player data collection for the API. Call only from the Bukkit main thread (via
 * callSync): Bukkit's API is not thread-safe.
 */
public final class PlayerData {

    private PlayerData() {
    }

    /** Player tile for GET /api/players. */
    public static Map<String, Object> summary(Player player, Function<String, String> maskIp) {
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("name", player.getName());
        p.put("uuid", player.getUniqueId().toString());
        p.put("ip", maskIp.apply(player.getAddress().getAddress().getHostAddress()));
        p.put("world", player.getWorld().getName());
        p.put("health", (int) player.getHealth());
        p.put("maxHealth", (int) maxHealth(player));
        p.put("gamemode", player.getGameMode().name());
        p.put("ping", ping(player));
        p.put("locale", player.getLocale());
        p.put("displayName", player.getDisplayName());
        p.put("x", (int) player.getLocation().getX());
        p.put("y", (int) player.getLocation().getY());
        p.put("z", (int) player.getLocation().getZ());
        return p;
    }

    /** Full profile for GET /api/players/detail. */
    public static Map<String, Object> detail(Player player, Function<String, String> maskIp) {
        Map<String, Object> d = new LinkedHashMap<>();
        d.put("name", player.getName());
        d.put("uuid", player.getUniqueId().toString());
        d.put("displayName", player.getDisplayName());
        d.put("ip", maskIp.apply(player.getAddress().getAddress().getHostAddress()));
        d.put("world", player.getWorld().getName());
        d.put("x", player.getLocation().getX());
        d.put("y", player.getLocation().getY());
        d.put("z", player.getLocation().getZ());
        d.put("yaw", (double) player.getLocation().getYaw());
        d.put("pitch", (double) player.getLocation().getPitch());
        d.put("health", player.getHealth());
        d.put("maxHealth", maxHealth(player));
        d.put("food", player.getFoodLevel());
        d.put("saturation", (double) player.getSaturation());
        d.put("gamemode", player.getGameMode().name());
        d.put("ping", ping(player));
        d.put("locale", player.getLocale());
        d.put("level", player.getLevel());
        d.put("exp", player.getExp());
        d.put("totalExperience", player.getTotalExperience());
        d.put("walkSpeed", player.getWalkSpeed());
        d.put("flySpeed", player.getFlySpeed());
        d.put("isFlying", player.isFlying());
        d.put("isOp", player.isOp());
        d.put("potionEffects", effects(player));
        PlayerInventory inv = player.getInventory();
        d.put("inventory", inventory(inv));
        d.put("armor", armor(inv));
        Map<String, Object> offhand = new LinkedHashMap<>();
        offhand.put("slot", "offhand");
        item(offhand, inv.getItemInOffHand());
        d.put("offhand", offhand);
        return d;
    }

    private static List<Map<String, Object>> effects(Player player) {
        List<Map<String, Object>> effects = new ArrayList<>();
        player.getActivePotionEffects().forEach(effect -> {
            Map<String, Object> eff = new LinkedHashMap<>();
            eff.put("type", effect.getType().getName());
            eff.put("amplifier", effect.getAmplifier());
            eff.put("duration", effect.getDuration() / 20); // ticks to seconds
            effects.add(eff);
        });
        return effects;
    }

    private static List<Map<String, Object>> inventory(PlayerInventory inv) {
        List<Map<String, Object>> inventory = new ArrayList<>();
        for (int i = 0; i < inv.getSize(); i++) {
            ItemStack stack = inv.getItem(i);
            if (stack != null && !stack.getType().isAir()) {
                Map<String, Object> slot = new LinkedHashMap<>();
                slot.put("slot", i);
                item(slot, stack);
                inventory.add(slot);
            }
        }
        return inventory;
    }

    private static List<Map<String, Object>> armor(PlayerInventory inv) {
        // getArmorContents() = [boots, leggings, chestplate, helmet]; display top-down
        // (helmet -> boots), including empty slots.
        ItemStack[] contents = inv.getArmorContents();
        String[] names = { "boots", "leggings", "chestplate", "helmet" };
        List<Map<String, Object>> armor = new ArrayList<>();
        for (int index = 3; index >= 0; index--) {
            Map<String, Object> piece = new LinkedHashMap<>();
            piece.put("slot", names[index]);
            item(piece, contents.length > index ? contents[index] : null);
            armor.add(piece);
        }
        return armor;
    }

    /** Adds type/amount when the slot holds an item; otherwise the slot stays empty. */
    private static void item(Map<String, Object> slot, ItemStack stack) {
        if (stack != null && !stack.getType().isAir()) {
            slot.put("type", stack.getType().name());
            slot.put("amount", stack.getAmount());
            if (stack.hasItemMeta() && stack.getItemMeta().hasDisplayName()) {
                slot.put("displayName", stack.getItemMeta().getDisplayName());
            }
        }
    }

    private static double maxHealth(Player player) {
        var attribute = player.getAttribute(Attribute.GENERIC_MAX_HEALTH);
        return attribute != null ? attribute.getValue() : 20.0;
    }

    private static int ping(Player player) {
        try {
            return player.getPing();
        } catch (Exception e) {
            return -1;
        }
    }
}
