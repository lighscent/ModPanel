# Minecraft 26.3 Asset Renderer Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Export every Minecraft Java 26.3 vanilla block and item as an individual transparent PNG in the vanilla inventory pose, then replace the ModPanel plugin's `/items` icon set.

**Architecture:** A Node 24/Yarn CLI owns discovery, catalog, variants, resume, progress, metadata, verification and plugin sync. A small Java 21 bridge (Gradle `installDist`) calls the pinned `minecraft-library/asset-renderer` API in one JVM and writes PNGs plus JSONL results. A generated data overlay removes the renderer's stale 26.3 sign block-entity rows so signs use their new flat item sprites.

**Tech Stack:** Node.js 24 (ESM, `node:test`, `util.parseArgs`), Yarn 1.22, Java 21+ (tested 25), Gradle 9.4.1 wrapper, JitPack `com.github.minecraft-library:asset-renderer:8c094de29c`, no npm runtime dependencies.

**Spec:** `tools/minecraft-assets/DESIGN.md`

## Global Constraints

- Minecraft Java 26.3 only for the shipped run; `--version` supports other 26.1+ versions.
- Renderer dependency is pinned to JitPack commit `8c094de29c`; never swap to an unpinned snapshot.
- Output is 1024×1024, transparent, one icon per file, default `./output` under `tools/minecraft-assets/`.
- Base catalog is every `assets/minecraft/blockstates/*.json` block id plus every
  `assets/minecraft/items/*.json` item id that is not also a block id: 1,815 ids.
- Verified variants only: 33 effects × 3 potion forms, 33 tipped arrows, 16 dyes × 4 leather pieces, 8 bow/crossbow states, 16 firework colors = 220. No banner-pattern, armor-trim, clock/compass or custom-model variants.
- Water/lava use `FluidRenderer`; end portal/gateway use `PortalRenderer`; everything else uses `ItemRenderer` type `GUI_ICON`.
- Never ship checkerboards: missing-texture/model renders are status `failed`/`skipped` and must not leave a final PNG.
- The plugin sync is explicit (`yarn sync`), backs up the old folder before a clean replacement, and copies base icons only.
- Commits are omitted in this repo: `AGENTS.md` forbids `git commit` unless explicitly requested. Use the listed checks as checkpoints.
- No PM2, no web server, no extra services.

## Review Focus

- **Minecraft jar absent or wrong version** — must locate a real 26.3 jar or download it once, never render the wrong version's assets. Test: `locateMinecraft` with a fake root and a mismatched version.
- **Interrupted render** — a killed process must not leave a partial PNG that resume treats as complete. Test: temp+rename writer and resume filtering with a truncated file.
- **Plugin sync data loss** — `yarn sync` must never delete the live folder without a restorable backup. Test: clean replace and `--keep-legacy` in temp trees.
- **Variant filename collisions** — 220 variants must not overwrite each other or a base icon. Test: unique file set + manifest uniqueness.
- **26.3 sign gap** — signs must not render checkerboards after the overlay. Test: render `oak_sign`, `oak_hanging_sign`, `oak_wall_sign` with zero substitutions.
- **Block/item classification** — block items must land in `blocks/`, non-block items in `items/`, with no duplicate ids across the two. Test: fixture catalog and real catalog counts.
- **Large-run memory/time** — 1024px × ~2,035 jobs must stream results and write incrementally, not hold every image. Test: limit run + manifest update after each result.

---

## File Structure

```
tools/minecraft-assets/
├── package.json
├── yarn.lock
├── README.md
├── DESIGN.md
├── PLAN.md
├── .gitignore
├── src/
│   ├── cli.js          command parsing, dispatch, exit codes
│   ├── paths.js        project/cache/output/plugin path resolution
│   ├── locate.js       Minecraft roots, version jar discovery, cache seed
│   ├── bridge.js       Java check, auto-build, spawn, JSONL parse
│   ├── catalog.js      bridge catalog -> cached catalog object
│   ├── variants.js     verified variant jobs from catalog effects/dyes
│   ├── jobs.js         base job construction, category/item/resume filtering
│   ├── render.js       run jobs, progress, merge manifest/failed/summary
│   ├── manifest.js     atomic JSON writes, entry/summary/failed builders
│   ├── png.js          PNG signature/IHDR parsing
│   ├── verify.js       export validation
│   ├── sync.js         backup + plugin icon replacement
│   └── progress.js     TTY/non-TTY progress lines
├── scripts/
│   └── update-compat.js  regenerate sign overlay from the renderer JAR
├── java-bridge/
│   ├── settings.gradle.kts
│   ├── build.gradle.kts
│   ├── gradle/wrapper/...
│   ├── gradlew, gradlew.bat
│   └── src/main/
│       ├── java/mcassets/{Bridge,Catalog,Render,Jobs}.java
│       └── resources/lib/minecraft/renderer/block_models.json
├── test/*.test.js
├── cache/              ignored: client jar, catalog, legacy icon backups
└── output/             ignored: blocks/, items/, manifest.json, failed.json, summary.json
```

### Shared interfaces

- `locateMinecraft({ version, minecraftDir, cacheRoot }) -> { jarPath, source, copied } | null`
- `ensureBridge({ verbose }) -> { java, classpath, mainClass }`
- `runCatalog(payload) -> Promise<Catalog>`
- `runRender(payload, onResult) -> Promise<void>`
- `Catalog = { minecraftVersion, jar, blocks: Entry[], items: Entry[], effects: Effect[], dyes: Dye[] }`
- `Entry = { id, name, model, hasItem? }`; `Effect = { id, name }`; `Dye = { id, name, argb }`
- `Job = { id, renderId, kind: "block"|"item", variant, variantId, file, displayName, model, potionEffect?, leatherColor?, fireworkColor?, fluid?, portal? }`
- `Result = { type:"result", id, variantId, file, status:"rendered"|"rendered_with_warnings"|"failed"|"skipped", width, height, nonTransparentPixels, substitutions, durationMs, error? }`
- `Manifest = { version:1, minecraftVersion, imageSize, generatedAt, entries: ManifestEntry[] }`
- `ManifestEntry = { id, displayName, kind, file, status, model, variant, variantId, width, height, substitutions, error? }`

---

### Task 1: Scaffold, Yarn, Gradle bridge skeleton

**Files:**
- Create: `package.json`, `.gitignore`, `src/cli.js`, `src/paths.js`, `test/cli.test.js`
- Create: `java-bridge/settings.gradle.kts`, `build.gradle.kts`, wrapper files, `src/main/java/mcassets/Bridge.java`

**Interfaces:**
- Produces: `main()` CLI with `help`, `render`, `verify`, `sync`, `export`, `catalog` commands; `Bridge` answering `--ping` with `{"ok":true}`.
- Consumes: Node 24, Yarn, Java 21+.

- [ ] **Step 1: Ensure Yarn is available**

Run: `npm install -g yarn@1.22.22`, then `yarn --version`.
Expected: `1.22.22`. (If global install is blocked, use `npx yarn@1.22.22` for setup and document it.)

- [ ] **Step 2: Create `package.json` and `.gitignore`**

`package.json`: name `minecraft-assets`, private, `"type":"module"`, `"packageManager":"yarn@1.22.22"`, engines node >=20 and java >=21, scripts `render`, `render:blocks`, `render:items`, `render:variants`, `render:item`, `verify`, `sync`, `export`, `catalog`, `test` (`node --test`). No dependencies.

`.gitignore`: `node_modules/`, `cache/`, `output/`, `java-bridge/build/`, `java-bridge/.gradle/`, `*.log`.

- [ ] **Step 3: Write the failing CLI test**

`test/cli.test.js` spawns `node src/cli.js help` and asserts exit 0 and output contains `render`, `verify`, `sync`, `export`.

- [ ] **Step 4: Run it to verify it fails**

Run: `node --test test/cli.test.js`
Expected: FAIL because `src/cli.js` does not exist.

- [ ] **Step 5: Implement `src/paths.js` and `src/cli.js` skeleton**

`paths.js` resolves `PROJECT_ROOT` from `import.meta.url`, `CACHE_DIR`, `OUTPUT_DIR`, `PLUGIN_ICON_DIR = <repo>/src/main/resources/assets/minecraft`. `cli.js` parses `command` + flags with `util.parseArgs`, prints help, and throws `not implemented` for render/verify/sync/export/catalog for now.

- [ ] **Step 6: Add the Gradle bridge project**

Copy the Gradle 9.4.1 wrapper from the renderer repo (`gradlew`, `gradlew.bat`, `gradle/wrapper/`). `build.gradle.kts`: `application`, repositories `mavenCentral()` + `https://jitpack.io`, dependency `implementation("com.github.minecraft-library:asset-renderer:8c094de29c")`, `options.release = 21`, main class `mcassets.Bridge`. `Bridge.java` handles `--ping` and prints `{"ok":true}` to stdout.

- [ ] **Step 7: Build and verify the ping**

Run: `cd java-bridge && ./gradlew.bat installDist` (or `./gradlew`).
Run: `java -cp "java-bridge/build/install/minecraft-asset-bridge/lib/*" mcassets.Bridge --ping`.
Expected: JSON `{"ok":true}`.

- [ ] **Step 8: Run the CLI test**

Run: `node --test test/cli.test.js`
Expected: PASS.

- [ ] **Step 9: Checkpoint**

Run: `yarn install` (creates `yarn.lock`) and `git status --short` (confirm only intended new files; no commit).

---

### Task 2: Minecraft installation locator

**Files:**
- Create: `src/locate.js`, `test/locate.test.js`

**Interfaces:**
- Produces: `locateMinecraft({version, minecraftDir, cacheRoot}) -> {jarPath, source, copied} | null`.
- Consumes: `paths.js`.

- [ ] **Step 1: Write failing tests with temp roots**

Test cases:
- `<root>/versions/26.3/26.3.jar` is found and copied to `<cache>/asset-renderer/vanilla/26.3/client.jar`.
- `<root>/versions/26.3/client.jar` is accepted.
- A `26.4` jar is rejected for `26.3`.
- `minecraftDir` pointing directly at a jar is accepted.
- Missing root returns `null`.
Use a temp dir and a dummy 1-byte jar; assert `source`, `copied`, and cached path.

- [ ] **Step 2: Run tests to verify failure**

Run: `node --test test/locate.test.js`
Expected: FAIL (module missing).

- [ ] **Step 3: Implement `locate.js`**

Roots in order: explicit `minecraftDir`, `%APPDATA%\.minecraft`, `%APPDATA%\PrismLauncher\instances\*\minecraft`, `%APPDATA%\MultiMC\instances\*\minecraft`. Check `<root>/versions/<version>/<version>.jar` then `client.jar`. If `minecraftDir` is a `.jar`, use it. Copy to cache when the cached file is absent or size differs; create dirs; return `copied:true`. Never treat a `versions/26.4` jar as 26.3.

- [ ] **Step 4: Run tests to verify pass**

Run: `node --test test/locate.test.js`
Expected: PASS.

- [ ] **Step 5: Checkpoint**

Run: `node --test` (all current tests).

---

### Task 3: Java catalog command + Node catalog cache

**Files:**
- Create: `java-bridge/src/main/java/mcassets/{Catalog,Jobs}.java`
- Modify: `java-bridge/src/main/java/mcassets/Bridge.java`
- Create: `src/catalog.js`, `src/bridge.js`, `test/catalog.test.js` (integration)

**Interfaces:**
- Produces: `runCatalog(payload) -> Catalog`; `loadCatalog({version, cacheRoot, minecraftDir, refresh}) -> Catalog`.
- Consumes: Task 1 bridge, Task 2 locator.

- [ ] **Step 1: Write the failing catalog test**

`test/catalog.test.js` (skipped unless `RUN_INTEGRATION=1`): call `loadCatalog({version:"26.3", cacheRoot: temp, ...})`, assert:
- `blocks.length === 1288`, `items.length === 527`, `effects.length === 33`, `dyes.length === 16`.
- `blocks` includes `minecraft:stone` with `hasItem:true` and a `model` starting `minecraft:block/`.
- `items` includes `minecraft:diamond_sword` with `model: "minecraft:item/diamond_sword"`.
- No id appears in both arrays.
- Display names: `minecraft:grass_block` -> `Grass Block`, `minecraft:oak_sign` -> `Oak Sign`.

- [ ] **Step 2: Run it to verify failure**

Run: `$env:RUN_INTEGRATION=1; node --test test/catalog.test.js`
Expected: FAIL (bridge command missing).

- [ ] **Step 3: Implement `Bridge` request protocol**

Bridge reads `command` + request JSON path, redirects `System.out` to `System.err`, saves a `PrintStream protocol`. `catalog`: load `ClientOptions` with cache root/version, `ClientAcquisition.acquire`, then `downloadJarToCache`; read zip entries and `en_us.json`; output one JSON object to protocol.

- [ ] **Step 4: Implement `Catalog.java`**

- Block ids from `assets/minecraft/blockstates/*.json`; item ids from `assets/minecraft/items/*.json`.
- Non-block items = item ids minus block ids.
- Names: `block.minecraft.<name>` for blocks, `item.minecraft.<name>` fallback `block.minecraft.<name>`, final `prettify` (split `_`, title case).
- Model: item JSON `model` string, `minecraft:model` child `model`, `minecraft:special` child `base`; blockstate `variants` first `model`, or first multipart `apply.model`.
- Effects: parse classpath `/lib/minecraft/renderer/potion_colors.json`, sort ids, names from `effect.minecraft.<name>`.
- Dyes: `DyeColor.Vanilla.values()` -> `{id:"minecraft:"+name.toLowerCase(), name, argb}`.
- Sort blocks/items by id.

- [ ] **Step 5: Implement `src/bridge.js` + `src/catalog.js`**

`bridge.js`: `ensureJava` (JAVA_HOME or PATH, parse major >=21), `ensureBridge` (auto `installDist` if lib dir missing), `runBridge(command, request, {onLine, verbose})` writes the request to `cache/requests/`, spawns Java with `-cp <lib/*> mcassets.Bridge <command> <request>`, parses stdout lines. `catalog.js`: locate/copy jar, run catalog, cache to `cache/catalog-<version>.json` keyed by jar size + version; `refresh` bypasses.

- [ ] **Step 6: Run integration test**

Run: `$env:RUN_INTEGRATION=1; node --test test/catalog.test.js`
Expected: PASS with the counts above.

- [ ] **Step 7: Checkpoint**

Run: `node src/cli.js catalog --version 26.3` and inspect `cache/catalog-26.3.json`.

---

### Task 4: Java render command, sign overlay, concurrency

**Files:**
- Create: `java-bridge/src/main/java/mcassets/Render.java`
- Create: `java-bridge/src/main/resources/lib/minecraft/renderer/block_models.json`
- Create: `scripts/update-compat.js`
- Modify: `Bridge.java`, `Jobs.java`
- Create: `test/render.integration.test.js` (skipped unless `RUN_INTEGRATION=1`)

**Interfaces:**
- Produces: `runRender(payload, onResult)`; result fields from Shared Interfaces.
- Consumes: Task 3 context load.

- [ ] **Step 1: Generate the sign overlay**

`scripts/update-compat.js` resolves the renderer JAR from Gradle cache (or accepts `--jar`), reads `lib/minecraft/renderer/block_models.json`, removes every block row whose `texture` matches `entity/signs/`, drops empty model entries, and writes the bridge resource. Run it once; assert the result has no `entity/signs` string and 13 model groups.

- [ ] **Step 2: Write the failing render test**

`test/render.integration.test.js` renders at size 256:
- `minecraft:grass_block` -> rendered, 256, alpha, no substitutions.
- `minecraft:diamond_sword` -> rendered.
- `minecraft:chest` -> rendered, no substitutions.
- `minecraft:oak_sign` + `minecraft:oak_hanging_sign` -> rendered, zero substitutions (overlay works).
- `minecraft:potion` + `potionEffect: "minecraft:strength"` -> rendered, no substitutions.
- `minecraft:water` kind `fluid` -> rendered.
- `minecraft:end_portal` kind `portal` -> rendered.
- `minecraft:air` -> skipped, no file.
- `minecraft:fire` -> skipped, no file.
- `minecraft:redstone_wire` -> skipped, no file.
- `minecraft:not_a_real_item` -> failed, no file, error non-empty.
- 20-job batch with `workers: 4` -> all results, no exceptions; assert distinct file sizes/hashes for 5 known-distinct ids.

- [ ] **Step 3: Run it to verify failure**

Run: `$env:RUN_INTEGRATION=1; node --test test/render.integration.test.js`
Expected: FAIL (render command missing).

- [ ] **Step 4: Implement `Render.java`**

Load context once. Fixed thread pool `workers` (default 1; test 4). Per job:
- `auto`: `ItemOptions.builder().itemId(renderId).type(GUI_ICON).animateGlint(false).output(size)`; add `ItemContext.builder().itemId(renderId).potionEffect(...)`; add `DecorationOptions.leatherColor/fireworkColor`.
- `fluid`: `FluidOptions` `Fluid.valueOf`, `Type.ISOMETRIC_3D`, output.
- `portal`: `PortalOptions` `Portal.valueOf`, `Type.ISOMETRIC_3D`, `frameCount(1)`, output.
- Blank/alpha scan via `ImageFactory.toImage`. If `nonTransparentPixels == 0` -> skipped.
- Substitutions -> `rendered_with_warnings`; missing TEXTURE/SUBJECT/LEAF_MODEL must not be written as a final PNG: mark `failed` with the substitution list and delete the temp. (This implements the no-checkerboard constraint.)
- Write `<file>.tmp` then `Files.move(..., ATOMIC_MOVE/REPLACE_EXISTING)`.
- Emit one JSON line per result; catch `Throwable` per job.

- [ ] **Step 5: Implement `runRender` in `bridge.js`**

Write request to disk, spawn, call `onResult` per line, reject on non-zero exit with stderr tail. Add `cleanTmp` to remove stale `*.tmp` under output before a run.

- [ ] **Step 6: Run integration test**

Run: `$env:RUN_INTEGRATION=1; node --test test/render.integration.test.js`
Expected: PASS. If concurrency produces artifacts/errors, default workers to 1 and record the limitation in README.

- [ ] **Step 7: Checkpoint**

Run: `yarn catalog` then `node src/cli.js render --item minecraft:oak_sign --size 256` (after Task 6 CLI wiring; until then use the test harness).

---

### Task 5: Base jobs, variants, selection

**Files:**
- Create: `src/variants.js`, `src/jobs.js`, `test/jobs.test.js`, `test/variants.test.js`

**Interfaces:**
- Produces: `buildBaseJobs(catalog) -> Job[]`, `buildVariantJobs(catalog) -> Job[]`, `planJobs({catalog, category, item, variants, size, force, retrySkipped, limit, manifest, outputDir}) -> Job[]`.
- Consumes: Task 3 catalog.

- [ ] **Step 1: Write failing tests with a fixture catalog**

Fixture: 4 blocks (stone, water, lava, end_portal), 3 items (diamond_sword, potion, tipped_arrow), 2 effects, 2 dyes.
- Base blocks -> `blocks/*.png`, kind block; water/lava kind fluid; portal kind portal.
- Base items -> `items/*.png`, kind item.
- No duplicate files; no id in both base arrays.
- Variants count formula: `forms*effects + effects + pieces*dyes + dyes + 8`.
- Variant files unique and no collision with base files.
- `--category blocks/items/variants/all` filters correctly.
- `--item minecraft:potion` returns the base potion; `--variants` adds potion variants.
- `--limit` truncates after sorting.
- Existing valid PNG of the requested size is skipped unless `force`; a 0-byte/truncated PNG is not skipped; manifest `skipped` is skipped unless `retrySkipped`.

- [ ] **Step 2: Run tests to verify failure**

Run: `node --test test/jobs.test.js test/variants.test.js`
Expected: FAIL (modules missing).

- [ ] **Step 3: Implement `variants.js`**

Effects from catalog. Jobs:
- `potion`, `splash_potion`, `lingering_potion` × effects -> `items/<form>_<effect>.png`, `potionEffect`, display `<Base> of <Effect>`.
- `tipped_arrow` × effects -> `items/tipped_arrow_<effect>.png`.
- leather helmet/chestplate/leggings/boots × dyes -> `items/<piece>_<dye>.png`, `leatherColor: argb`.
- `firework_star` × dyes -> `items/firework_star_<dye>.png`, `fireworkColor: argb`.
- bow states: `bow_pulling_0..2`, `crossbow_pulling_0..2`, `crossbow_arrow`, `crossbow_firework` -> file `items/<state>.png`, `id` = base item (`minecraft:bow`/`minecraft:crossbow`), `renderId` = synthetic id, `variant` = state suffix.
- `variantId` = `<id>#<variant>`.

- [ ] **Step 4: Implement `jobs.js`**

Build base jobs; special water/lava/end portal/gateway kinds. Plan filters and resume. Use `png.js` (Task 7) or `fs.stat` + header check; if `png.js` not yet present, use exact size > 0 and amend in Task 7. Prefer implementing `png.js` here since it is tiny.

- [ ] **Step 5: Run tests to verify pass**

Run: `node --test test/jobs.test.js test/variants.test.js`
Expected: PASS.

- [ ] **Step 6: Checkpoint**

Run real catalog + print counts: `node -e "..."` -> 1,815 base, 220 variants, 2,035 total, no duplicate files.

---

### Task 6: Render orchestration, manifest, progress, resume

**Files:**
- Create: `src/render.js`, `src/manifest.js`, `src/progress.js`, `test/manifest.test.js`, `test/render.test.js`
- Modify: `src/cli.js`

**Interfaces:**
- Produces: `renderCommand(options)`; `entryFor(job, result)`, `mergeManifest(existing, entries)`, `buildSummary(manifest)`, `writeManifest`, `writeFailed`, `writeSummary`.
- Consumes: Tasks 4–5.

- [ ] **Step 1: Write failing manifest tests**

- `entryFor` maps status/fields exactly.
- `mergeManifest` updates by `file` and preserves unrelated entries.
- `buildSummary` counts blocks/items/variants/rendered/warnings/failed/skipped and totals.
- `writeFailed` contains only failed entries with error.
- Atomic write: temp file is renamed; no `.tmp` left.
- Resume: a 0-byte PNG is re-rendered; a valid 1024 PNG is skipped; a manifest `skipped` entry is skipped unless `retrySkipped`.

- [ ] **Step 2: Write failing orchestration test**

Inject a fake `runRender` that yields 3 results (rendered, warning, skipped) into a temp output dir; assert manifest/summary/failed written and progress callback called 3 times.

- [ ] **Step 3: Run tests to verify failure**

Run: `node --test test/manifest.test.js test/render.test.js`
Expected: FAIL.

- [ ] **Step 4: Implement `manifest.js` and `progress.js`**

Atomic JSON writer (`<file>.tmp` -> rename). Manifest merge by `file`, sorted entries. Summary fields: `minecraftVersion`, `imageSize`, `total`, `blocks`, `items`, `variants`, `rendered`, `renderedWithWarnings`, `failed`, `skipped`, `durationMs`, `generatedAt`. Progress: TTY carriage-return line with completed/total, percent, current file, counts, ETA; non-TTY line every 25 results.

- [ ] **Step 5: Implement `render.js` + CLI wiring**

`renderCommand`: load catalog, plan jobs, if none print "nothing to do"; else `runRender` with `onResult`, update in-memory manifest, write manifest/failed every 10 results and at end, print summary, exit 1 if `--strict` and failures. `cli.js` passes `--size`, `--workers`, `--category`, `--item`, `--force`, `--resume`, `--retry-skipped`, `--limit`, `--strict`, `--verbose`, `--out`, `--cache`.

- [ ] **Step 6: Run tests**

Run: `node --test test/manifest.test.js test/render.test.js`
Expected: PASS.

- [ ] **Step 7: Integration smoke**

Run: `node src/cli.js render --limit 20 --size 256`.
Expected: 20 results, manifest/summary written, at least one block and one item; re-run skips the 20.

---

### Task 7: Export verification

**Files:**
- Create: `src/png.js`, `src/verify.js`, `test/png.test.js`, `test/verify.test.js`
- Modify: `src/cli.js`

**Interfaces:**
- Produces: `readPngHeader(buffer) -> {width,height,colorType}`; `verifyExport({outputDir, manifest, summary}) -> {errors, warnings, counts}`.
- Consumes: Task 6 manifest.

- [ ] **Step 1: Write failing PNG tests**

A valid 1024 PNG -> width/height/colorType 6; a truncated file throws; a non-PNG throws.

- [ ] **Step 2: Write failing verify tests**

- PASS fixture: manifest entry + matching PNG.
- FAIL: missing file, wrong dimensions, missing manifest entry, orphan PNG, summary count mismatch.

- [ ] **Step 3: Run tests to verify failure**

Run: `node --test test/png.test.js test/verify.test.js`
Expected: FAIL.

- [ ] **Step 4: Implement `png.js` and `verify.js`**

Read signature and IHDR (bytes 16–23 big-endian, color type byte 25). Verify every rendered/warning entry: file exists, dimensions == `imageSize`, colorType 4 or 6, `nonTransparentPixels > 0`. Orphan scan under `blocks/` and `items/`. Compare summary counts. Return errors; CLI prints them and exits 1.

- [ ] **Step 5: Run tests**

Run: `node --test test/png.test.js test/verify.test.js`
Expected: PASS.

- [ ] **Step 6: Checkpoint**

Run: `node src/cli.js verify` on the 20-icon smoke export.

---

### Task 8: Plugin sync with backup

**Files:**
- Create: `src/sync.js`, `test/sync.test.js`
- Modify: `src/cli.js`, `package.json`

**Interfaces:**
- Produces: `syncPlugin({outputDir, pluginDir, cacheDir, dryRun, keepLegacy}) -> {backupPath, copied, removed, collisions, bytes}`.
- Consumes: manifest.

- [ ] **Step 1: Write failing sync tests in temp trees**

- Dry run changes nothing and reports 3 base icons.
- Clean replace moves old folder to `cache/legacy-icons/<timestamp>/`, creates a new folder with 3 base icons, leaves manifest untouched.
- `keepLegacy` copies into the existing folder and leaves old files.
- A base-name collision throws before touching the target.
- Variant entries are not copied.

- [ ] **Step 2: Run tests to verify failure**

Run: `node --test test/sync.test.js`
Expected: FAIL.

- [ ] **Step 3: Implement `sync.js`**

Read manifest; select `variant == null`, status rendered/warnings; destination `<pluginDir>/<name>.png`; assert unique. Verify source dimensions with `png.js`. Dry run prints backup path/count. Clean: `renameSync(pluginDir, backupPath)` (create parent), `mkdirSync(pluginDir)`, copy files; write `cache/legacy-icons/<timestamp>.json` metadata. On any copy error, attempt restore. `keepLegacy`: copy over existing. Report bytes.

- [ ] **Step 4: Run tests**

Run: `node --test test/sync.test.js`
Expected: PASS.

- [ ] **Step 5: CLI wiring**

`yarn sync`, `--dry-run`, `--keep-legacy`; `yarn export` = render -> verify -> sync. `yarn sync` refuses if output has failures unless `--allow-failures`.

---

### Task 9: Documentation and compatibility generator

**Files:**
- Create: `README.md`, `scripts/update-compat.js`
- Modify: `package.json` scripts (`compat`)

**Interfaces:**
- Produces: install/run/resume/sync/version-add documentation.
- Consumes: all prior tasks.

- [ ] **Step 1: Write README**

Sections: requirements (Node 20+, Yarn 1.22, JDK 21+, Windows), install (`yarn install`), automatic Minecraft location (`%APPDATA%\.minecraft`, Prism/MultiMC, `--minecraft-dir`, Piston fallback), how rendering works (`GUI_ICON`, fluids/portals, 1024, sign overlay), commands, output schema, variants list, resume, plugin sync + backup/rollback, adding a Minecraft version (`--version`, pinned renderer, regenerate overlay), legal notice, troubleshooting (Java, JitPack, jar mismatch, first-run download).

- [ ] **Step 2: Test the documented commands**

Run `node src/cli.js help`, `node --test`, and a 5-icon render. Every command in README must exist in help.

- [ ] **Step 3: Checkpoint**

Run `git status --short`; expected new tool files + replaced plugin icons, no unexpected deletions.

---

### Task 10: Full export and acceptance

**Files:**
- Output: `output/` (ignored), `src/main/resources/assets/minecraft/*.png` (tracked)
- Modify: none unless failures require fixes.

- [ ] **Step 1: Run the full export at 1024**

Run: `yarn render` (background if long; progress reports). Expected: 2,035 jobs; ~2,027 rendered; 8 skipped; 0 failed. If a new failure appears, record it, fix or classify, and re-run `--resume`.

- [ ] **Step 2: Verify**

Run: `yarn verify`. Expected: no missing/short/transparent icons, no orphans, summary counts agree.

- [ ] **Step 3: Inspect samples**

Open at least: `blocks/grass_block.png`, `blocks/chest.png`, `blocks/oak_sign.png`, `items/diamond_sword.png`, `items/potion_strength.png`, `items/leather_chestplate_red.png`, `blocks/water.png`, `blocks/end_portal.png`. Confirm transparent background, centered, correct 3D/2D style.

- [ ] **Step 4: Sync plugin icons**

Run: `yarn sync --dry-run` then `yarn sync`. Expected: backup path under `cache/legacy-icons/`, 1,807 base files copied, old 1,131-file folder moved.

- [ ] **Step 5: Verify plugin resource**

Run: `node src/cli.js verify --plugin` or `yarn verify` plugin mode; assert 1,807 files, 1024×1024. Run `./gradlew build` (from repo root) and `jar tf build/libs/modpanel-0.3.1.jar | findstr assets/minecraft/stone.png`; confirm new icons are packaged. If the Gradle build is unrelatedly broken, report it and verify resources directly.

- [ ] **Step 6: Final report**

Write counts, run time, failures/skips with reasons, backup path, sample image paths, and the one-line uncommitted status. Do not commit.

---

## Self-Review

**Spec coverage:**
- Assets/version/locate/extract: Tasks 2, 3.
- Rendering via real renderer, 3D blocks, 2D items, custom models, static frame, transparency: Tasks 3–4.
- Output structure/manifest/failed/summary: Tasks 6–7.
- Completeness/catalog/variants/skipped: Tasks 3, 5.
- Node/Yarn/JS, modular, logging/progress, resume, item/category, no PM2: Tasks 1, 5, 6.
- CLI: Tasks 1, 6, 8.
- README: Task 9.
- Plugin replacement: Task 8/10 (added after builder check).
- Tests before full run: Tasks 4, 6, 7, 10.

**Type consistency:** `Job`, `Result`, `Catalog`, `Manifest`, `ManifestEntry` are defined once in Shared interfaces and used by name. `runRender`/`runCatalog` signatures match. `png.js` is introduced in Task 5 for resume filtering and formalized in Task 7; to avoid a forward dependency, implement the tiny header reader in Task 5 and move it to `src/png.js` in Task 7.

**Review Focus tests:** jar mismatch (Task 2), interrupted render (Tasks 4/6), sync data loss (Task 8), variant collisions (Task 5), sign gap (Task 4), classification (Tasks 3/5), large-run streaming (Task 6/10).

**Proportion:** The plan is long because it carries exact counts and interfaces; implementation bodies are left to the executor except where behavior is non-obvious (overlay, no-checkerboard rule, backup move).
