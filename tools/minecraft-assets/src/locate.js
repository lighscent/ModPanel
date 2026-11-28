import { spawnSync } from "node:child_process";
import fs from "node:fs";
import os from "node:os";
import path from "node:path";

/** Standard launcher roots plus common third-party launchers on Windows. */
export function defaultRoots() {
  const appData = process.env.APPDATA;
  if (!appData) return [];

  const roots = [path.join(appData, ".minecraft")];
  for (const launcher of ["PrismLauncher", "MultiMC"]) {
    const base = path.join(appData, launcher, "instances");
    if (!fs.existsSync(base)) continue;
    for (const entry of fs.readdirSync(base, { withFileTypes: true })) {
      if (entry.isDirectory()) roots.push(path.join(base, entry.name, "minecraft"));
    }
  }
  return roots;
}

function jarCandidates(root, version) {
  return [
    path.join(root, "versions", version, `${version}.jar`),
    path.join(root, "versions", version, "client.jar"),
  ];
}

function copyToCache(source, version, cacheRoot) {
  const target = path.join(cacheRoot, "asset-renderer", "vanilla", version, "client.jar");
  fs.mkdirSync(path.dirname(target), { recursive: true });

  const sourceSize = fs.statSync(source).size;
  const cached = fs.existsSync(target) && fs.statSync(target).size === sourceSize;
  if (!cached) fs.copyFileSync(source, target);

  return { jarPath: target, copied: !cached };
}

/**
 * Finds the client jar for a version and seeds the renderer cache.
 * Returns null when no installation has the jar; the bridge can then download it.
 */
function jarVersion(jarPath) {
  const temp = fs.mkdtempSync(path.join(os.tmpdir(), "mcassets-jar-"));
  try {
    const jar = process.env.JAVA_HOME
      ? path.join(process.env.JAVA_HOME, "bin", process.platform === "win32" ? "jar.exe" : "jar")
      : "jar";
    const result = spawnSync(jar, ["xf", path.resolve(jarPath), "version.json"], { cwd: temp, encoding: "utf8" });
    if (result.error || result.status !== 0) return null;
    const versionFile = path.join(temp, "version.json");
    if (!fs.existsSync(versionFile)) return null;
    return JSON.parse(fs.readFileSync(versionFile, "utf8")).id ?? null;
  } catch {
    return null;
  } finally {
    fs.rmSync(temp, { recursive: true, force: true });
  }
}

function copyDirectJar(jarPath, version, cacheRoot) {
  const actual = jarVersion(jarPath);
  if (actual == null) {
    throw new Error(`Could not read version.json from ${jarPath}; is it a Minecraft client jar?`);
  }
  if (actual !== version) {
    throw new Error(`The client jar at ${jarPath} is ${actual}, not ${version}.`);
  }
  return { source: "direct", ...copyToCache(jarPath, version, cacheRoot) };
}

export function locateMinecraft({ version, minecraftDir, cacheRoot, roots = defaultRoots() }) {
  if (minecraftDir && fs.existsSync(minecraftDir)) {
    if (fs.statSync(minecraftDir).isFile()) {
      return copyDirectJar(minecraftDir, version, cacheRoot);
    }
    for (const candidate of jarCandidates(minecraftDir, version)) {
      if (fs.existsSync(candidate) && fs.statSync(candidate).isFile()) {
        return { source: "minecraftDir", ...copyToCache(candidate, version, cacheRoot) };
      }
    }
  }

  const cachedJar = path.join(cacheRoot, "asset-renderer", "vanilla", version, "client.jar");
  if (fs.existsSync(cachedJar) && fs.statSync(cachedJar).isFile()) {
    return { source: "cache", jarPath: cachedJar, copied: false };
  }

  for (const root of roots) {
    for (const candidate of jarCandidates(root, version)) {
      if (!fs.existsSync(candidate) || !fs.statSync(candidate).isFile()) continue;
      return { source: "default", ...copyToCache(candidate, version, cacheRoot) };
    }
  }

  return null;
}
