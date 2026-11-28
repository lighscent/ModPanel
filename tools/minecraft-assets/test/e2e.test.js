import assert from "node:assert/strict";
import fs from "node:fs";
import os from "node:os";
import path from "node:path";
import { after, beforeEach, test } from "node:test";
import { fakePng } from "./fixtures.js";
import { buildSummary } from "../src/manifest.js";
import { renderCatalog } from "../src/render.js";
import { syncPlugin } from "../src/sync.js";
import { verifyExport } from "../src/verify.js";

let root;
beforeEach(() => {
  root = fs.mkdtempSync(path.join(os.tmpdir(), "mcassets-e2e-"));
});
after(() => {
  if (root) fs.rmSync(root, { recursive: true, force: true });
});

const catalog = {
  minecraftVersion: "26.3",
  blocks: [{ id: "minecraft:stone", name: "Stone", model: "minecraft:block/stone" }],
  items: [{ id: "minecraft:diamond_sword", name: "Diamond Sword", model: "minecraft:item/diamond_sword" }],
  effects: [],
  dyes: [],
};

test("render -> verify -> sync works end to end", async () => {
  const output = path.join(root, "output");
  const plugin = path.join(root, "plugin");
  const cache = path.join(root, "cache");

  const run = async (payload, onResult) => {
    for (const job of payload.jobs) {
      const file = path.join(output, job.file);
      fs.mkdirSync(path.dirname(file), { recursive: true });
      fs.writeFileSync(file, fakePng(1024));
      onResult({
        file: job.file,
        status: "rendered",
        width: 1024,
        height: 1024,
        nonTransparentPixels: 100,
        substitutions: [],
      });
    }
  };

  const rendered = await renderCatalog({
    catalog,
    options: {
      outputDir: output,
      size: 1024,
      workers: 1,
      category: "all",
      progress: { update: () => {}, finish: () => {} },
    },
    run,
  });

  const verified = verifyExport({
    outputDir: output,
    manifest: rendered.manifest,
    summary: rendered.summary,
  });
  assert.deepEqual(verified.errors, []);

  const synced = syncPlugin({ outputDir: output, pluginDir: plugin, cacheDir: cache });
  assert.equal(synced.copied, 2);
  assert.equal(fs.existsSync(path.join(plugin, "stone.png")), true);
  assert.equal(fs.existsSync(path.join(plugin, "diamond_sword.png")), true);
  assert.equal(buildSummary(rendered.manifest).total, 2);
});
