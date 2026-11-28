import fs from "node:fs";
import path from "node:path";
import { isCompletePng, readPngHeader } from "./png.js";
import { CACHE_DIR, OUTPUT_DIR, PLUGIN_ICON_DIR } from "./paths.js";

function timestamp() {
  return new Date().toISOString().replace(/[:.]/g, "-");
}

function pngCount(directory) {
  if (!fs.existsSync(directory)) return 0;
  return fs.readdirSync(directory).filter((name) => name.endsWith(".png")).length;
}

function sourceHeader(file) {
  const png = fs.readFileSync(file);
  if (!isCompletePng(png)) throw new Error("truncated PNG (missing IEND)");
  return readPngHeader(png);
}

function assertComplete(manifest, entries, allowPartial) {
  if (allowPartial) return;
  const expected = manifest.expected;
  if (!expected) {
    throw new Error(
      "This manifest has no expected catalog counts, so a partial export cannot be ruled out. " +
        "Run 'yarn render' again to record them, or pass --allow-partial.",
    );
  }
  if (manifest.minecraftVersion !== expected.minecraftVersion || manifest.imageSize !== expected.imageSize) {
    throw new Error("The manifest's version/size does not match its expected catalog metadata.");
  }
  const baseCount = entries.filter((entry) => entry.variantId == null).length;
  const variantCount = entries.filter((entry) => entry.variantId != null).length;
  const expectedBase = expected.baseBlocks + expected.baseItems;
  if (baseCount !== expectedBase || variantCount !== expected.variants) {
    throw new Error(
      `The export is partial (${baseCount}/${expectedBase} base, ${variantCount}/${expected.variants} variants). ` +
        "Run the full 'yarn render', or pass --allow-partial.",
    );
  }
}

export function syncPlugin({
  outputDir = OUTPUT_DIR,
  pluginDir = PLUGIN_ICON_DIR,
  cacheDir = CACHE_DIR,
  dryRun = false,
  keepLegacy = false,
  allowFailures = false,
  allowPartial = false,
} = {}) {
  const manifestPath = path.join(outputDir, "manifest.json");
  if (!fs.existsSync(manifestPath)) throw new Error(`No manifest at ${manifestPath}; run 'yarn render' first.`);
  const manifest = JSON.parse(fs.readFileSync(manifestPath, "utf8"));

  assertComplete(manifest, manifest.entries, allowPartial);

  if (
    !allowFailures &&
    manifest.entries.some((entry) => entry.status === "failed" && entry.variantId == null)
  ) {
    throw new Error("The export has failed base renders; fix or re-run them, or pass --allow-failures.");
  }

  const entries = manifest.entries.filter(
    (entry) =>
      entry.variantId == null &&
      (entry.status === "rendered" || entry.status === "rendered_with_warnings"),
  );
  if (entries.length === 0) throw new Error("The manifest has no base icons to sync.");

  const destinations = new Map();
  let bytes = 0;
  for (const entry of entries) {
    const source = path.join(outputDir, entry.file);
    const destination = path.basename(entry.file);
    if (destinations.has(destination)) {
      throw new Error(
        `Filename collision for ${destination}: ${destinations.get(destination).file} and ${entry.file}`,
      );
    }
    destinations.set(destination, entry);

    if (!fs.existsSync(source)) throw new Error(`Missing exported icon: ${source}`);
    const header = sourceHeader(source);
    if (header.width !== manifest.imageSize || header.height !== manifest.imageSize) {
      throw new Error(
        `${entry.file}: ${header.width}x${header.height}, expected ${manifest.imageSize}x${manifest.imageSize}`,
      );
    }
    bytes += fs.statSync(source).size;
  }

  const existing = pngCount(pluginDir);
  const stamp = timestamp();
  const backupPath = path.join(cacheDir, "legacy-icons", stamp);
  const metadataPath = path.join(cacheDir, "legacy-icons", `${stamp}.json`);
  const stagingPath = path.join(cacheDir, "sync-staging", stamp);
  const legacyAliases = [
    ["chain", "iron_chain"],
    ["grass", "short_grass"],
  ];

  const copyAliases = (directory) => {
    for (const [legacy, modern] of legacyAliases) {
      const source = path.join(directory, `${modern}.png`);
      const target = path.join(directory, `${legacy}.png`);
      if (fs.existsSync(source) && !fs.existsSync(target)) fs.copyFileSync(source, target);
    }
  };

  if (dryRun) {
    return {
      copied: entries.length,
      existing,
      removed: keepLegacy ? 0 : existing,
      bytes,
      backupPath: keepLegacy ? null : backupPath,
      timestamp: stamp,
    };
  }

  if (keepLegacy) {
    fs.mkdirSync(pluginDir, { recursive: true });
    for (const entry of entries) {
      fs.copyFileSync(path.join(outputDir, entry.file), path.join(pluginDir, path.basename(entry.file)));
    }
    copyAliases(pluginDir);
    return { copied: entries.length, existing, removed: 0, bytes, backupPath: null, timestamp: stamp };
  }

  // Stage the complete new set first, then swap it in. A kill during the copy leaves the
  // live folder untouched; a kill after the backup move leaves the previous set restorable.
  fs.mkdirSync(stagingPath, { recursive: true });
  try {
    for (const entry of entries) {
      fs.copyFileSync(path.join(outputDir, entry.file), path.join(stagingPath, path.basename(entry.file)));
    }
    copyAliases(stagingPath);
  } catch (error) {
    fs.rmSync(stagingPath, { recursive: true, force: true });
    throw error;
  }

  let moved = false;
  try {
    if (fs.existsSync(pluginDir)) {
      if (fs.readdirSync(pluginDir).length > 0) {
        fs.mkdirSync(path.dirname(backupPath), { recursive: true });
        fs.renameSync(pluginDir, backupPath);
        moved = true;
      } else {
        fs.rmdirSync(pluginDir);
      }
    }

    fs.mkdirSync(path.dirname(pluginDir), { recursive: true });
    try {
      fs.renameSync(stagingPath, pluginDir);
    } catch {
      fs.mkdirSync(pluginDir, { recursive: true });
      fs.cpSync(stagingPath, pluginDir, { recursive: true });
      fs.rmSync(stagingPath, { recursive: true, force: true });
    }

    if (moved) {
      fs.writeFileSync(
        metadataPath,
        `${JSON.stringify(
          {
            createdAt: new Date().toISOString(),
            backupPath,
            files: existing,
            copied: entries.length,
            manifest: path.join(outputDir, "manifest.json"),
          },
          null,
          2,
        )}\n`,
        "utf8",
      );
    }
  } catch (error) {
    fs.rmSync(stagingPath, { recursive: true, force: true });
    if (moved && fs.existsSync(backupPath)) {
      fs.rmSync(pluginDir, { recursive: true, force: true });
      fs.renameSync(backupPath, pluginDir);
    }
    throw error;
  }

  return {
    copied: entries.length,
    existing,
    removed: moved ? existing : 0,
    bytes,
    backupPath: moved ? backupPath : null,
    timestamp: stamp,
  };
}

export function syncCommand({
  outputDir = OUTPUT_DIR,
  pluginDir = PLUGIN_ICON_DIR,
  cacheDir = CACHE_DIR,
  dryRun = false,
  keepLegacy = false,
  allowFailures = false,
  allowPartial = false,
} = {}) {
  const result = syncPlugin({
    outputDir,
    pluginDir,
    cacheDir,
    dryRun,
    keepLegacy,
    allowFailures,
    allowPartial,
  });
  const megabytes = (result.bytes / 1024 / 1024).toFixed(1);

  if (dryRun) {
    process.stdout.write(
      `Dry run: would copy ${result.copied} base icons (${megabytes} MB) to ${pluginDir}; ` +
        `${result.existing} existing PNGs` +
        (result.backupPath ? `; backup would be ${result.backupPath}` : "; no backup (--keep-legacy)") +
        ".\n",
    );
  } else {
    process.stdout.write(
      `Synced ${result.copied} base icons (${megabytes} MB) to ${pluginDir}` +
        (result.backupPath ? `; previous set backed up to ${result.backupPath}` : "") +
        ".\n",
    );
  }
  return 0;
}
