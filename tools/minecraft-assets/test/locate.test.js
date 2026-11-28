import assert from "node:assert/strict";
import { spawnSync } from "node:child_process";
import fs from "node:fs";
import os from "node:os";
import path from "node:path";
import { afterEach, beforeEach, test } from "node:test";
import { locateMinecraft } from "../src/locate.js";

let root;

beforeEach(() => {
  root = fs.mkdtempSync(path.join(os.tmpdir(), "mcassets-locate-"));
});

afterEach(() => {
  fs.rmSync(root, { recursive: true, force: true });
});

function fakeJar(relative, contents = "client-jar") {
  const file = path.join(root, relative);
  fs.mkdirSync(path.dirname(file), { recursive: true });
  fs.writeFileSync(file, contents);
  return file;
}

function realJar(relative, version) {
  const stage = fs.mkdtempSync(path.join(root, "jar-stage-"));
  fs.writeFileSync(path.join(stage, "version.json"), JSON.stringify({ id: version }));
  const file = path.join(root, relative);
  fs.mkdirSync(path.dirname(file), { recursive: true });
  const result = spawnSync("jar", ["cf", file, "version.json"], { cwd: stage, encoding: "utf8" });
  if (result.error || result.status !== 0) throw new Error(result.stderr || "jar command failed");
  return file;
}

const cache = () => path.join(root, "cache");

test("finds and seeds a standard version jar", () => {
  const jar = fakeJar(path.join("versions", "26.3", "26.3.jar"));
  const result = locateMinecraft({ version: "26.3", roots: [root], cacheRoot: cache() });

  assert.equal(result.source, "default");
  assert.equal(result.copied, true);
  assert.equal(fs.readFileSync(result.jarPath, "utf8"), "client-jar");
  assert.match(result.jarPath, /asset-renderer[\\/]vanilla[\\/]26\.3[\\/]client\.jar$/);
  assert.equal(path.dirname(result.jarPath), path.join(cache(), "asset-renderer", "vanilla", "26.3"));
  assert.ok(fs.existsSync(jar));
});

test("accepts client.jar and does not re-copy an identical cache", () => {
  fakeJar(path.join("versions", "26.3", "client.jar"));
  const first = locateMinecraft({ version: "26.3", roots: [root], cacheRoot: cache() });
  const second = locateMinecraft({ version: "26.3", roots: [root], cacheRoot: cache() });

  assert.equal(first.copied, true);
  assert.equal(second.copied, false);
  assert.equal(second.jarPath, first.jarPath);
});

test("rejects a different version", () => {
  fakeJar(path.join("versions", "26.4", "26.4.jar"));
  const result = locateMinecraft({ version: "26.3", roots: [root], cacheRoot: cache() });
  assert.equal(result, null);
});

test("accepts a direct jar path and validates its version", () => {
  const jar = realJar("custom-client.jar", "26.3");
  const result = locateMinecraft({ version: "26.3", minecraftDir: jar, roots: [], cacheRoot: cache() });
  assert.equal(result.source, "direct");
  assert.equal(result.copied, true);
  assert.equal(fs.statSync(result.jarPath).size, fs.statSync(jar).size);
});

test("rejects a direct jar of another version", () => {
  const jar = realJar("wrong-client.jar", "26.4");
  assert.throws(
    () => locateMinecraft({ version: "26.3", minecraftDir: jar, roots: [], cacheRoot: cache() }),
    /26\.4, not 26\.3/,
  );
});

test("an explicit minecraft dir wins over the cache", () => {
  const seeded = path.join(cache(), "asset-renderer", "vanilla", "26.3", "client.jar");
  fs.mkdirSync(path.dirname(seeded), { recursive: true });
  fs.writeFileSync(seeded, "cached");
  const jar = realJar("explicit-client.jar", "26.3");

  const result = locateMinecraft({ version: "26.3", minecraftDir: jar, roots: [], cacheRoot: cache() });
  assert.equal(result.source, "direct");
  assert.equal(fs.readFileSync(result.jarPath).equals(fs.readFileSync(jar)), true);
});

test("returns null when no installation is present", () => {
  const result = locateMinecraft({ version: "26.3", roots: [path.join(root, "nope")], cacheRoot: cache() });
  assert.equal(result, null);
});

test("reuses an already seeded cache jar", () => {
  const seeded = path.join(cache(), "asset-renderer", "vanilla", "26.3", "client.jar");
  fs.mkdirSync(path.dirname(seeded), { recursive: true });
  fs.writeFileSync(seeded, "cached");

  const result = locateMinecraft({ version: "26.3", roots: [], cacheRoot: cache() });
  assert.equal(result.source, "cache");
  assert.equal(result.copied, false);
  assert.equal(result.jarPath, seeded);
});
