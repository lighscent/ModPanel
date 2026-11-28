# Implementation progress

Plan: `PLAN.md`
Spec: `DESIGN.md`

- Task 1: complete — CLI help test passes; Gradle bridge `installDist` and `--ping` pass.
  - Ruling: depend on the module coordinate `com.github.minecraft-library.asset-renderer:asset-renderer:8c094de29c`
    instead of the umbrella artifact. The umbrella POM also pulls a 275-byte meta jar with the same
    filename, which makes `installDist` fail on duplicate `asset-renderer-8c094de29c.jar`.
    Cost if wrong: a wider transitive classpath than necessary, but the correct renderer jar is present.
- Task 2: complete — `locate.js` tests 5/5 pass (standard/client.jar/mismatch/direct/missing).
- Task 3: complete — real 26.3 catalog: 1,288 blocks, 527 items, 33 effects, 16 dyes; names/models verified.
  - Ruling: `locateMinecraft` checks the seeded cache first and reports `source:"cache"`; avoids a
    misleading "will download" message when the jar was already seeded. Cost if wrong: a stale cached
    jar is reused until `--refresh` or deletion.
- Task 4: complete — render integration test 2/2 passes at 256px, including 4 workers, signs,
  water/portal specials, potion tint, skips, and a missing-texture failure. No final PNG is written
  for a failed/skipped result.
  - Ruling: the overlay directory is placed before the `lib/*` wildcard on the Java classpath.
    `installDist` sorts `asset-renderer` before the bridge jar, so the renderer's stale table won
    in the first attempt. Cost if wrong: a hard-coded classpath order tied to the bridge layout.
  - Ruling: unknown ids and missing subjects are `skipped`; only non-subject stand-ins fail.
    Node validates catalog ids before rendering, so a real run never sends an unknown id.
    Cost if wrong: a typo passed directly to the bridge looks like an empty icon.
  - Ruling: `runRender` uses 4 workers by default at the CLI layer; the bridge still honors
    `--workers 1`. The 20-job/4-worker test proved distinct, non-corrupt files.
- Task 5: complete — base jobs, 220 variants, category/item/limit/resume filtering; tests cover
  duplicate files, manifest skips, force/retry, malformed sizes and orphan PNGs.
- Task 6: complete — manifest/summary/failed tests 5/5; CLI smoke rendered 40 icons at 256px,
  wrote metadata, and resumed existing files. `--limit` applies after resume filtering, so a
  second limited run advances through the catalog (noted for smoke tests; full runs omit it).
- Task 7: complete — PNG header and export verification tests 9/9; `yarn verify` on the smoke
  output passes (40 entries, 39 rendered, 1 skipped).
  - Ruling: manifests without `nonTransparentPixels` skip the blank-image check instead of
    failing; older smoke entries predate the field. Cost if wrong: an old manifest cannot prove
    its icons are non-blank until re-rendered.
- Task 8: complete — sync tests 5/5 (dry run, clean backup, keep-legacy, collision, failed guard);
  `yarn export` chains render -> verify -> sync.
- Task 9: complete — README covers install, locator, rendering, output schema, variants, resume,
  sync/rollback, version changes, troubleshooting and the Mojang asset notice. `yarn compat`
  regenerates the sign overlay (60 rows removed).
- Task 10: complete — full 1024px export: 2,035 entries, 2,027 rendered, 0 failed, 8 skipped,
  duration 29,032 ms; `yarn verify` passes. Plugin sync copied 1,807 base icons plus the
  `chain.png`/`grass.png` aliases (1,809 files) and backed up the old 1,131-file set at
  `cache/legacy-icons/2026-11-28T17-06-31-618Z`. `./gradlew build` succeeds; the 52,331,252-byte
  jar contains all 1,809 asset PNGs. Integration tests: 3/3 pass.

## Final review fixes

- Manifest now records `expected` catalog counts; sync refuses partial exports unless
  `--allow-partial`, and only base failures block unless `--allow-failures`.
- Resume only trusts a PNG when the manifest also records a successful render; orphan, failed and
  retry-skipped files are re-rendered. Force overrides recorded skips.
- Version/size changes reset the manifest instead of mixing pixels and metadata.
- PNG completeness requires a terminating IEND, not just a header; resume/verify/sync use it.
- Sync stages the new set, swaps atomically where possible, restores the backup on failure, and
  adds legacy `chain`/`grass` aliases. Rollback instructions fixed.
- Explicit `--minecraft-dir` wins over the cache; direct jars are version-checked.
- Bridge JSON parse errors and missing result counts are hard failures.
- Integration tests cover leather, firework, bow, crossbow and tipped-arrow variants plus an
  end-to-end render → verify → sync test.
