import fs from "node:fs";
import path from "node:path";
import { isCompletePng, readPngHeader } from "./png.js";
import { buildVariantJobs, localName } from "./variants.js";

function baseJob(entry, kind, file, extra = {}) {
  return {
    id: entry.id,
    renderId: entry.id,
    kind,
    variant: null,
    variantId: null,
    file,
    displayName: entry.name,
    model: entry.model ?? null,
    potionEffect: null,
    leatherColor: null,
    fireworkColor: null,
    fluid: null,
    portal: null,
    ...extra,
  };
}

const FLUIDS = new Map([
  ["minecraft:water", "WATER"],
  ["minecraft:lava", "LAVA"],
]);

const PORTALS = new Map([
  ["minecraft:end_portal", "END_PORTAL"],
  ["minecraft:end_gateway", "END_GATEWAY"],
]);

export function buildBaseJobs(catalog) {
  const jobs = [];
  for (const block of catalog.blocks) {
    const file = `blocks/${localName(block.id)}.png`;
    if (FLUIDS.has(block.id)) {
      jobs.push(baseJob(block, "fluid", file, { fluid: FLUIDS.get(block.id) }));
    } else if (PORTALS.has(block.id)) {
      jobs.push(baseJob(block, "portal", file, { portal: PORTALS.get(block.id) }));
    } else {
      jobs.push(baseJob(block, "block", file));
    }
  }
  for (const item of catalog.items) {
    jobs.push(baseJob(item, "item", `items/${localName(item.id)}.png`));
  }
  return jobs.sort((a, b) => a.file.localeCompare(b.file));
}

function completeFile(file, size) {
  try {
    const png = fs.readFileSync(file);
    if (!isCompletePng(png)) return false;
    const dimensions = readPngHeader(png);
    return dimensions.width === size && dimensions.height === size;
  } catch {
    return false;
  }
}

export function planJobs({
  catalog,
  category = "all",
  item,
  variants = false,
  size = 1024,
  force = false,
  retrySkipped = false,
  limit,
  manifest,
  outputDir,
}) {
  if (!["blocks", "items", "variants", "all"].includes(category)) {
    throw new Error(`Unknown category '${category}' (use blocks, items, variants or all).`);
  }

  const base = buildBaseJobs(catalog);
  const variantJobs = buildVariantJobs(catalog);
  let candidates;

  if (item) {
    const baseJob = base.find((entry) => entry.id === item);
    if (!baseJob) throw new Error(`Unknown registry id: ${item}`);
    candidates = [baseJob];
    if (variants) {
      candidates.push(...variantJobs.filter((entry) => entry.id === item));
    }
  } else if (category === "blocks") {
    candidates = base.filter((entry) => entry.kind !== "item");
  } else if (category === "items") {
    candidates = base.filter((entry) => entry.kind === "item");
  } else if (category === "variants") {
    candidates = variantJobs;
  } else {
    candidates = [...base, ...variantJobs];
  }

  const files = new Set();
  for (const candidate of candidates) {
    if (files.has(candidate.file)) throw new Error(`Duplicate output file: ${candidate.file}`);
    files.add(candidate.file);
  }

  const manifestByFile = new Map((manifest?.entries ?? []).map((entry) => [entry.file, entry]));
  const jobs = [];
  let existing = 0;
  let manifestSkipped = 0;

  for (const candidate of candidates) {
    const recorded = manifestByFile.get(candidate.file);
    if (recorded?.status === "skipped" && !retrySkipped && !force) {
      manifestSkipped += 1;
      continue;
    }

    // A PNG is only proof of completion when the manifest also recorded a successful
    // render. An orphan from a killed run, or a failed entry with a stale file, is
    // re-rendered so the metadata catches up.
    const recordedRendered =
      recorded != null &&
      (recorded.status === "rendered" || recorded.status === "rendered_with_warnings");
    if (!force && recordedRendered && outputDir && completeFile(path.join(outputDir, candidate.file), size)) {
      existing += 1;
      continue;
    }
    jobs.push(candidate);
  }

  const total = jobs.length;
  if (limit != null) {
    if (!Number.isInteger(limit) || limit < 1) throw new Error("--limit must be a positive integer");
    jobs.length = Math.min(jobs.length, limit);
  }

  return { jobs, total, existing, manifestSkipped };
}
