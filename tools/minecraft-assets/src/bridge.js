import { spawn, spawnSync } from "node:child_process";
import fs from "node:fs";
import path from "node:path";
import readline from "node:readline";
import { CACHE_DIR, JAVA_BRIDGE_DIR, PROJECT_ROOT } from "./paths.js";

function javaExecutable() {
  if (process.env.JAVA_HOME) {
    const candidate = path.join(process.env.JAVA_HOME, "bin", process.platform === "win32" ? "java.exe" : "java");
    if (fs.existsSync(candidate)) return candidate;
  }
  return "java";
}

export function assertJava() {
  const java = javaExecutable();
  const result = spawnSync(java, ["-version"], { encoding: "utf8" });
  if (result.error) throw new Error(`Java was not found (${java}). Install JDK 21 or newer.`);
  const text = `${result.stderr ?? ""}${result.stdout ?? ""}`;
  const match = text.match(/version "(\d+)(?:\.(\d+))?/);
  if (!match) throw new Error(`Could not read the Java version from: ${text.trim()}`);
  const major = Number(match[1]);
  if (major < 21) throw new Error(`Java ${major} is too old; install JDK 21 or newer.`);
  return java;
}

export function bridgeDistribution() {
  const libDir = path.join(JAVA_BRIDGE_DIR, "build", "install", "minecraft-asset-bridge", "lib");
  const overlay = path.join(JAVA_BRIDGE_DIR, "src", "main", "resources");
  return {
    libDir,
    // The overlay directory must precede the dependency jars so its block_models.json
    // wins over the renderer's bundled copy.
    classpath: [overlay, path.join(libDir, "*")].join(path.delimiter),
    mainClass: "mcassets.Bridge",
  };
}

export function ensureBridge() {
  const java = assertJava();
  const distribution = bridgeDistribution();
  if (fs.existsSync(path.join(distribution.libDir, "minecraft-asset-bridge.jar"))) {
    return { java, ...distribution };
  }

  process.stderr.write("Building the Java bridge (first run only)...\n");
  const windows = process.platform === "win32";
  const gradlew = path.join(JAVA_BRIDGE_DIR, windows ? "gradlew.bat" : "gradlew");
  if (!windows) fs.chmodSync(gradlew, 0o755);

  const build = spawnSync(gradlew, ["--console=plain", "-q", "installDist"], {
    cwd: JAVA_BRIDGE_DIR,
    stdio: "inherit",
  });
  if (build.status !== 0) throw new Error("The Java bridge build failed.");

  if (!fs.existsSync(path.join(distribution.libDir, "minecraft-asset-bridge.jar"))) {
    throw new Error("The Java bridge build completed without producing an installation.");
  }
  return { java, ...distribution };
}

/** Runs a bridge command and returns the JSON lines it printed on stdout. */
export function runBridge(command, payload, { onLine, verbose = false } = {}) {
  const { java, classpath, mainClass } = ensureBridge();
  const requests = path.join(CACHE_DIR, "requests");
  fs.mkdirSync(requests, { recursive: true });
  const requestPath = path.join(requests, `${command}-${process.pid}-${Date.now()}.json`);
  fs.writeFileSync(requestPath, JSON.stringify(payload), "utf8");

  return new Promise((resolve, reject) => {
    const child = spawn(java, ["-cp", classpath, mainClass, command, requestPath], {
      cwd: PROJECT_ROOT,
      windowsHide: true,
    });

    const results = [];
    const errors = [];
    let parseFailed = false;
    const stdout = readline.createInterface({ input: child.stdout, crlfDelay: Infinity });

    stdout.on("line", (line) => {
      if (!line.trim()) return;
      let parsed;
      try {
        parsed = JSON.parse(line);
      } catch {
        parseFailed = true;
        errors.push(`Unexpected bridge output: ${line.slice(0, 300)}`);
        return;
      }
      results.push(parsed);
      onLine?.(parsed);
    });

    child.stderr.on("data", (chunk) => {
      const text = chunk.toString();
      for (const line of text.split(/\r?\n/)) {
        if (!line.trim()) continue;
        errors.push(line);
        if (errors.length > 80) errors.shift();
        if (verbose) process.stderr.write(`${line}\n`);
      }
    });

    child.on("error", (error) => reject(new Error(`Failed to start Java: ${error.message}`)));

    child.on("close", (code) => {
      if (code === 0 && !parseFailed) {
        resolve(results);
      } else {
        const detail = errors.slice(-12).join("\n");
        reject(new Error(`Bridge '${command}' failed with exit code ${code}.\n${detail}`));
      }
    });
  });
}

export function runRender(payload, onResult, options = {}) {
  return runBridge("render", payload, { onLine: onResult, ...options });
}
