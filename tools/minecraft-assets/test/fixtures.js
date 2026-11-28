export const fixtureCatalog = {
  minecraftVersion: "26.3",
  blocks: [
    { id: "minecraft:stone", name: "Stone", model: "minecraft:block/stone", hasItem: true },
    { id: "minecraft:water", name: "Water", model: "minecraft:block/water", hasItem: false },
    { id: "minecraft:lava", name: "Lava", model: "minecraft:block/lava", hasItem: false },
    { id: "minecraft:end_portal", name: "End Portal", model: "minecraft:block/end_portal", hasItem: false },
    { id: "minecraft:end_gateway", name: "End Gateway", model: "minecraft:block/end_gateway", hasItem: false },
  ],
  items: [
    { id: "minecraft:diamond_sword", name: "Diamond Sword", model: "minecraft:item/diamond_sword" },
    { id: "minecraft:potion", name: "Potion", model: "minecraft:item/potion" },
    { id: "minecraft:splash_potion", name: "Splash Potion", model: "minecraft:item/splash_potion" },
    { id: "minecraft:lingering_potion", name: "Lingering Potion", model: "minecraft:item/lingering_potion" },
    { id: "minecraft:tipped_arrow", name: "Tipped Arrow", model: "minecraft:item/tipped_arrow" },
    { id: "minecraft:leather_helmet", name: "Leather Cap", model: "minecraft:item/leather_helmet" },
    { id: "minecraft:leather_chestplate", name: "Leather Tunic", model: "minecraft:item/leather_chestplate" },
    { id: "minecraft:leather_leggings", name: "Leather Pants", model: "minecraft:item/leather_leggings" },
    { id: "minecraft:leather_boots", name: "Leather Boots", model: "minecraft:item/leather_boots" },
    { id: "minecraft:firework_star", name: "Firework Star", model: "minecraft:item/firework_star" },
    { id: "minecraft:bow", name: "Bow", model: "minecraft:item/bow" },
    { id: "minecraft:crossbow", name: "Crossbow", model: "minecraft:item/crossbow" },
  ],
  effects: [
    { id: "minecraft:strength", name: "Strength" },
    { id: "minecraft:speed", name: "Speed" },
  ],
  dyes: [
    { id: "minecraft:red", name: "Red", argb: -65536 },
    { id: "minecraft:blue", name: "Blue", argb: -16776961 },
  ],
};

export function fakePng(size = 1024) {
  const png = Buffer.alloc(33);
  Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]).copy(png, 0);
  png.writeUInt32BE(13, 8);
  png.write("IHDR", 12, "ascii");
  png.writeUInt32BE(size, 16);
  png.writeUInt32BE(size, 20);
  png[24] = 8;
  png[25] = 6;
  return Buffer.concat([png, Buffer.from([0, 0, 0, 0, 0x49, 0x45, 0x4e, 0x44, 0xae, 0x42, 0x60, 0x82])]);
}
