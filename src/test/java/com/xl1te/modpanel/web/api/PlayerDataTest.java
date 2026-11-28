package com.xl1te.modpanel.web.api;

import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.junit.jupiter.api.Test;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class PlayerDataTest {

    private final UUID uuid = UUID.fromString("123e4567-e89b-12d3-a456-426614174000");

    @Test
    void summaryMapsThePlayerTile() throws Exception {
        Player player = player();

        Map<String, Object> summary = PlayerData.summary(player, ip -> "MASKED");

        assertEquals("alice", summary.get("name"));
        assertEquals(uuid.toString(), summary.get("uuid"));
        assertEquals("MASKED", summary.get("ip"));
        assertEquals("world", summary.get("world"));
        assertEquals(19, summary.get("health"));
        assertEquals(20, summary.get("maxHealth"));
        assertEquals("SURVIVAL", summary.get("gamemode"));
        assertEquals(42, summary.get("ping"));
        assertEquals("fr_FR", summary.get("locale"));
        assertEquals("Alice", summary.get("displayName"));
        assertEquals(1, summary.get("x"));
        assertEquals(64, summary.get("y"));
        assertEquals(-2, summary.get("z"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void detailMapsStatsPotionEffectsInventoryArmorAndOffhand() throws Exception {
        Player player = player();
        stubDetailStats(player);

        PotionEffectType speed = mock(PotionEffectType.class);
        when(speed.getName()).thenReturn("SPEED");
        PotionEffect effect = mock(PotionEffect.class);
        when(effect.getType()).thenReturn(speed);
        when(effect.getAmplifier()).thenReturn(1);
        when(effect.getDuration()).thenReturn(200);
        when(player.getActivePotionEffects()).thenReturn(List.of(effect));

        ItemStack stone = item(Material.STONE, 3);
        ItemStack air = item(Material.AIR, 1);
        ItemStack boots = item(Material.LEATHER_BOOTS, 1);
        ItemStack leggings = item(Material.GOLDEN_LEGGINGS, 1);
        ItemStack offhandSword = item(Material.DIAMOND_SWORD, 1);
        ItemStack helmet = item(Material.DIAMOND_HELMET, 1);
        ItemMeta meta = mock(ItemMeta.class);
        when(meta.hasDisplayName()).thenReturn(true);
        when(meta.getDisplayName()).thenReturn("Cap");
        when(helmet.hasItemMeta()).thenReturn(true);
        when(helmet.getItemMeta()).thenReturn(meta);

        PlayerInventory inventory = mock(PlayerInventory.class);
        when(player.getInventory()).thenReturn(inventory);
        when(inventory.getSize()).thenReturn(3);
        when(inventory.getItem(0)).thenReturn(stone);
        when(inventory.getItem(1)).thenReturn(null);
        when(inventory.getItem(2)).thenReturn(air);
        when(inventory.getArmorContents()).thenReturn(new ItemStack[] { boots, leggings, null, helmet });
        when(inventory.getItemInOffHand()).thenReturn(offhandSword);

        Map<String, Object> detail = PlayerData.detail(player, ip -> "MASKED");

        assertEquals("MASKED", detail.get("ip"));
        assertEquals(1.5, detail.get("x"));
        assertEquals(64.25, detail.get("y"));
        assertEquals(-2.5, detail.get("z"));
        assertEquals(90.0, detail.get("yaw"));
        assertEquals(45.0, detail.get("pitch"));
        assertEquals(20.0, detail.get("health"));
        assertEquals(20.0, detail.get("maxHealth"));
        assertEquals(18, detail.get("food"));
        assertEquals(3.5, detail.get("saturation"));
        assertEquals(30, detail.get("level"));
        assertEquals(0.5f, detail.get("exp"));
        assertEquals(1000, detail.get("totalExperience"));
        assertEquals(0.2f, detail.get("walkSpeed"));
        assertEquals(0.1f, detail.get("flySpeed"));
        assertFalse((Boolean) detail.get("isFlying"));
        assertFalse((Boolean) detail.get("isOp"));

        List<Map<String, Object>> effects = (List<Map<String, Object>>) detail.get("potionEffects");
        assertEquals(1, effects.size());
        assertEquals("SPEED", effects.get(0).get("type"));
        assertEquals(1, effects.get(0).get("amplifier"));
        assertEquals(10, effects.get(0).get("duration"));

        List<Map<String, Object>> items = (List<Map<String, Object>>) detail.get("inventory");
        assertEquals(1, items.size());
        assertEquals(0, items.get(0).get("slot"));
        assertEquals("STONE", items.get(0).get("type"));
        assertEquals(3, items.get(0).get("amount"));

        List<Map<String, Object>> armor = (List<Map<String, Object>>) detail.get("armor");
        assertEquals(4, armor.size());
        assertEquals("helmet", armor.get(0).get("slot"));
        assertEquals("DIAMOND_HELMET", armor.get(0).get("type"));
        assertEquals("Cap", armor.get(0).get("displayName"));
        assertEquals("chestplate", armor.get(1).get("slot"));
        assertFalse(armor.get(1).containsKey("type"));
        assertEquals("leggings", armor.get(2).get("slot"));
        assertEquals("GOLDEN_LEGGINGS", armor.get(2).get("type"));
        assertEquals("boots", armor.get(3).get("slot"));
        assertEquals("LEATHER_BOOTS", armor.get(3).get("type"));

        Map<String, Object> offhand = (Map<String, Object>) detail.get("offhand");
        assertEquals("offhand", offhand.get("slot"));
        assertEquals("DIAMOND_SWORD", offhand.get("type"));
        assertEquals(1, offhand.get("amount"));
    }

    @Test
    void pingFailureFallsBackToMinusOne() throws Exception {
        Player player = player();
        when(player.getPing()).thenThrow(new IllegalStateException("unsupported"));

        assertEquals(-1, PlayerData.summary(player, ip -> ip).get("ping"));
    }

    @Test
    void missingMaxHealthAttributeFallsBackToTwenty() throws Exception {
        Player player = player();
        when(player.getAttribute(Attribute.GENERIC_MAX_HEALTH)).thenReturn(null);

        assertEquals(20, PlayerData.summary(player, ip -> ip).get("maxHealth"));
    }

    private Player player() throws Exception {
        Player player = mock(Player.class);
        when(player.getName()).thenReturn("alice");
        when(player.getUniqueId()).thenReturn(uuid);
        when(player.getDisplayName()).thenReturn("Alice");

        InetSocketAddress address = mock(InetSocketAddress.class);
        when(address.getAddress()).thenReturn(InetAddress.getByName("192.0.2.10"));
        when(player.getAddress()).thenReturn(address);

        World world = mock(World.class);
        when(world.getName()).thenReturn("world");
        when(player.getWorld()).thenReturn(world);

        Location location = mock(Location.class);
        when(location.getX()).thenReturn(1.5);
        when(location.getY()).thenReturn(64.25);
        when(location.getZ()).thenReturn(-2.5);
        when(location.getYaw()).thenReturn(90.0f);
        when(location.getPitch()).thenReturn(45.0f);
        when(player.getLocation()).thenReturn(location);

        when(player.getHealth()).thenReturn(19.6);
        AttributeInstance maxHealth = mock(AttributeInstance.class);
        when(maxHealth.getValue()).thenReturn(20.0);
        when(player.getAttribute(Attribute.GENERIC_MAX_HEALTH)).thenReturn(maxHealth);
        when(player.getGameMode()).thenReturn(GameMode.SURVIVAL);
        when(player.getPing()).thenReturn(42);
        when(player.getLocale()).thenReturn("fr_FR");
        return player;
    }

    private void stubDetailStats(Player player) {
        when(player.getHealth()).thenReturn(20.0);
        when(player.getFoodLevel()).thenReturn(18);
        when(player.getSaturation()).thenReturn(3.5f);
        when(player.getLevel()).thenReturn(30);
        when(player.getExp()).thenReturn(0.5f);
        when(player.getTotalExperience()).thenReturn(1000);
        when(player.getWalkSpeed()).thenReturn(0.2f);
        when(player.getFlySpeed()).thenReturn(0.1f);
        when(player.isFlying()).thenReturn(false);
        when(player.isOp()).thenReturn(false);
    }

    private static ItemStack item(Material type, int amount) {
        ItemStack stack = mock(ItemStack.class);
        when(stack.getType()).thenReturn(type);
        when(stack.getAmount()).thenReturn(amount);
        when(stack.hasItemMeta()).thenReturn(false);
        return stack;
    }
}
