import { spawnSync } from "node:child_process";
import fs from "node:fs";
import os from "node:os";
import path from "node:path";
import { JAVA_BRIDGE_DIR } from "../src/paths.js";

/**
 * Regenerates the 26.3 block-entity overlay from the resolved renderer JAR.
 * Signs are flat item sprites in 26.3; the renderer's bundled table still lists them
 * as block entities, which forces the missing entity/signs/* textures.
 */
const argJar = process.argv.indexOf("--jar");
const rendererJar = argJar >= 0 ? process.argv[argJar + 1] : findRendererJar();
const target = path.join(
  JAVA_BRIDGE_DIR,
  "src",
  "main",
  "resources",
  "lib",
  "minecraft",
  "renderer",
  "block_models.json",
);

const temp = fs.mkdtempSync(path.join(os.tmpdir(), "mcassets-overlay-"));
try {
  const entry = "lib/minecraft/renderer/block_models.json";
  const jar = javaTool("jar");
  const result = spawnSync(jar, ["xf", rendererJar, entry], { cwd: temp, encoding: "utf8" });
  if (result.status !== 0) throw new Error(result.stderr || "jar extraction failed");

  const table = JSON.parse(fs.readFileSync(path.join(temp, entry), "utf8"));
  let removed = 0;
  for (const [name, model] of Object.entries(table.models ?? {})) {
    if (!Array.isArray(model.blocks)) continue;
    const kept = model.blocks.filter((block) => {
      const isSign = /entity\/signs\//.test(block.texture ?? "");
      if (isSign) removed += 1;
      return !isSign;
    });
    model.blocks = kept;
    if (kept.length === 0) delete table.models[name];
  }

  if (removed === 0) throw new Error("No entity/signs rows found; the renderer table format changed.");
  fs.mkdirSync(path.dirname(target), { recursive: true });
  fs.writeFileSync(target, `${JSON.stringify(table, null, 2)}\n`, "utf8");
  process.stdout.write(`Removed ${removed} sign rows; wrote ${target}\n`);
} finally {
  fs.rmSync(temp, { recursive: true, force: true });
}

function findRendererJar() {
  const base = path.join(
    process.env.USERPROFILE ?? os.homedir(),
    ".gradle",
    "caches",
    "modules-2",
    "files-2.1",
    "com.github.minecraft-library.asset-renderer",
    "asset-renderer",
    "8c094de29c",
  );
  if (!fs.existsSync(base)) throw new Error(`Renderer cache not found at ${base}; build the bridge first.`);
  for (const hash of fs.readdirSync(base)) {
    const jar = path.join(base, hash, "asset-renderer-8c094de29c.jar");
    if (fs.existsSync(jar)) return jar;
  }
  throw new Error(`Renderer jar not found under ${base}.`);
}

function javaTool(name) {
  if (process.env.JAVA_HOME) {
    const candidate = path.join(process.env.JAVA_HOME, "bin", process.platform === "win32" ? `${name}.exe` : name);
    if (fs.existsSync(candidate)) return candidate;
  }
  return name;
}
