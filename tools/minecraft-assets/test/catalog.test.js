import assert from "node:assert/strict";
import { test } from "node:test";
import { CACHE_DIR } from "../src/paths.js";
import { loadCatalog } from "../src/catalog.js";

const integration = process.env.RUN_INTEGRATION === "1";

test("catalog contains the full 26.3 block and item set", { skip: !integration, timeout: 300000 }, async () => {
  const catalog = await loadCatalog({ version: "26.3", cacheRoot: CACHE_DIR, refresh: true });

  assert.equal(catalog.minecraftVersion, "26.3");
  assert.equal(catalog.blocks.length, 1288);
  assert.equal(catalog.items.length, 527);
  assert.equal(catalog.effects.length, 33);
  assert.equal(catalog.dyes.length, 16);

  const stone = catalog.blocks.find((entry) => entry.id === "minecraft:stone");
  assert.ok(stone);
  assert.equal(stone.name, "Stone");
  assert.equal(stone.hasItem, true);
  assert.match(stone.model, /^minecraft:block\//);

  const sword = catalog.items.find((entry) => entry.id === "minecraft:diamond_sword");
  assert.ok(sword);
  assert.equal(sword.name, "Diamond Sword");
  assert.equal(sword.model, "minecraft:item/diamond_sword");

  const grass = catalog.blocks.find((entry) => entry.id === "minecraft:grass_block");
  assert.equal(grass.name, "Grass Block");
  const sign = catalog.blocks.find((entry) => entry.id === "minecraft:oak_sign");
  assert.ok(sign, "signs are block items and belong in blocks, not items");
  assert.equal(sign.hasItem, true);
  assert.equal(catalog.items.some((entry) => entry.id === "minecraft:stone"), false);
  assert.equal(catalog.blocks.some((entry) => entry.id === "minecraft:diamond_sword"), false);
});
