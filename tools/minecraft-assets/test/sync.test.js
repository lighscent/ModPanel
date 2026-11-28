import assert from "node:assert/strict";
import fs from "node:fs";
import os from "node:os";
import path from "node:path";
import { after, beforeEach, test } from "node:test";
import { fakePng } from "./fixtures.js";
import { syncPlugin } from "../src/sync.js";

let root;
let output;
let plugin;
let cache;

beforeEach(() => {
  root = fs.mkdtempSync(path.join(os.tmpdir(), "mcassets-sync-"));
  output = path.join(root, "output");
  plugin = path.join(root, "plugin");
  cache = path.join(root, "cache");
  fs.mkdirSync(path.join(output, "blocks"), { recursive: true });
  fs.mkdirSync(path.join(output, "items"), { recursive: true });
  fs.mkdirSync(plugin, { recursive: true });
});

after(() => {
  if (root) fs.rmSync(root, { recursive: true, force: true });
});

function png(relative) {
  const file = path.join(output, relative);
  fs.mkdirSync(path.dirname(file), { recursive: true });
  fs.writeFileSync(file, fakePng(1024));
}

function manifest(extra = []) {
  const entries = [
    {
      id: "minecraft:stone",
      displayName: "Stone",
      kind: "block",
      file: "blocks/stone.png",
      status: "rendered",
      variant: null,
      variantId: null,
      width: 1024,
      height: 1024,
      nonTransparentPixels: 100,
      substitutions: [],
    },
    {
      id: "minecraft:diamond_sword",
      displayName: "Diamond Sword",
      kind: "item",
      file: "items/diamond_sword.png",
      status: "rendered",
      variant: null,
      variantId: null,
      width: 1024,
      height: 1024,
      nonTransparentPixels: 100,
      substitutions: [],
    },
    {
      id: "minecraft:potion",
      displayName: "Potion of Strength",
      kind: "item",
      file: "items/potion_strength.png",
      status: "rendered",
      variant: "strength",
      variantId: "minecraft:potion#strength",
      width: 1024,
      height: 1024,
      nonTransparentPixels: 100,
      substitutions: [],
    },
    ...extra,
  ];
  const baseCount = entries.filter((entry) => entry.variantId == null).length;
  const variantCount = entries.length - baseCount;
  const file = path.join(output, "manifest.json");
  fs.writeFileSync(
    file,
    JSON.stringify({
      version: 1,
      minecraftVersion: "26.3",
      imageSize: 1024,
      expected: {
        minecraftVersion: "26.3",
        imageSize: 1024,
        baseBlocks: baseCount,
        baseItems: 0,
        variants: variantCount,
      },
      entries,
    }),
  );
  return JSON.parse(fs.readFileSync(file, "utf8"));
}

test("dry run reports without changing anything", () => {
  png("blocks/stone.png");
  png("items/diamond_sword.png");
  png("items/potion_strength.png");
  manifest();
  fs.writeFileSync(path.join(plugin, "legacy.png"), fakePng(1024));

  const result = syncPlugin({ outputDir: output, pluginDir: plugin, cacheDir: cache, dryRun: true });
  assert.equal(result.copied, 2);
  assert.equal(result.existing, 1);
  assert.equal(fs.existsSync(path.join(plugin, "legacy.png")), true);
  assert.equal(fs.existsSync(path.join(plugin, "stone.png")), false);
  assert.equal(fs.existsSync(result.backupPath), false);
});

test("clean replace backs up the old folder and copies base icons only", () => {
  png("blocks/stone.png");
  png("items/diamond_sword.png");
  png("items/potion_strength.png");
  manifest();
  fs.writeFileSync(path.join(plugin, "legacy.png"), fakePng(1024));

  const result = syncPlugin({ outputDir: output, pluginDir: plugin, cacheDir: cache });
  assert.equal(result.copied, 2);
  assert.equal(fs.existsSync(path.join(plugin, "stone.png")), true);
  assert.equal(fs.existsSync(path.join(plugin, "diamond_sword.png")), true);
  assert.equal(fs.existsSync(path.join(plugin, "potion_strength.png")), false);
  assert.equal(fs.existsSync(path.join(plugin, "legacy.png")), false);
  assert.equal(fs.existsSync(path.join(result.backupPath, "legacy.png")), true);
  assert.equal(fs.existsSync(path.join(cache, "legacy-icons", `${result.timestamp}.json`)), true);
});

test("keep-legacy copies in place", () => {
  png("blocks/stone.png");
  png("items/diamond_sword.png");
  manifest();
  fs.writeFileSync(path.join(plugin, "legacy.png"), fakePng(1024));

  const result = syncPlugin({ outputDir: output, pluginDir: plugin, cacheDir: cache, keepLegacy: true });
  assert.equal(result.copied, 2);
  assert.equal(fs.existsSync(path.join(plugin, "legacy.png")), true);
  assert.equal(fs.existsSync(path.join(plugin, "stone.png")), true);
  assert.equal(fs.existsSync(path.join(cache, "legacy-icons")), false);
});

test("refuses a filename collision before touching the target", () => {
  png("blocks/stone.png");
  png("items/stone.png");
  png("items/diamond_sword.png");
  png("items/potion_strength.png");
  const data = manifest();
  data.entries.push({
    ...data.entries[1],
    id: "minecraft:stone_item",
    file: "items/stone.png",
  });
  data.expected.baseBlocks += 1;
  fs.writeFileSync(path.join(output, "manifest.json"), JSON.stringify(data));
  fs.writeFileSync(path.join(plugin, "legacy.png"), fakePng(1024));

  assert.throws(() => syncPlugin({ outputDir: output, pluginDir: plugin, cacheDir: cache }), /collision/i);
  assert.equal(fs.existsSync(path.join(plugin, "legacy.png")), true);
});

test("adds legacy chain/grass aliases for 1.19 servers", () => {
  png("blocks/stone.png");
  png("items/diamond_sword.png");
  png("items/potion_strength.png");
  png("blocks/iron_chain.png");
  png("blocks/short_grass.png");
  const data = manifest();
  data.entries.push({ ...data.entries[0], id: "minecraft:iron_chain", file: "blocks/iron_chain.png" });
  data.entries.push({ ...data.entries[0], id: "minecraft:short_grass", file: "blocks/short_grass.png" });
  data.expected.baseBlocks += 2;
  fs.writeFileSync(path.join(output, "manifest.json"), JSON.stringify(data));

  syncPlugin({ outputDir: output, pluginDir: plugin, cacheDir: cache });
  assert.equal(fs.existsSync(path.join(plugin, "chain.png")), true);
  assert.equal(fs.existsSync(path.join(plugin, "grass.png")), true);
  assert.equal(fs.existsSync(path.join(plugin, "iron_chain.png")), true);
});

test("refuses a partial export unless allowed", () => {
  png("blocks/stone.png");
  png("items/diamond_sword.png");
  png("items/potion_strength.png");
  manifest();
  const data = JSON.parse(fs.readFileSync(path.join(output, "manifest.json"), "utf8"));
  data.expected.baseBlocks = 5;
  fs.writeFileSync(path.join(output, "manifest.json"), JSON.stringify(data));

  assert.throws(
    () => syncPlugin({ outputDir: output, pluginDir: plugin, cacheDir: cache, dryRun: true }),
    /partial/i,
  );
  assert.doesNotThrow(() =>
    syncPlugin({ outputDir: output, pluginDir: plugin, cacheDir: cache, dryRun: true, allowPartial: true }),
  );
});

test("refuses failed renders unless allowed", () => {
  png("blocks/stone.png");
  png("items/diamond_sword.png");
  png("items/potion_strength.png");
  const data = manifest([
    {
      ...manifest().entries[0],
      file: "blocks/broken.png",
      status: "failed",
      error: "boom",
    },
  ]);

  assert.throws(
    () => syncPlugin({ outputDir: output, pluginDir: plugin, cacheDir: cache }),
    /failed base render/i,
  );
  assert.doesNotThrow(() =>
    syncPlugin({ outputDir: output, pluginDir: plugin, cacheDir: cache, allowFailures: true, dryRun: true }),
  );
  assert.equal(data.entries.some((entry) => entry.status === "failed"), true);
});
