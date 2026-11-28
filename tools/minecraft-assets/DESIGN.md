# Minecraft 26.3 Asset Renderer — Design

Status: approved and implemented
Date: 2026-11-28
Location: `tools/minecraft-assets/`

## Intent

A repeatable CLI that exports every Minecraft Java 26.3 vanilla block and item as an
individual transparent PNG in the vanilla inventory pose, plus a machine-readable manifest.
The actual drawing is done by `minecraft-library/asset-renderer`; this project is the
orchestration, catalog, variant, resume and metadata layer around it.

The same export replaces the icon set the ModPanel plugin ships in
`src/main/resources/assets/minecraft/`, so `/items/{name}.png` serves the complete 26.3
catalog. The panel requests `Material.name().toLowerCase()` (`diamond_sword`,
`grass_block`, `potion`); the base catalog is a superset of those names. Replacement is a
separate, explicit sync step with a backup, not a side effect of rendering.

## What was verified before designing

- Minecraft 26.3 is the current release and is installed at
  `%APPDATA%\.minecraft\versions\26.3`, but only `26.3.json` is present — no client jar.
  The tool therefore locates a jar when one exists and otherwise downloads the official
  client jar through the renderer's Piston acquisition, caching it once.
- `asset-renderer` is a Java 21+ library with no Node API. It supports 26.1 and later.
  Pinned JitPack commit `8c094de29c` loads 26.3 and renders 2D items, 3D blocks, block
  entities, fluids and portals correctly.
- 26.3 contains 1,288 block ids (`assets/minecraft/blockstates/*.json`) and 1,658 item
  definitions (`assets/minecraft/items/*.json`); 1,131 ids are block items, leaving 527
  non-block items. Base catalog = **1,815 icons**.
- A full 1,815-id audit at 64px renders 1,803 clean, 8 with stand-ins and 4 blank, with
  no exceptions. Four of the stand-ins are water/lava/end portal/end gateway, which have
  dedicated renderers. The remaining 4 (fire, soul fire, redstone wire, bubble column)
  and the 4 blank invisible blocks (air, cave air, void air, moving piston) are recorded
  as skipped. Expected base result: 1,807 rendered icons (1,280 blocks + 527 items).
- The audit exposed one genuine 26.3 compatibility gap: 48 sign icons. The library's
  bundled block-entity table still marks signs as tile entities, so it never reaches the
  new 26.3 flat sign item sprites. A generated data overlay removes only the stale
  `entity/signs/*` entries from that table; signs then resolve through the renderer's
  normal flat-item path. Verified: all sign items become renderable with no stand-ins.
  No vanilla texture or model is modified.
- `ItemRenderer` type `GUI_ICON` is the faithful inventory icon: it picks the flat item
  sprite for an item definition and the isometric block render for a block-backed id.
  This is the single render path for the base catalog.
- Potion tints, tipped-arrow tints and dyed leather tints work through the renderer's
  options. Armor-trim model variants in 26.3 currently reference palette textures the
  renderer cannot resolve (checkerboard), so they are excluded.
- Banner patterns are unbounded component combinations and the 26.3 block-icon path for
  the 16 banner items ignores pattern layers; the 16 base banner colors are included and
  pattern variants are excluded with a recorded reason.
- A few blockstate ids have no block model and no item definition (water, lava, portals,
  fire, redstone wire, bubble column, invisible blocks). Water/lava/portals get their
  dedicated renderers; the rest are recorded as skipped, not silently dropped.
- The plugin already ships 1,131 icons at 1024×1024 in
  `src/main/resources/assets/minecraft/`. They are incomplete (`stone`, `dirt`,
  `splash_potion`, `lingering_potion` are missing), include legacy variants and duplicate
  `(1)` files, and are fetched as `/items/<material>.png`. The new base set covers every
  current material name; the old folder is backed up before a clean replacement.

## Approaches considered

1. **Node CLI + thin Java bridge (chosen).** Node owns discovery, filtering, variants,
   resume, progress, manifest and validation. A small Java program calls the real
   `asset-renderer` API in one JVM, emits JSONL results and writes PNGs. This is the only
   approach that satisfies Node/Yarn orchestration without reimplementing the renderer.
2. **Pure Java CLI.** Would use the renderer directly but violates the Node/Yarn
   requirement.
3. **Reimplement in Node.** Explicitly forbidden by the task and would not reproduce the
   vanilla pose, block-entity geometry or tints faithfully.
4. **Render one giant atlas and slice it.** The library's `AtlasRenderer` is designed for
   contact sheets; slicing loses per-asset status and variant control, and still needs a
   custom renderer for skipped tiles. Individual renders are simpler and resumable.

## Scope

### Included

- All 1,288 block ids, including non-obtainable blocks (command blocks, barriers, etc.).
- All 527 non-block item ids (tools, food, potions, spawn eggs, discs, etc.).
- 1024×1024 transparent PNGs, one icon per file, centered by the vanilla 16×16 GUI slot
  geometry and isometric block pose. This matches the plugin's existing icon size; the
  CLI still accepts `--size` for other exports.
- Base catalog plus verified variants (~2,035 total):
  - 3 potion forms (`potion`, `splash_potion`, `lingering_potion`) × the 33 effects in
    the renderer's 26.3 potion color table.
  - 33 tipped-arrow effect variants.
  - 16 dyed colors × 4 leather armor pieces.
  - Bow and crossbow pull/loaded model states that the renderer resolves correctly.
  - 16 single-color firework star variants.
- `output/blocks/`, `output/items/`, `output/manifest.json`, `output/failed.json`,
  `output/summary.json`.
- `yarn sync`: backs up the plugin's current icon folder, then replaces it with the base
  icons from the manifest (no variants, flat `/items/<name>.png` layout). `--dry-run`
  reports the plan; `--keep-legacy` adds/overwrites in place without the clean backup move.
- Resume by existing valid PNG; `--force` re-renders.
- Single-item, category, limit and version selection.
- A `verify` command that checks dimensions, alpha, manifest consistency and counts.

### Excluded

- Banner pattern combinations and shield patterns (unbounded components; base colors and
  the shield item are included).
- Armor trim permutations (broken palette textures in 26.3).
- Clock/compass time frames (not inventory variants; default icon included).
- Custom model data / resource packs / mods (vanilla only).
- Animated GIF/video output; animated textures use a deterministic static first frame.
- World scenes, entities, players, fluids in world, UI screens.
- Distributing Mojang assets. The client jar is downloaded/cached locally; output is
  subject to the Minecraft EULA and Usage Guidelines.

## Architecture

```
tools/minecraft-assets/
├── package.json                 Yarn scripts, no runtime npm dependencies
├── yarn.lock
├── README.md
├── DESIGN.md
├── .gitignore                   cache/, output/, java-bridge/build/
├── src/
│   ├── cli.js                   parseArgs, command dispatch, exit codes
│   ├── locate.js                Minecraft roots, version jar discovery, cache seeding
│   ├── catalog.js               bridge catalog call, filtering, path/name mapping
│   ├── variants.js              data-driven variant job generation
│   ├── jobs.js                  plan, resume filter, category/item selection
│   ├── bridge.js                Java discovery, auto-build, JSONL spawn/parse
│   ├── manifest.js              atomic manifest/failed/summary writers
│   ├── verify.js                PNG header/alpha/manifest checks
│   ├── sync.js                  backup + clean replacement of the plugin icon folder
│   └── progress.js              console progress, ETA, summary
├── java-bridge/
│   ├── settings.gradle.kts
│   ├── build.gradle.kts         application, pinned JitPack dependency, release 21
│   ├── gradle/wrapper/          Gradle 9.4.1 wrapper
│   └── src/main/
│       ├── java/mcassets/
│       │   ├── Bridge.java      JSONL protocol, stdout isolation
│       │   ├── Catalog.java     jar entry/lang/model discovery
│       │   ├── Render.java      context load, per-job dispatch, PNG write
│       │   └── Jobs.java        job records
│       └── resources/lib/minecraft/renderer/block_models.json
│                                generated 26.3 overlay: stale sign entity rows removed
├── cache/                       client jar + renderer cache (ignored)
└── output/                      generated icons and metadata (ignored)
```

### Java bridge

- Built once with `gradlew installDist`; Node auto-builds if the distribution is missing.
- Compiles with `--release 21`, runs on JDK 21+ (verified on 25).
- Dependency: `com.github.minecraft-library:asset-renderer:8c094de29c` from JitPack.
- The bridge classpath puts a generated `block_models.json` overlay ahead of the
  library's own copy. It is the library's pinned table with only the `entity/signs/*`
  block rows removed, because 26.3 replaced sign entity textures with flat item sprites.
  `scripts/update-compat.js` regenerates it from the resolved renderer JAR and is run
  manually when the pinned commit or Minecraft version changes.
- Protocol: Node writes a jobs JSON file; the bridge writes JSONL to stdout and renderer
  log noise to stderr. One JVM loads the 26.3 context once for the whole batch.
- Jobs: `auto` (ItemRenderer `GUI_ICON`), `fluid`, `portal`. Base catalog ids use `auto`;
  water/lava use `fluid`; end portal/gateway use `portal`.
- Each job writes to a temp file and renames, so an interrupted run never leaves a partial
  PNG. Per-job exceptions become failed results and do not abort the batch.
- The bridge reports substitutions (missing texture/model) and blank-alpha results. Blank
  output is `skipped`; substitutions make a successful file `rendered_with_warnings`.
- `--workers` is supported; default will be chosen after a thread-safety smoke test
  (1 if uncertain, otherwise 4).

### Catalog and naming

- Block ids come from `assets/minecraft/blockstates/*.json`; non-block item ids are
  `assets/minecraft/items/*.json` minus the blockstate names.
- Display names come from `assets/minecraft/lang/en_us.json`
  (`block.minecraft.*`, then `item.minecraft.*`, then a title-cased fallback).
- Base files: `blocks/<name>.png` and `items/<name>.png`.
- Variant files: `items/<base>_<variant>.png` (e.g. `potion_strength.png`,
  `leather_chestplate_red.png`).
- Manifest id is the registry id; variants add `variant` and `variantId`
  (`minecraft:potion#strength`). This keeps the registry identifier intact while making
  variants addressable.
- Model id is read from the item definition (`model`, or `base` for special roots) and,
  for blocks with no item definition, from the first blockstate model. Null when the
  definition is a composite/select with no single model.

### Metadata

`manifest.json` entry:

```json
{
  "id": "minecraft:diamond_sword",
  "displayName": "Diamond Sword",
  "kind": "item",
  "file": "items/diamond_sword.png",
  "status": "rendered",
  "model": "minecraft:item/diamond_sword",
  "variant": null,
  "variantId": null,
  "substitutions": []
}
```

Statuses: `rendered`, `rendered_with_warnings`, `failed`, `skipped`.

`failed.json` carries per-asset stage, error text and a short stack. `summary.json` carries
version, totals, block/item/variant counts, rendered/warning/failed/skipped counts and
duration. Manifest writes are atomic and periodic; resume uses the PNG plus the manifest,
so a kill between writes does not lose completed work.

### CLI

```
yarn install
yarn render                       # full base + variants
yarn render:blocks                # blocks only
yarn render:items                 # items only
yarn render:variants              # verified variants only
yarn render --item minecraft:diamond_sword
yarn render --resume              # retry failed/incomplete, keep good PNGs
yarn render --force               # re-render even if the PNG exists
yarn verify                       # validate the export
yarn sync                         # back up + replace the plugin's /items icons
yarn sync --dry-run               # report what sync would do
yarn export                       # render, verify, then sync
```

Options: `--version 26.3`, `--minecraft-dir <path>`, `--size 1024`, `--workers N`,
`--limit N`, `--category blocks|items|variants`, `--strict`, `--verbose`.
`--resume` is the default idempotent behavior; `--force` opts out.

### Error handling

- Fail fast with actionable messages for: no Java 21+, bridge build failure, missing jar
  and failed download, no catalog, invalid item id, invalid output directory.
- Per-asset render failures are collected; the run continues.
- `--strict` exits non-zero if any failure remains.
- Progress shows completed/total, current file, warnings and ETA; non-TTY output is
  line-based.

## Testing and acceptance

1. Unit tests with `node --test` for naming, variant generation, resume filtering and
   manifest validation (fixture catalog, no Minecraft needed).
2. Integration renders on 26.3: grass block, chest, torch, door, glass pane, diamond,
   diamond sword, potion effect variant, tipped arrow, dyed leather, banner, water, end
   portal. Assert 256×256, PNG alpha, non-blank output, and clean status.
3. `yarn verify` over the exported tree: every manifest file exists, every PNG is
   1024×1024 with alpha, no orphan PNGs, counts agree with `summary.json`.
4. `yarn sync --dry-run` reports the expected base-file count and confirms the backup
   path; a real sync is checked by file count, dimensions, and a build of the plugin
   resources (no Java changes).
5. Smoke run `--limit 50`, then full export.
6. Final report: counts, failures/skips with reasons, run time, and sample images.

## Risks and mitigations

- **JitPack availability.** Pinned commit is built and tested; README documents how to
  switch to a local build if the artifact disappears.
- **26.3 renderer gaps.** Every asset is attempted; failures/skips are recorded rather
  than shipped as checkerboards. Missing-substitution icons are marked as warnings.
- **Concurrent rendering.** The context is designed for shared use, but the bridge starts
  at 1 worker and only raises the default after a verified smoke test.
- **Output size.** ~2,035 PNGs at 1024px in `output/`, plus ~1,807 base icons in the
  plugin resources; this grows the built jar. `output/` and `cache/` stay gitignored,
  while the tool, docs and the replaced plugin icons are tracked.
- **Replacing live icons.** `yarn sync` moves the old folder into a timestamped backup
  under `cache/legacy-icons/` before writing. `--dry-run` and a post-sync count/dimension
  check make the change reversible and visible.
- **Local install has no jar.** The renderer downloads the official jar once; the tool
  logs which source it used.

## Builder decisions left open

- Exact concurrency default after the smoke test.
- Exact fallback pretty-printer for the 18 block-only names missing from `en_us.json`.
- Backup retention: keep the last N legacy-icon moves under `cache/legacy-icons/`.
