import assert from "node:assert/strict";
import crypto from "node:crypto";
import fs from "node:fs";
import os from "node:os";
import path from "node:path";
import { after, before, test } from "node:test";
import { runRender } from "../src/bridge.js";
import { CACHE_DIR } from "../src/paths.js";
import { readPngHeader } from "../src/png.js";

const integration = process.env.RUN_INTEGRATION === "1";
let output;

before(() => {
  output = fs.mkdtempSync(path.join(os.tmpdir(), "mcassets-render-"));
});

after(() => {
  if (output) fs.rmSync(output, { recursive: true, force: true });
});

function job(id, file, extra = {}) {
  return {
    id,
    renderId: id,
    kind: "block",
    variant: null,
    variantId: null,
    file,
    displayName: id,
    model: null,
    potionEffect: null,
    leatherColor: null,
    fireworkColor: null,
    fluid: null,
    portal: null,
    ...extra,
  };
}

async function render(jobs, workers = 1) {
  const results = [];
  await runRender(
    {
      version: "26.3",
      cacheRoot: CACHE_DIR,
      outputDir: output,
      size: 256,
      workers,
      jobs,
    },
    (result) => results.push(result),
  );
  return results;
}

test("renders the representative 26.3 cases", { skip: !integration, timeout: 300000 }, async () => {
  const jobs = [
    job("minecraft:grass_block", "blocks/grass_block.png"),
    job("minecraft:diamond_sword", "items/diamond_sword.png", { kind: "item" }),
    job("minecraft:chest", "blocks/chest.png"),
    job("minecraft:oak_sign", "blocks/oak_sign.png"),
    job("minecraft:oak_hanging_sign", "blocks/oak_hanging_sign.png"),
    job("minecraft:oak_wall_sign", "blocks/oak_wall_sign.png"),
    job("minecraft:potion", "items/potion_strength.png", {
      kind: "item",
      variant: "strength",
      variantId: "minecraft:potion#strength",
      potionEffect: "minecraft:strength",
    }),
    job("minecraft:water", "blocks/water.png", { kind: "fluid", fluid: "WATER" }),
    job("minecraft:end_portal", "blocks/end_portal.png", { kind: "portal", portal: "END_PORTAL" }),
    job("minecraft:leather_chestplate", "items/leather_chestplate_red.png", {
      kind: "item",
      variant: "red",
      leatherColor: -65536,
    }),
    job("minecraft:firework_star", "items/firework_star_red.png", {
      kind: "item",
      variant: "red",
      fireworkColor: -65536,
    }),
    job("minecraft:bow", "items/bow_pulling_0.png", {
      renderId: "minecraft:bow_pulling_0",
      kind: "item",
      variant: "pulling_0",
    }),
    job("minecraft:crossbow", "items/crossbow_arrow.png", {
      renderId: "minecraft:crossbow_arrow",
      kind: "item",
      variant: "arrow",
    }),
    job("minecraft:tipped_arrow", "items/tipped_arrow_strength.png", {
      kind: "item",
      variant: "strength",
      potionEffect: "minecraft:strength",
    }),
    job("minecraft:air", "blocks/air.png"),
    job("minecraft:fire", "blocks/fire.png"),
    job("minecraft:redstone_wire", "blocks/redstone_wire.png"),
    job("minecraft:chainmail_boots_diamond_trim", "items/trim.png", { kind: "item" }),
    job("minecraft:not_a_real_item", "items/not_a_real_item.png", { kind: "item" }),
  ];

  const results = await render(jobs);
  const byId = new Map(results.map((result) => [result.id, result]));

  for (const id of [
    "minecraft:grass_block",
    "minecraft:diamond_sword",
    "minecraft:chest",
    "minecraft:oak_sign",
    "minecraft:oak_hanging_sign",
    "minecraft:oak_wall_sign",
    "minecraft:potion",
    "minecraft:water",
    "minecraft:end_portal",
    "minecraft:leather_chestplate",
    "minecraft:firework_star",
    "minecraft:bow",
    "minecraft:crossbow",
    "minecraft:tipped_arrow",
  ]) {
    const result = byId.get(id);
    assert.ok(result, `${id} produced a result`);
    assert.equal(result.status, "rendered", `${id}: ${result.error ?? ""}`);
    assert.equal(result.width, 256);
    assert.equal(result.height, 256);
    assert.ok(result.nonTransparentPixels > 0);
    assert.deepEqual(result.substitutions, []);
    assert.ok(fs.existsSync(path.join(output, result.file)), `${id} wrote ${result.file}`);
  }

  const alpha = readPngHeader(fs.readFileSync(path.join(output, "items/leather_chestplate_red.png")));
  assert.equal(alpha.colorType, 6);

  assert.equal(byId.get("minecraft:air").status, "skipped");
  assert.equal(byId.get("minecraft:fire").status, "skipped");
  assert.equal(byId.get("minecraft:redstone_wire").status, "skipped");
  assert.equal(byId.get("minecraft:not_a_real_item").status, "skipped");
  assert.equal(byId.get("minecraft:chainmail_boots_diamond_trim").status, "failed");
  assert.equal(fs.existsSync(path.join(output, "blocks/air.png")), false);
  assert.equal(fs.existsSync(path.join(output, "items/not_a_real_item.png")), false);
  assert.equal(fs.existsSync(path.join(output, "items/trim.png")), false);
});

test("concurrent workers render distinct files without errors", { skip: !integration, timeout: 300000 }, async () => {
  const ids = [
    "stone", "dirt", "grass_block", "chest", "torch", "diamond", "apple", "diamond_sword",
    "iron_ingot", "oak_log", "oak_planks", "oak_slab", "sand", "gravel", "glass", "glass_pane",
    "coal", "emerald", "redstone", "glowstone",
  ];
  const jobs = ids.map((name) => job(`minecraft:${name}`, `blocks/${name}.png`));
  const results = await render(jobs, 4);

  assert.equal(results.length, 20);
  assert.equal(results.every((result) => result.status === "rendered"), true);

  const hashes = ids.slice(0, 5).map((name) => {
    const result = results.find((candidate) => candidate.file === `blocks/${name}.png`);
    return crypto.createHash("sha256").update(fs.readFileSync(path.join(output, result.file))).digest("hex");
  });
  assert.equal(new Set(hashes).size, 5);
});
