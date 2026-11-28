import fs from "node:fs";
import path from "node:path";
import { buildSummary } from "./manifest.js";
import { isCompletePng, readPngHeader } from "./png.js";

function pngFiles(directory, base = directory) {
  if (!fs.existsSync(directory)) return [];
  const files = [];
  for (const entry of fs.readdirSync(directory, { withFileTypes: true })) {
    const file = path.join(directory, entry.name);
    if (entry.isDirectory()) {
      files.push(...pngFiles(file, base));
    } else if (entry.name.endsWith(".png")) {
      files.push(path.relative(base, file).split(path.sep).join("/"));
    }
  }
  return files;
}

function headerOf(file) {
  const png = fs.readFileSync(file);
  if (!isCompletePng(png)) throw new Error("truncated PNG (missing IEND)");
  return readPngHeader(png);
}

export function verifyExport({ outputDir, manifest, summary }) {
  const errors = [];
  const warnings = [];
  const entries = manifest.entries ?? [];
  const expectedFiles = new Set();

  for (const entry of entries) {
    expectedFiles.add(entry.file);
    const file = path.join(outputDir, entry.file);

    if (entry.status === "skipped" || entry.status === "failed") {
      if (fs.existsSync(file)) warnings.push(`${entry.file}: ${entry.status} entry still has a PNG`);
      continue;
    }

    if (!fs.existsSync(file)) {
      errors.push(`${entry.file}: missing rendered PNG`);
      continue;
    }

    try {
      const header = headerOf(file);
      if (header.width !== manifest.imageSize || header.height !== manifest.imageSize) {
        errors.push(
          `${entry.file}: ${header.width}x${header.height}, expected ${manifest.imageSize}x${manifest.imageSize}`,
        );
      }
      if (header.colorType !== 4 && header.colorType !== 6) {
        errors.push(`${entry.file}: PNG color type ${header.colorType} has no alpha channel`);
      }
    } catch (error) {
      errors.push(`${entry.file}: ${error.message}`);
    }

    if (entry.nonTransparentPixels != null && !(entry.nonTransparentPixels > 0)) {
      errors.push(`${entry.file}: manifest reports a blank image`);
    }
    if (entry.status === "rendered" && (entry.substitutions?.length ?? 0) > 0) {
      warnings.push(`${entry.file}: rendered entry carries substitutions`);
    }
    if (entry.status === "rendered_with_warnings" && (entry.substitutions?.length ?? 0) === 0) {
      warnings.push(`${entry.file}: warning entry has no recorded substitution`);
    }
  }

  for (const file of pngFiles(outputDir)) {
    if (!expectedFiles.has(file)) errors.push(`${file}: orphan PNG is not in manifest.json`);
  }

  if (summary) {
    const actual = buildSummary(manifest);
    for (const field of [
      "total",
      "blocks",
      "items",
      "variants",
      "rendered",
      "renderedWithWarnings",
      "failed",
      "skipped",
      "imageSize",
      "minecraftVersion",
    ]) {
      if (summary[field] !== actual[field]) {
        errors.push(`summary.json ${field} is ${summary[field]}, expected ${actual[field]}`);
      }
    }
  }

  return { errors, warnings, counts: buildSummary(manifest) };
}

export function verifyCommand({ outputDir }) {
  const manifestPath = path.join(outputDir, "manifest.json");
  const summaryPath = path.join(outputDir, "summary.json");
  if (!fs.existsSync(manifestPath)) throw new Error(`No manifest at ${manifestPath}; run 'yarn render' first.`);
  if (!fs.existsSync(summaryPath)) throw new Error(`No summary at ${summaryPath}; run 'yarn render' first.`);

  const manifest = JSON.parse(fs.readFileSync(manifestPath, "utf8"));
  const summary = JSON.parse(fs.readFileSync(summaryPath, "utf8"));
  const result = verifyExport({ outputDir, manifest, summary });

  if (result.warnings.length > 0) {
    for (const warning of result.warnings) process.stderr.write(`warning: ${warning}\n`);
  }
  if (result.errors.length > 0) {
    for (const error of result.errors) process.stderr.write(`error: ${error}\n`);
    return 1;
  }

  process.stdout.write(
    `Verified ${manifest.entries.length} entries: ` +
      `${result.counts.rendered} rendered, ${result.counts.renderedWithWarnings} warnings, ` +
      `${result.counts.failed} failed, ${result.counts.skipped} skipped.\n`,
  );
  return 0;
}
