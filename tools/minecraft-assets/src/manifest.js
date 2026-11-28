import fs from "node:fs";
import path from "node:path";

export function entryFor(job, result) {
  const entry = {
    id: job.id,
    displayName: job.displayName,
    kind: job.kind === "item" ? "item" : "block",
    file: job.file,
    status: result.status,
    model: job.model ?? null,
    variant: job.variant ?? null,
    variantId: job.variantId ?? null,
    width: result.width ?? 0,
    height: result.height ?? 0,
    nonTransparentPixels: result.nonTransparentPixels ?? 0,
    substitutions: result.substitutions ?? [],
  };
  if (result.error) entry.error = result.error;
  return entry;
}

function compareEntries(a, b) {
  return (
    a.kind.localeCompare(b.kind) ||
    a.id.localeCompare(b.id) ||
    (a.variantId ?? "").localeCompare(b.variantId ?? "") ||
    a.file.localeCompare(b.file)
  );
}

export function mergeEntries(manifest, entries) {
  const base = manifest ?? {
    version: 1,
    minecraftVersion: null,
    imageSize: null,
    generatedAt: new Date().toISOString(),
    entries: [],
  };
  const byFile = new Map(base.entries.map((entry) => [entry.file, entry]));
  for (const entry of entries) byFile.set(entry.file, entry);
  return {
    ...base,
    generatedAt: new Date().toISOString(),
    entries: [...byFile.values()].sort(compareEntries),
  };
}

export function buildSummary(manifest, { durationMs = 0 } = {}) {
  const entries = manifest.entries ?? [];
  const count = (predicate) => entries.filter(predicate).length;
  const variants = count((entry) => entry.variantId != null);

  return {
    minecraftVersion: manifest.minecraftVersion,
    imageSize: manifest.imageSize,
    total: entries.length,
    blocks: count((entry) => entry.kind === "block"),
    items: count((entry) => entry.kind === "item"),
    variants,
    baseBlocks: count((entry) => entry.kind === "block" && entry.variantId == null),
    baseItems: count((entry) => entry.kind === "item" && entry.variantId == null),
    rendered: count((entry) => entry.status === "rendered"),
    renderedWithWarnings: count((entry) => entry.status === "rendered_with_warnings"),
    failed: count((entry) => entry.status === "failed"),
    skipped: count((entry) => entry.status === "skipped"),
    durationMs,
    generatedAt: new Date().toISOString(),
  };
}

export function writeJsonAtomic(file, value) {
  fs.mkdirSync(path.dirname(file), { recursive: true });
  const temporary = `${file}.tmp`;
  fs.writeFileSync(temporary, `${JSON.stringify(value, null, 2)}\n`, "utf8");
  fs.renameSync(temporary, file);
}

export function writeManifest(file, manifest) {
  writeJsonAtomic(file, manifest);
}

export function writeSummary(file, summary) {
  writeJsonAtomic(file, summary);
}

export function writeFailed(file, manifest) {
  writeJsonAtomic(file, {
    version: 1,
    minecraftVersion: manifest.minecraftVersion,
    errors: (manifest.entries ?? [])
      .filter((entry) => entry.status === "failed")
      .map((entry) => ({
        id: entry.id,
        variantId: entry.variantId,
        file: entry.file,
        error: entry.error ?? "render failed",
      })),
  });
}

export function readManifest(file) {
  if (!fs.existsSync(file)) return null;
  return JSON.parse(fs.readFileSync(file, "utf8"));
}
