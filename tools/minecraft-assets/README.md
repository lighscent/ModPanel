# Minecraft 26.3 asset renderer

Renders every vanilla Minecraft Java 26.3 block and item as an individual transparent PNG
in the Minecraft inventory pose, using
[`minecraft-library/asset-renderer`](https://github.com/minecraft-library/asset-renderer).
It also replaces the icon set served by the ModPanel web panel at `/items/<name>.png`.

This is not a texture extractor. Blocks are drawn as 3D geometry from their blockstates and
models; flat items are composed from their item-definition sprites; block entities, fluids and
portals go through the renderer's own paths.

## Requirements

| Requirement | Version | Notes |
|---|---|---|
| Node.js | 20+ (24 tested) | ESM; no runtime npm dependencies |
| Yarn | 1.22 | `npm install -g yarn@1.22.22` |
| JDK | 21+ (25 tested) | `java` on `PATH` or `JAVA_HOME` |
| Network | first run | downloads the 26.3 client jar and the Gradle/renderer artifacts |
| Disk | ~1 GB free | client jar, Gradle cache, bridge dependencies, output |

Windows is the primary target because the locator knows the Microsoft launcher and common
third-party launchers. The renderer and CLI are platform-neutral.

## Install

Run these from this folder (`tools/minecraft-assets`):

```bash
npm install -g yarn@1.22.22
yarn install
```

The Java bridge is built automatically on the first command. To build it now:

```bash
cd java-bridge
./gradlew.bat installDist
```

## Quick start

```bash
# Full export: 1,815 base ids + 220 verified variants
yarn render

# Validate every PNG and the metadata
yarn verify

# Back up the plugin's old icons and replace them with the base icons
yarn sync

# Or all three in one command
yarn export
```

## Commands

| Command | What it does |
|---|---|
| `yarn render` | Render the full base catalog and verified variants |
| `yarn render:blocks` | Render blocks only |
| `yarn render:items` | Render non-block items only |
| `yarn render:variants` | Render the 220 verified variants only |
| `yarn render --item minecraft:diamond_sword` | Render one registry id |
| `yarn render --item minecraft:potion --variants` | Render one id plus its variants |
| `yarn render --resume` | Retry incomplete/failed jobs, keep valid PNGs (default behavior) |
| `yarn render --force` | Re-render even when a valid PNG exists |
| `yarn render --limit 20 --size 256 --out cache/smoke` | Small smoke run (never the default output) |
| `yarn verify` | Check dimensions, alpha, orphans and metadata consistency |
| `yarn sync` | Back up and replace `src/main/resources/assets/minecraft/` |
| `yarn sync --dry-run` | Report the sync plan without changing files |
| `yarn sync --keep-legacy` | Add/overwrite icons without the clean backup move |
| `yarn export` | `render` → `verify` → `sync` |
| `yarn catalog` | Print the discovered catalog as JSON |
| `yarn compat` | Regenerate the 26.3 sign overlay from the pinned renderer JAR |
| `yarn test` | Unit tests; set `RUN_INTEGRATION=1` for real render tests |

Options: `--version`, `--minecraft-dir`, `--size`, `--workers`, `--category`,
`--item`, `--variants`, `--resume`, `--force`, `--retry-skipped`, `--limit`,
`--strict`, `--verbose`, `--out`, `--cache`, `--dry-run`, `--keep-legacy`,
`--allow-failures`, `--allow-partial`, `--refresh`, `--help`.

## Finding Minecraft

The locator checks, in order:

1. `--minecraft-dir` (a launcher root or a client jar path)
2. the seeded cache at `cache/asset-renderer/vanilla/<version>/client.jar`
3. `%APPDATA%\.minecraft\versions\<version>\<version>.jar` (or `client.jar`)
4. Prism Launcher and MultiMC instances under `%APPDATA%`

If no jar is found, the renderer downloads the official 26.3 client jar once into the cache.
Launching 26.3 in the official launcher first also makes the locator use that jar.

The current machine has `%APPDATA%\.minecraft\versions\26.3\26.3.json` but no client jar, so
the first run downloads it.

## How rendering works

- `blocks/` comes from `assets/minecraft/blockstates/*.json`; `items/` is
  `assets/minecraft/items/*.json` minus the block ids. That is 1,288 blocks and 527 non-block
  items in 26.3.
- `ItemRenderer` type `GUI_ICON` chooses the faithful inventory representation: the flat item
  sprite where the item definition has one, the isometric block render otherwise (including
  block entities).
- Water and lava use `FluidRenderer`; the end portal and end gateway use `PortalRenderer`.
- Animated output is reduced to a deterministic static frame (`animateGlint(false)`, one portal
  frame). Vanilla ships no animated item textures in 26.3.
- 26.3 replaced sign entity textures with flat item sprites. The renderer's pinned 26.1 table
  still lists signs as block entities, which paints checkerboards. The bridge ships a generated
  overlay (`java-bridge/src/main/resources/lib/minecraft/renderer/block_models.json`) with only
  the stale `entity/signs/*` rows removed. Regenerate it with `yarn compat` after changing the
  renderer version.
- A render that draws any stand-in (missing texture, model or subject) is not written as a PNG.
  Missing subjects and blank images are `skipped`; other stand-ins are `failed`. `failed.json`
  carries the reason, so a checkerboard never ships as a final icon.

## Output

```
output/
├── blocks/
│   ├── grass_block.png
│   ├── stone.png
│   └── ...
├── items/
│   ├── diamond_sword.png
│   └── ...
├── manifest.json
├── failed.json
└── summary.json
```

- 1024×1024 RGBA PNGs with a transparent background. Use `--size` for another export size.
- One base icon per registry id: 1,288 blocks + 527 items. 8 block ids cannot be drawn
  (air/invisible blocks, fire, soul fire, redstone wire, bubble column) and are recorded as
  `skipped`; the remaining 1,807 base icons are rendered.
- 220 variants: 33 effects × 3 potion forms, 33 tipped arrows, 16 dyes × 4 leather pieces,
  16 firework star colors, and 8 bow/crossbow pull/loaded states.
- Display names come from the client's `en_us.json`; 18 block-only ids without a translation
  key fall back to a title-cased id.
- The manifest records `id`, `displayName`, `kind`, `file`, `status`, `model`, `variant`,
  `variantId`, dimensions and substitutions. `model` is the item-definition model, or the first
  blockstate model when the block has no item definition.
- `summary.json` has totals, block/item/variant counts, rendered/warning/failed/skipped counts,
  image size and duration.

Valid PNGs are skipped on the next run, so an interrupted export resumes by simply running
`yarn render` again. `--resume` is accepted as an explicit spelling of that behavior.
`--limit` is applied after those skips, so a second limited run advances through the catalog
rather than repeating the first slice.

## Replacing the plugin icons

`yarn sync` copies base icons only (`variantId == null`) into
`src/main/resources/assets/minecraft/` as flat `<name>.png` files, matching the panel's
`/items/${item.type.toLowerCase()}.png` request. It does not copy variants because the API
sends only the Bukkit material name.

Before a clean replacement it stages the complete new set, moves the old folder to
`cache/legacy-icons/<timestamp>/`, writes a metadata file beside it, and swaps the staged set
in. If a copy fails before the swap, the live folder is untouched; if the swap fails, the old
folder is restored. To roll back manually:

```powershell
Remove-Item ../../src/main/resources/assets/minecraft -Recurse -Force
Move-Item cache/legacy-icons/<timestamp> ../../src/main/resources/assets/minecraft
```

`--keep-legacy` skips the backup move and copies over the existing folder. `--dry-run` reports
the counts and backup path without touching anything.

The manifest records the expected catalog counts. `yarn sync` refuses a partial export
(`--limit`, `--category items`, `--item`) unless `--allow-partial` is passed. It also refuses
a failed base render unless `--allow-failures` is passed. Skipped base ids count as represented
but are not copied.

The old set had 1,131 files, including legacy variants (`potion_*`, `leather_*_base`,
duplicate `(1)` files) and missing base names (`stone`, `dirt`). The new base set covers every
26.3 material name; old-only variant files are preserved in the backup. For panels running on
older servers, sync also writes `chain.png` from `iron_chain.png` and `grass.png` from
`short_grass.png`.

## jsDelivr CDN

The panel can serve the icons from jsDelivr instead of the jar. The repo is public and
jsDelivr serves any tagged path:

```
https://cdn.jsdelivr.net/gh/lighscent/ModPanel@v0.3.1-icons/src/main/resources/assets/minecraft
```

Set it in `config.yml`:

```yaml
web-server:
  item-icons-url: "https://cdn.jsdelivr.net/gh/lighscent/ModPanel@v0.3.1-icons/src/main/resources/assets/minecraft"
```

The panel reads this through `/api/config`, uses the CDN as the primary `<img>` source and
falls back to the local `/items/<name>.png` if the CDN request fails. Leaving the key empty
uses the local path only.

The files must be committed and tagged before jsDelivr can see them. Tags are immutable and
cache-friendly; use a new tag per icon release (for example `v0.3.2-icons`) and update the
config URL. A branch URL such as `@prod` also works but may serve stale cache for a while.
Check a file after pushing:

```bash
curl -I https://cdn.jsdelivr.net/gh/lighscent/ModPanel@v0.3.1-icons/src/main/resources/assets/minecraft/stone.png
```

jsDelivr is a public CDN. The rendered icons are derived from Mojang assets; see the legal
notice below before making them public.

## Adding another Minecraft version

1. Run `yarn render --version 26.4` (the renderer supports 26.1 and later).
2. If the jar layout or item-definition schema changed, update the Java bridge and
   `src/catalog.js`/`src/jobs.js`.
3. Regenerate the overlay with `yarn compat` if the pinned renderer's block-entity table is
   stale for that version.
4. Run `yarn render --limit 20 --size 256 --out cache/smoke-26.4 --version 26.4 --refresh`
   first, then the full export. A version or size change against an existing output resets the
   manifest instead of mixing pixels and metadata.
5. The pinned renderer commit is in `java-bridge/build.gradle.kts`. Change it deliberately and
   re-run the integration tests (`RUN_INTEGRATION=1 yarn test`).

## Troubleshooting

| Symptom | Fix |
|---|---|
| `Java was not found` | Install JDK 21+ and put `java` on `PATH`, or set `JAVA_HOME` |
| Gradle build fails on `installDist` | Run `java-bridge/gradlew.bat --console=plain installDist` directly |
| `No local Minecraft 26.3 client jar found` | Expected on a fresh machine; the renderer downloads it. Or pass `--minecraft-dir` |
| JitPack cannot resolve the renderer | Check network/proxy; the dependency is pinned in `java-bridge/build.gradle.kts` |
| Signs are magenta/checkerboard | Run `yarn compat`, then re-render with `--force` |
| Old icons look wrong after sync | Roll back from `cache/legacy-icons/<timestamp>` |
| A block is `skipped` | Read the reason in `manifest.json`/`failed.json`; it is not silently missing |

## Legal

The client jar, textures and models are Mojang AB's copyrighted assets and are never
distributed by this repository. The renderer downloads them at runtime into a local cache.
Rendered output is subject to the [Minecraft EULA](https://www.minecraft.net/en-us/eula) and
[Minecraft Usage Guidelines](https://www.minecraft.net/en-us/usage-guidelines). The renderer
itself is Apache-2.0 licensed.
