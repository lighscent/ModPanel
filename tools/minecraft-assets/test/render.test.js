import assert from "node:assert/strict";
import fs from "node:fs";
import os from "node:os";
import path from "node:path";
import { after, beforeEach, test } from "node:test";
import { fakePng, fixtureCatalog } from "./fixtures.js";
import { renderCatalog } from "../src/render.js";

let output;
beforeEach(() => {
  output = fs.mkdtempSync(path.join(os.tmpdir(), "mcassets-render-command-"));
});
after(() => {
  if (output) fs.rmSync(output, { recursive: true, force: true });
});

test("writes manifest, failed and summary from a streaming run", async () => {
  const updates = [];
  const run = async (payload, onResult) => {
    assert.equal(payload.jobs.length, 3);
    const statuses = ["rendered", "skipped", "failed"];
    payload.jobs.forEach((job, index) => {
      onResult({
        type: "result",
        id: job.id,
        variantId: job.variantId,
        file: job.file,
        status: statuses[index],
        width: statuses[index] === "rendered" ? 1024 : 0,
        height: statuses[index] === "rendered" ? 1024 : 0,
        nonTransparentPixels: statuses[index] === "rendered" ? 10 : 0,
        substitutions: [],
        durationMs: 1,
        error: statuses[index] === "failed" ? "boom" : statuses[index] === "skipped" ? "empty icon" : null,
      });
    });
  };

  const result = await renderCatalog({
    catalog: fixtureCatalog,
    options: {
      outputDir: output,
      size: 1024,
      workers: 1,
      category: "all",
      limit: 3,
      progress: {
        update: (entry, completed, counts) => updates.push({ entry, completed, counts }),
        finish: () => {},
      },
    },
    run,
  });

  assert.equal(result.manifest.entries.length, 3);
  assert.equal(result.summary.total, 3);
  assert.equal(result.summary.rendered, 1);
  assert.equal(result.summary.skipped, 1);
  assert.equal(result.summary.failed, 1);
  assert.equal(result.failures, 1);
  assert.equal(updates.length, 3);

  const manifest = JSON.parse(fs.readFileSync(path.join(output, "manifest.json"), "utf8"));
  const failed = JSON.parse(fs.readFileSync(path.join(output, "failed.json"), "utf8"));
  const summary = JSON.parse(fs.readFileSync(path.join(output, "summary.json"), "utf8"));

  assert.equal(manifest.entries.length, 3);
  assert.equal(failed.errors.length, 1);
  assert.equal(failed.errors[0].error, "boom");
  assert.equal(summary.failed, 1);
});

test("a version or size change resets mixed manifest entries", async () => {
  fs.writeFileSync(
    path.join(output, "manifest.json"),
    JSON.stringify({
      version: 1,
      minecraftVersion: "26.2",
      imageSize: 512,
      entries: [{ id: "minecraft:old", file: "items/old.png", kind: "item", status: "rendered" }],
    }),
  );

  let rendered = 0;
  const result = await renderCatalog({
    catalog: fixtureCatalog,
    options: {
      outputDir: output,
      size: 1024,
      workers: 1,
      category: "all",
      limit: 1,
      progress: { update: () => {}, finish: () => {} },
    },
    run: async (payload, onResult) => {
      rendered += 1;
      const job = payload.jobs[0];
      onResult({
        file: job.file,
        status: "rendered",
        width: 1024,
        height: 1024,
        nonTransparentPixels: 10,
        substitutions: [],
      });
    },
  });

  assert.equal(rendered, 1);
  assert.equal(result.manifest.minecraftVersion, "26.3");
  assert.equal(result.manifest.imageSize, 1024);
  assert.equal(result.manifest.entries.some((entry) => entry.file === "items/old.png"), false);
  assert.deepEqual(result.manifest.expected, {
    minecraftVersion: "26.3",
    imageSize: 1024,
    baseBlocks: 5,
    baseItems: 12,
    variants: 26,
  });
});

test("rejects a bridge result set that omits a job", async () => {
  const run = async (payload, onResult) => {
    const job = payload.jobs[0];
    onResult({
      file: job.file,
      status: "rendered",
      width: 1024,
      height: 1024,
      nonTransparentPixels: 10,
      substitutions: [],
    });
  };

  await assert.rejects(
    renderCatalog({
      catalog: fixtureCatalog,
      options: {
        outputDir: output,
        size: 1024,
        workers: 1,
        category: "all",
        limit: 2,
        progress: { update: () => {}, finish: () => {} },
      },
      run,
    }),
    /returned 1 of 2 results/,
  );
});

test("a no-op run still refreshes failed.json", async () => {
  const one = {
    ...fixtureCatalog,
    blocks: [],
    items: [{ id: "minecraft:stone", name: "Stone", model: "minecraft:item/stone" }],
    effects: [],
    dyes: [],
  };
  fs.mkdirSync(path.join(output, "items"), { recursive: true });
  fs.writeFileSync(path.join(output, "items/stone.png"), fakePng(1024));
  fs.writeFileSync(
    path.join(output, "summary.json"),
    JSON.stringify({ minecraftVersion: "26.3", imageSize: 1024, durationMs: 1234 }),
  );
  fs.writeFileSync(
    path.join(output, "manifest.json"),
    JSON.stringify({
      version: 1,
      minecraftVersion: "26.3",
      imageSize: 1024,
      entries: [
        {
          id: "minecraft:stone",
          displayName: "Stone",
          kind: "item",
          file: "items/stone.png",
          status: "rendered",
          variant: null,
          variantId: null,
          width: 1024,
          height: 1024,
          nonTransparentPixels: 10,
          substitutions: [],
        },
        {
          id: "minecraft:broken",
          displayName: "Broken",
          kind: "item",
          file: "items/broken.png",
          status: "failed",
          variant: null,
          variantId: null,
          width: 0,
          height: 0,
          nonTransparentPixels: 0,
          substitutions: [],
          error: "boom",
        },
      ],
    }),
  );

  await renderCatalog({
    catalog: one,
    options: {
      outputDir: output,
      size: 1024,
      workers: 1,
      category: "all",
      progress: { update: () => {}, finish: () => {} },
    },
    run: async () => {
      throw new Error("should not render");
    },
  });

  const failed = JSON.parse(fs.readFileSync(path.join(output, "failed.json"), "utf8"));
  assert.equal(failed.errors.length, 1);
  assert.equal(failed.errors[0].error, "boom");
  const summary = JSON.parse(fs.readFileSync(path.join(output, "summary.json"), "utf8"));
  assert.equal(summary.durationMs, 1234);
});
