import assert from "node:assert/strict";
import fs from "node:fs";
import os from "node:os";
import path from "node:path";
import { after, beforeEach, test } from "node:test";
import { fakePng } from "./fixtures.js";
import { buildSummary } from "../src/manifest.js";
import { verifyExport } from "../src/verify.js";

let dir;
beforeEach(() => {
  dir = fs.mkdtempSync(path.join(os.tmpdir(), "mcassets-verify-"));
});
after(() => {
  if (dir) fs.rmSync(dir, { recursive: true, force: true });
});

function write(relative, buffer) {
  const file = path.join(dir, relative);
  fs.mkdirSync(path.dirname(file), { recursive: true });
  fs.writeFileSync(file, buffer);
}

function fixture(status = "rendered") {
  const manifest = {
    minecraftVersion: "26.3",
    imageSize: 1024,
    entries: [
      {
        id: "minecraft:stone",
        displayName: "Stone",
        kind: "block",
        file: "blocks/stone.png",
        status,
        model: "minecraft:block/stone",
        variant: null,
        variantId: null,
        width: 1024,
        height: 1024,
        nonTransparentPixels: 100,
        substitutions: [],
      },
    ],
  };
  write("blocks/stone.png", fakePng(1024));
  return { manifest, summary: buildSummary(manifest) };
}

test("passes a consistent export", () => {
  const { manifest, summary } = fixture();
  const result = verifyExport({ outputDir: dir, manifest, summary });
  assert.deepEqual(result.errors, []);
});

test("reports missing files, wrong sizes and summary drift", () => {
  const { manifest, summary } = fixture();
  fs.rmSync(path.join(dir, "blocks/stone.png"));
  write("items/orphan.png", fakePng(1024));
  summary.blocks = 99;

  const result = verifyExport({ outputDir: dir, manifest, summary });
  assert.equal(result.errors.some((error) => /missing/i.test(error)), true);
  assert.equal(result.errors.some((error) => /orphan/i.test(error)), true);
  assert.equal(result.errors.some((error) => /summary/i.test(error)), true);
});

test("rejects a render without alpha", () => {
  const { manifest, summary } = fixture();
  const png = fakePng(1024);
  png[25] = 2;
  write("blocks/stone.png", png);
  const result = verifyExport({ outputDir: dir, manifest, summary });
  assert.equal(result.errors.some((error) => /alpha/i.test(error)), true);
});
