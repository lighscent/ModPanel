import path from "node:path";
import { pathToFileURL } from "node:url";
import { parseArgs } from "node:util";
import { CACHE_DIR, OUTPUT_DIR } from "./paths.js";
import { loadCatalog } from "./catalog.js";
import { renderCommand } from "./render.js";
import { verifyCommand } from "./verify.js";
import { syncCommand } from "./sync.js";
import { PLUGIN_ICON_DIR } from "./paths.js";

const HELP = `Minecraft 26.3 asset renderer

Usage:
  yarn render [options]            Render the base catalog and verified variants
  yarn render:blocks               Render blocks only
  yarn render:items                Render items only
  yarn render:variants             Render verified variants only
  yarn verify [options]            Validate the export
  yarn sync [options]              Back up and replace the plugin icon set
  yarn export [options]            Render, verify, then sync
  yarn catalog [options]           Build and print the asset catalog

Options:
  --version <version>              Minecraft version (default: 26.3)
  --minecraft-dir <path>           Minecraft root or a client jar
  --size <px>                      Image size (default: 1024)
  --workers <n>                    Render workers (default: 4)
  --category <name>                blocks | items | variants | all
  --item <id>                      Render one registry id
  --variants                       Include variants for --item
  --resume                         Retry incomplete/failed renders
  --force                          Re-render existing files
  --retry-skipped                  Re-attempt manifest-skipped ids
  --limit <n>                      Limit the number of jobs
  --strict                         Exit non-zero when a render fails
  --verbose                        Show bridge/renderer logs
  --out <dir>                      Output directory (default: ./output)
  --cache <dir>                    Cache directory (default: ./cache)
  --dry-run                        Report what sync would do
  --keep-legacy                    Sync in place without the clean backup move
  --allow-failures                 Let sync continue with failed base renders
  --allow-partial                  Let sync copy a partial export
  --refresh                        Rebuild the catalog cache
  --help                           Show this help

The Java bridge is built automatically on first use.
`;

const OPTIONS = {
  version: { type: "string" },
  "minecraft-dir": { type: "string" },
  size: { type: "string" },
  workers: { type: "string" },
  category: { type: "string" },
  item: { type: "string" },
  variants: { type: "boolean" },
  resume: { type: "boolean" },
  force: { type: "boolean" },
  "retry-skipped": { type: "boolean" },
  limit: { type: "string" },
  strict: { type: "boolean" },
  verbose: { type: "boolean" },
  out: { type: "string" },
  cache: { type: "string" },
  "dry-run": { type: "boolean" },
  "keep-legacy": { type: "boolean" },
  "allow-failures": { type: "boolean" },
  "allow-partial": { type: "boolean" },
  refresh: { type: "boolean" },
  help: { type: "boolean" },
};

function renderOptions(values) {
  return {
    version: values.version ?? "26.3",
    minecraftDir: values["minecraft-dir"],
    cacheRoot: values.cache ? path.resolve(values.cache) : CACHE_DIR,
    outputDir: values.out ? path.resolve(values.out) : OUTPUT_DIR,
    size: values.size,
    workers: values.workers,
    category: values.category,
    item: values.item,
    variants: Boolean(values.variants),
    force: Boolean(values.force),
    retrySkipped: Boolean(values["retry-skipped"]),
    limit: values.limit == null ? undefined : Number(values.limit),
    strict: Boolean(values.strict),
    verbose: Boolean(values.verbose),
    refresh: Boolean(values.refresh),
  };
}

export async function main(argv = process.argv.slice(2)) {
  const command = argv[0] && !argv[0].startsWith("-") ? argv[0] : "help";
  const args = command === "help" ? argv : argv.slice(1);
  const { values } = parseArgs({ args, options: OPTIONS, allowPositionals: true });

  if (command === "help" || values.help || argv.length === 0) {
    process.stdout.write(HELP);
    return 0;
  }

  switch (command) {
    case "catalog": {
      const catalog = await loadCatalog({
        version: values.version ?? "26.3",
        cacheRoot: values.cache ? path.resolve(values.cache) : CACHE_DIR,
        minecraftDir: values["minecraft-dir"],
        refresh: Boolean(values.refresh),
      });
      process.stdout.write(`${JSON.stringify(catalog, null, 2)}\n`);
      return 0;
    }
    case "render":
      return renderCommand(renderOptions(values));
    case "verify":
      return verifyCommand({ outputDir: values.out ? path.resolve(values.out) : OUTPUT_DIR });
    case "sync":
      return syncCommand({
        outputDir: values.out ? path.resolve(values.out) : OUTPUT_DIR,
        pluginDir: PLUGIN_ICON_DIR,
        cacheDir: values.cache ? path.resolve(values.cache) : CACHE_DIR,
        dryRun: Boolean(values["dry-run"]),
        keepLegacy: Boolean(values["keep-legacy"]),
        allowFailures: Boolean(values["allow-failures"]),
        allowPartial: Boolean(values["allow-partial"]),
      });
    case "export": {
      const rendered = await renderCommand(renderOptions(values));
      if (rendered !== 0) return rendered;
      const verified = verifyCommand({ outputDir: values.out ? path.resolve(values.out) : OUTPUT_DIR });
      if (verified !== 0) return verified;
      return syncCommand({
        outputDir: values.out ? path.resolve(values.out) : OUTPUT_DIR,
        pluginDir: PLUGIN_ICON_DIR,
        cacheDir: values.cache ? path.resolve(values.cache) : CACHE_DIR,
        dryRun: Boolean(values["dry-run"]),
        keepLegacy: Boolean(values["keep-legacy"]),
        allowFailures: Boolean(values["allow-failures"]),
        allowPartial: Boolean(values["allow-partial"]),
      });
    }
    default:
      process.stderr.write(`Unknown command: ${command}\n\n${HELP}`);
      return 2;
  }
}

if (pathToFileURL(process.argv[1] ?? "").href === import.meta.url) {
  main().then(
    (code) => {
      process.exitCode = code;
    },
    (error) => {
      process.stderr.write(`${error.message}\n`);
      process.exitCode = 1;
    },
  );
}
