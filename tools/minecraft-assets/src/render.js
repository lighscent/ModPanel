import fs from "node:fs";
import path from "node:path";
import { runRender } from "./bridge.js";
import { loadCatalog } from "./catalog.js";
import { planJobs } from "./jobs.js";
import {
  buildSummary,
  entryFor,
  mergeEntries,
  readManifest,
  writeFailed,
  writeManifest,
  writeSummary,
} from "./manifest.js";
import { CACHE_DIR, OUTPUT_DIR } from "./paths.js";
import { createProgress } from "./progress.js";
import { buildVariantJobs } from "./variants.js";

function cleanTemporaryFiles(directory) {
  if (!fs.existsSync(directory)) return 0;
  let removed = 0;
  for (const entry of fs.readdirSync(directory, { withFileTypes: true })) {
    const file = path.join(directory, entry.name);
    if (entry.isDirectory()) {
      removed += cleanTemporaryFiles(file);
    } else if (entry.name.endsWith(".tmp")) {
      fs.rmSync(file, { force: true });
      removed += 1;
    }
  }
  return removed;
}

export async function renderCatalog({ catalog, options, run = runRender }) {
  const outputDir = options.outputDir;
  const size = options.size;
  const manifestPath = path.join(outputDir, "manifest.json");
  const failedPath = path.join(outputDir, "failed.json");
  const summaryPath = path.join(outputDir, "summary.json");
  const existingManifest = readManifest(manifestPath);
  const expected = {
    minecraftVersion: catalog.minecraftVersion,
    imageSize: size,
    baseBlocks: catalog.blocks.length,
    baseItems: catalog.items.length,
    variants: buildVariantJobs(catalog).length,
  };

  let manifest;
  if (
    existingManifest &&
    (existingManifest.minecraftVersion !== catalog.minecraftVersion || existingManifest.imageSize !== size)
  ) {
    process.stderr.write(
      `Output has ${existingManifest.minecraftVersion}/${existingManifest.imageSize}px entries; ` +
        `resetting for ${catalog.minecraftVersion}/${size}px.\n`,
    );
    manifest = {
      version: 1,
      minecraftVersion: catalog.minecraftVersion,
      imageSize: size,
      generatedAt: new Date().toISOString(),
      entries: [],
    };
  } else {
    manifest =
      existingManifest ?? {
        version: 1,
        minecraftVersion: catalog.minecraftVersion,
        imageSize: size,
        generatedAt: new Date().toISOString(),
        entries: [],
      };
  }
  manifest = { ...manifest, minecraftVersion: catalog.minecraftVersion, imageSize: size, expected };

  const plan = planJobs({
    catalog,
    category: options.category,
    item: options.item,
    variants: options.variants,
    size,
    force: options.force,
    retrySkipped: options.retrySkipped,
    limit: options.limit,
    manifest,
    outputDir,
  });

  const progress =
    options.progress ??
    createProgress({
      total: plan.jobs.length,
      existing: plan.existing,
      manifestSkipped: plan.manifestSkipped,
    });

  if (plan.jobs.length === 0) {
    let previousDuration = 0;
    try {
      previousDuration = JSON.parse(fs.readFileSync(summaryPath, "utf8")).durationMs ?? 0;
    } catch {
      // No previous summary; a no-op run has no new duration to report.
    }
    const summary = buildSummary(manifest, { durationMs: previousDuration });
    fs.mkdirSync(outputDir, { recursive: true });
    writeManifest(manifestPath, manifest);
    writeFailed(failedPath, manifest);
    writeSummary(summaryPath, summary);
    progress.finish(summary, { completed: 0, rendered: 0, warnings: 0, failed: 0, skipped: 0 });
    return { manifest, summary, failures: summary.failed, completed: 0, plan };
  }

  const removed = cleanTemporaryFiles(outputDir);
  if (removed > 0) process.stderr.write(`Removed ${removed} stale temporary file(s).\n`);

  const jobByFile = new Map(plan.jobs.map((job) => [job.file, job]));
  const counts = { rendered: 0, warnings: 0, failed: 0, skipped: 0 };
  const seen = new Set();
  const started = Date.now();
  let completed = 0;

  const payload = {
    version: catalog.minecraftVersion,
    cacheRoot: options.cacheRoot,
    outputDir,
    size,
    workers: options.workers,
    jobs: plan.jobs,
  };

  try {
    await run(payload, (result) => {
      const job = jobByFile.get(result.file);
      if (!job) return;
      seen.add(result.file);
      const entry = entryFor(job, result);
      manifest = mergeEntries(manifest, [entry]);
      completed += 1;

      if (result.status === "rendered") counts.rendered += 1;
      else if (result.status === "rendered_with_warnings") counts.warnings += 1;
      else if (result.status === "failed") counts.failed += 1;
      else if (result.status === "skipped") counts.skipped += 1;

      if (completed % 10 === 0 || completed === plan.jobs.length) {
        writeManifest(manifestPath, manifest);
        writeFailed(failedPath, manifest);
      }
      progress.update(entry, completed, counts);
    }, { verbose: options.verbose });
  } finally {
    writeManifest(manifestPath, manifest);
    writeFailed(failedPath, manifest);
  }

  if (seen.size !== plan.jobs.length) {
    const missing = plan.jobs.filter((job) => !seen.has(job.file)).map((job) => job.file);
    throw new Error(
      `Bridge returned ${seen.size} of ${plan.jobs.length} results; missing: ${missing.slice(0, 5).join(", ")}`,
    );
  }

  const summary = buildSummary(manifest, { durationMs: Date.now() - started });
  writeSummary(summaryPath, summary);
  progress.finish(summary, { ...counts, completed });

  return { manifest, summary, failures: summary.failed, completed, plan };
}

export async function renderCommand(options) {
  const size = Number(options.size ?? 1024);
  const workers = Number(options.workers ?? 4);
  if (!Number.isInteger(size) || size < 16 || size > 4096) {
    throw new Error("--size must be an integer between 16 and 4096");
  }
  if (!Number.isInteger(workers) || workers < 1 || workers > 64) {
    throw new Error("--workers must be an integer between 1 and 64");
  }

  const catalog = await loadCatalog({
    version: options.version,
    cacheRoot: options.cacheRoot,
    minecraftDir: options.minecraftDir,
    refresh: options.refresh,
  });

  const result = await renderCatalog({
    catalog,
    options: {
      ...options,
      size,
      workers,
      outputDir: options.outputDir ?? OUTPUT_DIR,
      cacheRoot: options.cacheRoot ?? CACHE_DIR,
      category: options.category ?? "all",
    },
  });

  if (options.strict && result.failures > 0) return 1;
  return 0;
}
