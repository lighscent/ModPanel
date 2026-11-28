import path from "node:path";
import { fileURLToPath } from "node:url";

export const PROJECT_ROOT = path.resolve(fileURLToPath(new URL("..", import.meta.url)));
export const CACHE_DIR = path.join(PROJECT_ROOT, "cache");
export const OUTPUT_DIR = path.join(PROJECT_ROOT, "output");
export const JAVA_BRIDGE_DIR = path.join(PROJECT_ROOT, "java-bridge");
export const PLUGIN_ICON_DIR = path.resolve(
  PROJECT_ROOT,
  "..",
  "..",
  "src",
  "main",
  "resources",
  "assets",
  "minecraft",
);
