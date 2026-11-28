import fs from "node:fs";
import path from "node:path";
import { runBridge } from "./bridge.js";
import { locateMinecraft } from "./locate.js";

function cacheFile(cacheRoot, version) {
  return path.join(cacheRoot, `catalog-${version}.json`);
}

function writeAtomic(file, value) {
  fs.mkdirSync(path.dirname(file), { recursive: true });
  const temporary = `${file}.tmp`;
  fs.writeFileSync(temporary, JSON.stringify(value), "utf8");
  fs.renameSync(temporary, file);
}

export async function loadCatalog({ version, cacheRoot, minecraftDir, refresh = false }) {
  const file = cacheFile(cacheRoot, version);
  if (!refresh && fs.existsSync(file)) {
    return JSON.parse(fs.readFileSync(file, "utf8"));
  }

  const located = locateMinecraft({ version, minecraftDir, cacheRoot });
  if (located) {
    process.stderr.write(`Using the Minecraft ${version} client jar (${located.source}).\n`);
  } else {
    process.stderr.write(
      `No local Minecraft ${version} client jar found; the renderer will download it once.\n`,
    );
  }

  const results = await runBridge("catalog", { version, cacheRoot });
  const catalog = results.at(-1);
  if (!catalog || !Array.isArray(catalog.blocks) || !Array.isArray(catalog.items)) {
    throw new Error("The Java bridge returned an invalid catalog.");
  }
  if (catalog.blocks.length === 0 && catalog.items.length === 0) {
    throw new Error("The catalog is empty; check the Minecraft version and client jar.");
  }

  writeAtomic(file, catalog);
  return catalog;
}
