# Noviux GPU Rendering Optimization — Handoff Pack

> **Private Repo Only** (`noviux/README-PRIVATE-ONLY.md`): Keep all Noviux plans, code, and artifacts inside `noviux/` in the private `VaroxF7/AF9` repository. Do **not** place Noviux internals under public `docs/`.

## Mission Summary
Optimize **Noviux** (the AF9 modpack's sole GPU LOD/terrain renderer — Forge 1.20.1 port of Voxy 0.2.6 + SeedGen) specifically for **NVIDIA RTX (CUDA/SM architecture)** and **AMD Radeon RX 9000 Series (RDNA 4 / Navi 48)** hardware technologies:
1. **Primary Goal**: Maximum real-world rendering optimization **without shaders**.
2. **Secondary Goal**: High optimization **with shaders** (Neovis/Iris `voxy.json` packs like Photon, plus broad pack compatibility via DH-uniform bridging).
3. **Hard Invariant #1 — Strict Non-Regression**: Every change must improve or maintain P50 and P99 GPU/CPU frame times on both NVIDIA and AMD with zero GL errors and verified visual parity.
4. **Hard Invariant #2 — Universal Compatibility**: Must work cleanly across GPUs (NVIDIA, AMD Windows/Linux Mesa, Intel Arc/UHD) and across mods (with or without Embeddium, Neovis/Oculus, ImmediatelyFast, Flerovium, CCVA/`c2me`, DynamicTrees, GTCEu, CullLessLeaves, ok_zoomer/Zoomify, `af9-core`).

---

## In Easy Terms: What Is Broken, What We Are Doing & What Improves

### 1. Why Noviux Is Slower Than It Should Be Right Now (22 Verified Issues `B1`–`B22`)
- **Hills in front of you don't hide distant LODs (`B1`)**: `AbstractRenderPipeline.initDepthStencil` calls `glDisable(GL_DEPTH_TEST)` right before writing `0.0` depth at vanilla pixels, so the Hi-Z occlusion culler treats all nearby vanilla terrain as empty sky and draws millions of hidden LOD blocks behind mountains and underground.
- **A math typo launches 4×–32× too many GPU compute workgroups (`B3`)**: `queue.glsl:39` adds `+1` workgroup on every node push regardless of count.
- **AMD RX 9000 runs compute at half width (`B6`)**: AMD Windows OpenGL uses 64-thread waves (`Wave64`), while Noviux hardcodes 32-thread workgroups — leaving 50% of AMD compute lanes idle.
- **Hardware Early-Z & backface culling are disabled everywhere (`B5`)**: A single fragment shader with `discard` checks disables hardware Early-Z across the entire world (even on solid blocks and leaves 500 chunks away), and identical `+axis`/`-axis` winding forces backface culling off.
- **Flat sections have corrupted 32×32 bounding boxes (`B20`)**: `RenderDataFactory.Mesher.emitQuad` misses `+ 1` on the normal axis, so flat ocean/plains sections underflow `(max - min - 1) = -1` and shift `-1 << 20 = 0xFFF00000` into `SectionMeta.AABB`.
- **~600 slow OpenGL driver queries per frame (`B8`, `B16`) + 402.7 MB wasted VRAM (`B14`, `B21`)**: `GlStateGuard` stalls the CPU 2–3×/frame, `ModelTextures` allocates a 537 MB atlas for <1,900 models (and misses the `1×1` 5th mip level), and `UploadStream` calls `glFinish()` (15–50 ms freeze) when its 64 MB staging buffer fills during fast flight.

### 2. What We Are Doing
1. **Universal Core Fixes (Phase 1 — All GPUs, With & Without Shaders)**: Fix vanilla Hi-Z occlusion in 1 pass, replace 12-pass raster Hi-Z with 2-pass Compute SPD Hi-Z (`≤6` image units/pass for NVIDIA), fix `queue.glsl` & Wave64 workgroups, unlock hardware **Early-Z** (`layout(early_fragment_tests) in;`) and `GL_CULL_FACE` on Far-Solid LODs (including leaves), shrink `ModelTextures` from 537 MB → 134 MB with full 5-level mips, replace `GlStateGuard` with zero-query `FastGlStateGuard`, and eliminate `glFinish()` upload stutters.
2. **NVIDIA RTX / CUDA Architecture (Phase 2)**: Run directly on physical CUDA cores via native OpenGL 4.6 Compute + **`GL_NV_mesh_shader` (`MeshShaderBackend`)** (Warp32 Task+Mesh culling + `perprimitiveNV` + `GL_ARB_texture_filter_minmax` + `GL_NV_fragment_shader_barycentric` single-triangle/attribute stripping — zero CUDA-GL interop flush penalty).
3. **AMD RX 9000 Series / RDNA 4 (Phases 2 & 3)**:
   - **`SuperBatchMDICBackend`**: Wave64 compute compaction into **1–6 giant Super-Batches** so RDNA 4's NGG geometry engine, Dual-Issue VOPD, and Scalar ALU (SALU) run at full throughput (plus opportunistic `GL_EXT_mesh_shader` whenever exposed by the driver).
   - **Infinity-Cache `DirectVisBufferBackend` + `FusedResolvePass` (No-Shader Ultimate Tier)**: Rasterize only a 4-byte `R32UI` Visibility ID + `D32F` Reverse-Z depth (fits entirely inside the RX 9070 XT's **64 MB Infinity Cache**), then shade **strictly 1 winning quad per screen pixel** in a single fused compute pass (combining texture, SSAO, fog, edge fade, AA, depth remap, and saturation — zero overdraw and 3 fullscreen passes deleted).
4. **Universal Compatibility (Phases 1–4)**: Non-Embeddium Forge fallback (`ForgeStageFallback`), native `voxy.json` shader optimization (Photon), **Distant Horizons Bridge (`DhUniformBridge`)** so Complementary / Bliss / MakeUp-UltraFast composite LODs with proper shader fog/clouds/reflections/TAA, Intel Arc/UHD subgroup `8/16` fix (`B4`), and automatic zero-crash fallback to `CleanMDICBackend`.

### 3. What Improves in Practice
- **No-Shader LOD GPU Time**: Drops from **~4.5–6.5 ms** → **~0.8–1.5 ms** (**3×–5× faster** at 512 chunks, 1440p / `5120×1440`).
- **With-Shader LOD GPU Time (Photon)**: Drops from **~3.2 ms** → **~1.0–1.7 ms** (**~2×–3× faster**), plus **Complementary, Bliss, BSL, and MakeUp-UltraFast work cleanly**.
- **VRAM & Smoothness (1% Lows)**: **>400 MB VRAM saved immediately**, **30–50% more LOD geometry fits in the same VRAM budget**, and **zero 15–50 ms `glFinish()` flying stutters**.
- **Visual Quality**: **32-bit float Reverse-Z** eliminates distant snow/ice z-fighting flicker, fixed `GL_LINEAR` sampler restores smooth LOD edge AA, and fixed 5th mip level (`1×1`) cleans up distant horizon shimmer.

---

## Handoff Pack Contents

| File | Purpose |
|---|---|
| [01-RESEARCH-AND-AUDIT.md](01-RESEARCH-AND-AUDIT.md) | Current Voxy 0.2.6 renderer pipeline, verified live bugs (**B1–B22**, including exact $D_{\max,\text{bound}}$ & `modf` Early-Z proof, `RenderDataFactory` AABB `-1 << 20` bit-shift underflow, and 537 MB `ModelTextures` right-sizing), forensic Reverse-Z root cause + 13-stage checklist, and geometry/upload/P99 frame-pacing audit. |
| [02-HARDWARE-STRATEGY.md](02-HARDWARE-STRATEGY.md) | Manufacturer-targeted optimization playbooks for **NVIDIA RTX (CUDA SMs / Warp32 / `GL_NV_mesh_shader` / Barycentrics)** and **AMD RX 9000 / RDNA 4 (64 MB Infinity Cache / 128 KB LDS / Dynamic VGPR / VOPD + SALU / Wave64 / NGG SuperBatch / VisBuffer)**, plus GPU fallback matrix. |
| [03-PRODUCT-AND-ARCHITECTURE.md](03-PRODUCT-AND-ARCHITECTURE.md) | Quantified target outcomes, modular code architecture, "Compatible with ANYTHING" mod/shader contract matrix (including the 5 verified `neovis/` + `DhUniformBridge` rules for Photon, Complementary, and MakeUp-UltraFast), LWJGL 3.3.1 binding matrix, and profiling/verification toolstack (`GlslCompileAndLimitsTest` headless GLFW gate, Nsight, RGP, RGA, FrameView). |
| [04-MISSION-ROADMAP.md](04-MISSION-ROADMAP.md) | Phased execution roadmap (**Phase 0 → Phase 4**) with non-regression exit gates, Phase 0 hardware probe runbook, and open verification items. |
| [05-TWO-TEAM-WORK-SPLIT.md](05-TWO-TEAM-WORK-SPLIT.md) | **Two-Person / Two-Agent Work Split**: Zero-conflict file-ownership matrix between **Track B (Partner + Claude on AMD RX 9000)** and **Track A (Us on NVIDIA RTX + Core/Compat + Final Cleanup Crew)**, shared shader/buffer contracts, ready-to-paste Claude prompt for Track B, and our Final Cleanup Crew integration checklist. |

---

## Current Repository & Environment State (2026-11-20)

- **Git State (CRITICAL — SYNC FIRST)**:
  - Local `main` is at `847b9520` (**37 commits behind `origin/main` `3d554ffe`**).
  - Commits touching `noviux/` already on `origin/main` that MUST be inherited before any edits:
    - `da739aef`: Photon TAAU render-scaled depth mask (`DEPTH_SAMPLER` `GL_NEAREST`, `scaleFactor` uniform, `useViewportDims` fix, `IrisVoxyRenderPipeline.finish()` viewport fix).
    - `3919acfd`: Gated `GpuProfile` (`GL_PRIMITIVES_GENERATED` + `GL_TIMESTAMP`) and `FrameGpu` off by default behind `-Dnoviux.debugflags=true` / `Autotest.ENABLED` / `-Dnoviux.gpuprofile=true` (noting `GL_PRIMITIVES_GENERATED` can disable AMD NGG culling).
    - `4e937c74`, `877cbcca`: Neighbour weighted leaf hole fill (92% brightness) in `ModelFactory.java`.
    - `0332d379`, `7a6991a4`: SeedGen collision-free `SortedStripeLocks` and light propagation outside lock.
  - `noviux/STATUS.md` is stale (last updated 2026-11-15, *before* the Voxy 0.2.6 rebase `ece11d74`). Always verify against live `origin/main` sources, not `STATUS.md`.
  - **Git Workflow (`AGENTS.md`)**: Never commit directly to `main`. Sync local `main` with `origin/main`, create a dedicated feature branch per phase/PR, verify build + tests, check for conflicts against `origin/main`, and open a PR.
- **Scope Verification**:
  - **100% of GPU rendering hotspots are in `noviux/`**.
  - `af9-core/` contains only standard multiblock block-entity renderers and 3 small client mixins (`EmbeddiumOcclusionMixin`, `EmbeddiumFluidMixin`, `LevelRendererCloudsMixin`).
  - `gtceu-fork/` has zero rendering hotspots.
  - `c2me/` (CCVA, added on `origin/main`) has no client rendering code; its OpenCL density accelerator defaults to off.
- **Windows Build & Deploy Commands (`AGENTS.md`)**:
  ```powershell
  $env:JAVA_HOME = "C:\Program Files\Eclipse Adoptium\jdk-17.0.21.9-hotspot"
  cd noviux
  .\gradlew.bat build --no-daemon `
    -Porg.gradle.java.installations.paths="C:\Users\mihae\curseforge\minecraft\Install\runtime\java-runtime-delta\windows-x64\java-runtime-delta" `
    -PembeddiumJar="C:\Users\mihae\curseforge\minecraft\Instances\Noviux LOD Test\mods\embeddium-0.3.31+mc1.20.1.jar" `
    -PneovisJar="C:\Users\mihae\curseforge\minecraft\Instances\Noviux LOD Test\mods\neovis-mc1.20.1-1.8.0.1-neovis.2.jar"
  ```
  - Auto-deploy built jar from `noviux/build/libs/` to the active CurseForge instance `mods/` folder and remove superseded older `noviux` jars.

---

## First 3 Actions for the Next Session
1. **Sync `main` with `origin/main` (`3d554ffe`)** and create a Phase 0 branch (e.g., `perf/noviux-phase0-baseline-and-fixes`).
2. **Execute the Phase 0 Hardware Probe & Baseline** ([04-MISSION-ROADMAP.md](04-MISSION-ROADMAP.md#phase-0--sync-hardware-probe--baseline)) on both **NVIDIA RTX 4070** (local) and **AMD RX 9070 XT** (Janne):
   - Dump full `GL_EXTENSIONS`, `GL_SUBGROUP_SIZE_KHR`, `GL_MAX_IMAGE_UNITS`, and renderer info.
   - Run the post-`3919acfd` timestamp-only A/B test (`-Dnoviux.gpuprofile=false` vs `true`) to quantify how much of the RX 9070 XT `1.5 ms/Mtri` ceiling was caused by `GL_PRIMITIVES_GENERATED` vs fixed-function MDIC front-end limits.
   - Capture baseline **Nsight Graphics** (RTX) + **AMD RGP** (RX 9070 XT) + **RenderDoc** traces across the locked benchmark views.
3. **Land Phase 1 (Zero-Risk Critical Bugfixes & Overhead Removal)** — starting with **B1 (`initDepthStencil` broken `GL_DEPTH_TEST` disable)**, **B2 (`ssaoCompute` missing barrier)**, **B3 (`queue.glsl:39` dispatch explosion)**, **B4 (`inital3.comp` Intel subgroup bug)**, **B6 (Wave64 workgroup alignment + subgroup atomic aggregation)**, and **B8 (`GlStateGuard` 230-query storm elimination)**.
