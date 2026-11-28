import assert from "node:assert/strict";
import fs from "node:fs";
import os from "node:os";
import path from "node:path";
import { after, beforeEach, test } from "node:test";
import { fixtureCatalog, fakePng } from "./fixtures.js";
import { buildBaseJobs, planJobs } from "../src/jobs.js";

let output;

beforeEach(() => {
  output = fs.mkdtempSync(path.join(os.tmpdir(), "mcassets-jobs-"));
});

after(() => {
  if (output) fs.rmSync(output, { recursive: true, force: true });
});

function write(relative, buffer) {
  const file = path.join(output, relative);
  fs.mkdirSync(path.dirname(file), { recursive: true });
  fs.writeFileSync(file, buffer);
}

test("builds base jobs and special renderers", () => {
  const jobs = buildBaseJobs(fixtureCatalog);
  assert.equal(jobs.length, 17);
  assert.equal(new Set(jobs.map((entry) => entry.file)).size, 17);

  assert.equal(jobs.find((entry) => entry.id === "minecraft:water").kind, "fluid");
  assert.equal(jobs.find((entry) => entry.id === "minecraft:lava").kind, "fluid");
  assert.equal(jobs.find((entry) => entry.id === "minecraft:end_portal").kind, "portal");
  assert.equal(jobs.find((entry) => entry.id === "minecraft:end_gateway").kind, "portal");
  assert.equal(jobs.find((entry) => entry.id === "minecraft:stone").kind, "block");
  assert.equal(jobs.find((entry) => entry.id === "minecraft:diamond_sword").kind, "item");
  assert.equal(jobs.find((entry) => entry.file === "blocks/stone.png").model, "minecraft:block/stone");
});

test("filters by category and item", () => {
  const all = planJobs({ catalog: fixtureCatalog, category: "all", size: 1024, outputDir: output });
  assert.equal(all.total, 43);

  assert.equal(planJobs({ catalog: fixtureCatalog, category: "blocks", size: 1024, outputDir: output }).total, 5);
  assert.equal(planJobs({ catalog: fixtureCatalog, category: "items", size: 1024, outputDir: output }).total, 12);
  assert.equal(planJobs({ catalog: fixtureCatalog, category: "variants", size: 1024, outputDir: output }).total, 26);

  const one = planJobs({ catalog: fixtureCatalog, item: "minecraft:potion", size: 1024, outputDir: output });
  assert.equal(one.total, 1);
  assert.equal(one.jobs[0].file, "items/potion.png");

  const withVariants = planJobs({
    catalog: fixtureCatalog,
    item: "minecraft:potion",
    variants: true,
    size: 1024,
    outputDir: output,
  });
  assert.equal(withVariants.total, 3);

  assert.throws(
    () => planJobs({ catalog: fixtureCatalog, item: "minecraft:nope", size: 1024, outputDir: output }),
    /Unknown registry id/,
  );
});

test("limits and resumes without trusting partial files", () => {
  const limited = planJobs({ catalog: fixtureCatalog, category: "all", size: 1024, limit: 3, outputDir: output });
  assert.equal(limited.jobs.length, 3);
  assert.equal(limited.total, 43);

  write("blocks/stone.png", fakePng(1024));
  const recorded = { entries: [{ file: "blocks/stone.png", status: "rendered" }] };
  const resumed = planJobs({ catalog: fixtureCatalog, category: "all", size: 1024, outputDir: output, manifest: recorded });
  assert.equal(resumed.existing, 1);
  assert.equal(resumed.jobs.some((entry) => entry.file === "blocks/stone.png"), false);

  const orphan = planJobs({ catalog: fixtureCatalog, category: "all", size: 1024, outputDir: output });
  assert.equal(orphan.jobs.some((entry) => entry.file === "blocks/stone.png"), true);

  write("blocks/water.png", fakePng(512));
  write("items/diamond_sword.png", Buffer.alloc(0));
  const recordedWrong = {
    entries: [
      { file: "blocks/water.png", status: "rendered" },
      { file: "items/diamond_sword.png", status: "rendered" },
    ],
  };
  const wrongSize = planJobs({
    catalog: fixtureCatalog,
    category: "all",
    size: 1024,
    outputDir: output,
    manifest: recordedWrong,
  });
  assert.equal(wrongSize.jobs.some((entry) => entry.file === "blocks/water.png"), true);
  assert.equal(wrongSize.jobs.some((entry) => entry.file === "items/diamond_sword.png"), true);

  const forced = planJobs({ catalog: fixtureCatalog, category: "all", size: 1024, outputDir: output, force: true });
  assert.equal(forced.existing, 0);
  assert.equal(forced.jobs.some((entry) => entry.file === "blocks/stone.png"), true);
});

test("force and retry-skipped override recorded skips and stale files", () => {
  write("blocks/end_portal.png", fakePng(1024));
  const skipped = { entries: [{ file: "blocks/end_portal.png", status: "skipped" }] };

  const normal = planJobs({ catalog: fixtureCatalog, category: "all", size: 1024, outputDir: output, manifest: skipped });
  assert.equal(normal.jobs.some((entry) => entry.file === "blocks/end_portal.png"), false);

  const retried = planJobs({
    catalog: fixtureCatalog,
    category: "all",
    size: 1024,
    outputDir: output,
    manifest: skipped,
    retrySkipped: true,
  });
  assert.equal(retried.jobs.some((entry) => entry.file === "blocks/end_portal.png"), true);

  const forced = planJobs({ catalog: fixtureCatalog, category: "all", size: 1024, outputDir: output, manifest: skipped, force: true });
  assert.equal(forced.jobs.some((entry) => entry.file === "blocks/end_portal.png"), true);

  const failed = { entries: [{ file: "blocks/end_portal.png", status: "failed" }] };
  const failedRun = planJobs({ catalog: fixtureCatalog, category: "all", size: 1024, outputDir: output, manifest: failed });
  assert.equal(failedRun.jobs.some((entry) => entry.file === "blocks/end_portal.png"), true);
});

test("honours manifest skips and retry-skipped", () => {
  const manifest = { entries: [{ file: "blocks/water.png", status: "skipped" }] };
  const skipped = planJobs({
    catalog: fixtureCatalog,
    category: "all",
    size: 1024,
    outputDir: output,
    manifest,
  });
  assert.equal(skipped.manifestSkipped, 1);
  assert.equal(skipped.jobs.some((entry) => entry.file === "blocks/water.png"), false);

  const retried = planJobs({
    catalog: fixtureCatalog,
    category: "all",
    size: 1024,
    outputDir: output,
    manifest,
    retrySkipped: true,
  });
  assert.equal(retried.jobs.some((entry) => entry.file === "blocks/water.png"), true);
});
