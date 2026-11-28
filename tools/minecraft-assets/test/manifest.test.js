import assert from "node:assert/strict";
import fs from "node:fs";
import os from "node:os";
import path from "node:path";
import { after, beforeEach, test } from "node:test";
import {
  buildSummary,
  entryFor,
  mergeEntries,
  readManifest,
  writeFailed,
  writeManifest,
  writeSummary,
} from "../src/manifest.js";

let dir;
beforeEach(() => {
  dir = fs.mkdtempSync(path.join(os.tmpdir(), "mcassets-manifest-"));
});
after(() => {
  if (dir) fs.rmSync(dir, { recursive: true, force: true });
});

const job = {
  id: "minecraft:diamond_sword",
  variant: null,
  variantId: null,
  kind: "item",
  file: "items/diamond_sword.png",
  displayName: "Diamond Sword",
  model: "minecraft:item/diamond_sword",
};

test("maps a render result to a manifest entry", () => {
  const entry = entryFor(job, {
    status: "rendered",
    width: 1024,
    height: 1024,
    substitutions: [],
    error: null,
  });

  assert.deepEqual(entry, {
    id: "minecraft:diamond_sword",
    displayName: "Diamond Sword",
    kind: "item",
    file: "items/diamond_sword.png",
    status: "rendered",
    model: "minecraft:item/diamond_sword",
    variant: null,
    variantId: null,
    width: 1024,
    height: 1024,
    nonTransparentPixels: 0,
    substitutions: [],
  });
});

test("merges by file and preserves unrelated entries", () => {
  const first = {
    version: 1,
    minecraftVersion: "26.3",
    imageSize: 1024,
    generatedAt: "then",
    entries: [
      { ...entryFor(job, { status: "rendered", width: 1024, height: 1024, substitutions: [] }) },
      { ...entryFor({ ...job, file: "items/stone.png" }, { status: "failed", width: 0, height: 0, substitutions: [], error: "boom" }) },
    ],
  };
  const updated = entryFor(job, {
    status: "rendered_with_warnings",
    width: 1024,
    height: 1024,
    substitutions: [{ kind: "TEXTURE" }],
  });
  const merged = mergeEntries(first, [updated]);

  assert.equal(merged.entries.length, 2);
  const sword = merged.entries.find((entry) => entry.file === "items/diamond_sword.png");
  assert.equal(sword.status, "rendered_with_warnings");
  assert.deepEqual(sword.substitutions, [{ kind: "TEXTURE" }]);
  assert.equal(merged.entries.find((entry) => entry.file === "items/stone.png").status, "failed");
});

test("summarises counts by kind, variant and status", () => {
  const entries = [
    entryFor(job, { status: "rendered", width: 1024, height: 1024, substitutions: [] }),
    entryFor({ ...job, kind: "block", file: "blocks/stone.png" }, { status: "skipped", width: 0, height: 0, substitutions: [], error: "empty icon" }),
    entryFor(
      { ...job, variant: "strength", variantId: "minecraft:potion#strength", file: "items/potion_strength.png" },
      { status: "rendered_with_warnings", width: 1024, height: 1024, substitutions: [{ kind: "TEXTURE" }] },
    ),
    entryFor({ ...job, file: "items/broken.png" }, { status: "failed", width: 0, height: 0, substitutions: [], error: "boom" }),
  ];
  const summary = buildSummary(
    { minecraftVersion: "26.3", imageSize: 1024, entries },
    { durationMs: 42 },
  );

  assert.deepEqual(
    {
      total: summary.total,
      blocks: summary.blocks,
      items: summary.items,
      variants: summary.variants,
      rendered: summary.rendered,
      renderedWithWarnings: summary.renderedWithWarnings,
      failed: summary.failed,
      skipped: summary.skipped,
    },
    { total: 4, blocks: 1, items: 3, variants: 1, rendered: 1, renderedWithWarnings: 1, failed: 1, skipped: 1 },
  );
  assert.equal(summary.durationMs, 42);
});

test("writes atomic JSON and failed-only errors", () => {
  const manifest = {
    version: 1,
    minecraftVersion: "26.3",
    imageSize: 1024,
    generatedAt: "now",
    entries: [
      entryFor(job, { status: "rendered", width: 1024, height: 1024, substitutions: [] }),
      entryFor({ ...job, file: "items/broken.png" }, { status: "failed", width: 0, height: 0, substitutions: [], error: "boom" }),
    ],
  };
  writeManifest(path.join(dir, "manifest.json"), manifest);
  writeSummary(path.join(dir, "summary.json"), buildSummary(manifest, { durationMs: 1 }));
  writeFailed(path.join(dir, "failed.json"), manifest);

  assert.equal(fs.existsSync(path.join(dir, "manifest.json.tmp")), false);
  assert.equal(readManifest(path.join(dir, "manifest.json")).entries.length, 2);
  const failed = JSON.parse(fs.readFileSync(path.join(dir, "failed.json"), "utf8"));
  assert.equal(failed.errors.length, 1);
  assert.equal(failed.errors[0].file, "items/broken.png");
  assert.equal(failed.errors[0].error, "boom");
});
