# CCVA — Concurrent Chunk Vectoring Agent (AF9 fork of C2ME)

This directory is **CCVA**, AF9's fork of **C2ME (Concurrent Chunk Management Engine)** for Forge 1.20.1.
The name was changed to CCVA on 2026-11-20. It is still C2ME's code, and the credits below must stay.

## Naming and mod id

| What | Value |
|---|---|
| Display name | Concurrent Chunk Vectoring Agent (CCVA) |
| Jar | `ccva-forge-mc1.20.1-<version>-all.jar` (was `c2me-forge-...`) |
| Mod id | **`c2me`, unchanged** (and module ids `c2me_*`) |
| Config | `config/c2me.toml`, unchanged |
| Java packages | `com.ishland.c2me...`, unchanged |

The mod id is kept on purpose: other mods (Distant Horizons style checks) test `ModList.isLoaded("c2me")`,
mixin configs and the config file are named after it, and renaming it would reset the pack's tuned config.
So `c2me` is the compatibility id, and it is the real id, not a separate alias mod. The old
`c2meforge` id from the previous jar is gone: remove that jar when installing CCVA.

## Credits and licence (keep these)

- **C2ME** is the work of **ishland / RelativityMC** — <https://github.com/RelativityMC/C2ME-fabric>.
  Copyright (c) 2021-2026 ishland. Licence: **MIT** (`LICENSE.md`, `licenses/LICENSE-MIT.txt`).
  `FlowSched/` is ishland's too (MIT, 2023).
- The **Forge 1.20.1 translation of C2ME 0.4.0-alpha.0** (the 1.21.1 line) comes from
  <https://github.com/SebastianDanielFrenz/c2me-forge> (MIT). It includes a clean-room OpenCL
  module, `c2me-opts-accel-gpu`, written over the MIT density-function compiler.
- Upstream's `c2me-opts-accel-opencl` is **All Rights Reserved** and is **not** in this tree.
  Do not add it, copy from it or port it.
- Bundled libraries (LWJGL, RxJava, exp4j, JCTools, asyncutil, MixinExtras, mixin-tools) keep
  their own licences.

Licence checked 2026-11-20 against upstream branches `ver/1.20.1` and `ver/1.21.1` (both MIT).

## What changed in AF9's copy

1. Imported unchanged from the Forge port above (tests, upstream CI files and the agent notes
   removed; unported module folders left in place but not built).
2. `useGpuAcceleration` now defaults to **off** (opt-in). It changes terrain by a few blocks in
   single precision, and AF9's terrain comes from Novigen, which does not use the density
   function compiler.
3. `gpuAutoInstallLwjgl` now defaults to **off**, because it edits server launch files outside
   the mod.

## Why this is faster than the 1.20.1 build the pack ran before

The pack used `c2meforge 0.2.0-forge.9.9`, which is based on upstream C2ME **0.2.0+alpha.11
(September 2023)**. This build is based on upstream **0.4.0-alpha.0 (1.21.1 line)**. Between
those two upstream points there are about 460 commits. The ones that matter for chunk loading:

| Area | Change |
|---|---|
| Scheduler | New chunk system (`c2me-rewrites-chunk-system`) on ishland's FlowSched library. It replaces vanilla's single-threaded ticket and status scheduling with a priority-aware, mostly lock-free scheduler. Lock radius now follows the real write radius, which lets all worker threads run instead of a few. |
| Scheduling opts | Mid-tick chunk tasks, batched background executor calls, cached `WrapperProtoChunk` instances, application-assisted ticket re-request, partial concurrency on tickets, unloading can be cancelled, thread priority setting. |
| No-tick view distance | Rewritten: chunk sending handed to the chunk system, fast-path chunk fetching, vanilla tickets added, lighting desync and extra-radius fixes, a working `ensureChunkCorrectness`. |
| Chunk IO | Faster pending-write cache, better idle loop for storage threads, optimised saving future. |
| Worldgen | Density function compiler with batched code generation, pure-function caching, spline merging, flattened aquifer, fewer allocations. |
| Fixes | Deadlock debugging tools, more threading fixes. |

Details on measurements are in `docs/` (written by the Forge porter): `phase-3-chunk-system.md`,
`scheduler-ceiling.md`, `where-generation-time-goes.md`.

## What could not be ported

These upstream modules need APIs that Minecraft 1.20.1 does not have:

| Module | Reason |
|---|---|
| `c2me-rewrites-chunkio` | Needs the 1.20.5 storage refactor (`StorageKey`, `ChunkPosKeyedStorage`). |
| `c2me-rewrites-chunk-serializer` | Written against 1.21 `SerializedChunk`; a byte-level rewrite on 1.20.1 risks silent save corruption. |
| `c2me-client-uncapvd` | Needs 1.20.2+ client option classes; its Sodium/VulkanMod parts target Fabric-only mods. |
| `c2me-opts-natives-math` | Native (JNI/CMake) half; deferred. |
| `c2me-opts-accel-opencl` | Proprietary upstream code, not redistributable. |

## Not yet carried over from the old pack jar

The old `c2meforge 0.2.0-forge.9.9` jar had pack-specific patches (the `c2me` compatibility alias,
Lost Cities compat, Valkyrien Skies no-tick switch, a `gcFreeChunkSerializer` kill-switch and a
non-crashing `enforceSafeWorldRandomAccess`). Its source is not in AF9. This build has to be
checked against those behaviours in game before it replaces the old jar. Nothing was launched.

The mod id of this build is `c2me`; remove the old `c2meforge` jar before using it.
