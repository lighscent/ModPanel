import assert from "node:assert/strict";
import { execFile } from "node:child_process";
import { test } from "node:test";
import { promisify } from "node:util";
import path from "node:path";
import { PROJECT_ROOT } from "../src/paths.js";

const run = promisify(execFile);

test("help lists the main commands", async () => {
  const { stdout } = await run(process.execPath, [path.join(PROJECT_ROOT, "src", "cli.js"), "help"], {
    cwd: PROJECT_ROOT,
  });

  for (const command of ["render", "verify", "sync", "export", "catalog"]) {
    assert.match(stdout, new RegExp(command));
  }
});
