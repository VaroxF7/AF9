# 05 — Two-Person / Two-Agent Work Split & Final Cleanup Crew Plan

> **Workflow Overview**:
> - **Both teams start from the exact same Git commit**: `origin/main` (`3d554ffe`).
> - **Track B (Partner + Claude — AMD RX 9000 / RX 9070 XT Machine)** builds the AMD RDNA 4 compute/culling/Hi-Z pipeline, 32-bit Reverse-Z & no-shader post-processing, `SuperBatchMDICBackend`, and the Infinity-Cache `DirectVisBufferBackend` + `FusedResolvePass`.
> - **Track A (Us + Antigravity — NVIDIA RTX 4070 Machine)** builds the NVIDIA `MeshShaderBackend` (`GL_NV_mesh_shader` + `nvBarryCoords`), geometry/meshlet/VRAM/P99 upload overhaul, `FastGlStateGuard`, `IrisVoxyRenderPipeline` + `DhUniformBridge` shader-pack compatibility, and the automated JUnit/benchmark harness.
> - **Final Phase (Us — Cleanup & Integration Crew)**: Partner passes his Track B branch/code to us; we merge both tracks, unify shared shader constants & `BackendSelector`, run the full cross-vendor JUnit + Nsight/FrameView + shader-pack verification suite, polish edge cases, and ship the final PR.

---

## 1. Zero-Conflict File Ownership Matrix

To prevent Git merge conflicts when Track B hands code back to Track A, each track owns a **strictly separate set of files and packages** during parallel development:

| Subsystem | Track B Owns (Partner + Claude on AMD RX 9000) | Track A Owns (Us on NVIDIA RTX + Cleanup Crew) |
|---|---|---|
| **Branch Name** | `perf/noviux-amd-rdna4` (branched from `origin/main` `3d554ffe`) | `perf/noviux-nvidia-and-core` (branched from `origin/main` `3d554ffe`) |
| **Core Render Pipeline & Depth/Reverse-Z** | `AbstractRenderPipeline.java` (**B1** 1-pass `initDepthStencil`), `NormalRenderPipeline.java` (**B2** barrier, **B9** `lodAA` linear sampler, 32-bit Reverse-Z), `Viewport.java` (Reverse-Z frustum planes), `BoundRenderer.java`, `shaders/chunkoutline/outline.vsh`, `shaders/post/setup_stencil_depth.frag`, `shaders/post/blit_texture_depth_cutout.frag`, `shaders/util/depthutils.glsl` | `VoxyRenderSystem.java` (**B15** `TimingStatistics`, **B16** remove duplicate queries & `glBlendFunc(0,0)`, **B18** analytical projection column-norm extraction; exposes `isReverseZ()` hook for Track B) |
| **Hi-Z & Hierarchical Traversal** | `rendering/util/ComputeHiZBuffer.java` (*new*, **B7** 2-pass SPD `GL_R32F`), `shaders/hiz/hiz.comp`, `HierarchicalOcclusionTraverser.java` (**B6** Wave64 `local_size_x=64`, **B22c** dead `glPixelStorei`/barrier cleanup), `NodeCleaner.java`, `shaders/lod/hierarchical/queue.glsl` (**B3** `inc` fix), `traversal_dev.comp`, `screenspace.glsl` (`P.w <= 0` guard), `frustum.glsl`, `shaders/util/prefixsum/inital3.comp` (**B4** Wave 8/16/32/64 fix) | *(Do not edit traversal or Hi-Z files during parallel phase; consume `ComputeHiZBuffer` during Cleanup Crew phase)* |
| **Section Render Backends** | `rendering/section/backend/mdic/SuperBatchMDICBackend.java` (*new*, NGG 1–6 SuperBatches + SALU + **B5** Far-Solid Early-Z split & `modf` UV fix + fixed face winding `GL_CULL_FACE` + **B19** 3D spherical `VanillaCull`), `rendering/section/backend/visbuf/DirectVisBufferBackend.java` (*new*), `rendering/section/backend/visbuf/FusedResolvePass.java` (*new*), `shaders/lod/gl46/*`, `shaders/lod/quad_util.glsl`, `shaders/lod/section.glsl`, `forge/VanillaCull.java` | `rendering/section/backend/BackendSelector.java` (*new*), `rendering/section/backend/mdic/CleanMDICBackend.java` (*new* wrapper around legacy `MDICSectionRenderer`), `rendering/section/backend/mesh/MeshShaderBackend.java` (*new*, `GL_NV_mesh_shader` + `nvBarryCoords`), `rendering/section/backend/mesh/ExtMeshShaderDispatch.java` (*new*, dynamic JNI loader for `GL_EXT_mesh_shader`), `shaders/lod/mesh/*` (*new*) |
| **Geometry, Models, Atlas & P99 Upload Streaming** | *(Leave `ModelFactory`, `ModelStore`, `RenderResourceReuse`, `RenderDataFactory`, `AsyncNodeManager`, `UploadStream`, and `block_model.glsl` untouched so Track A's 32 B `BlockModel` + 134 MB 5-mip atlas + P99 overhaul merges cleanly!)* | `RenderDataFactory.java` (**B20** `auxPos + 1` & `& 31` AABB fix, `SealedCavities`, Morton meshlet emission), `AsyncNodeManager.java`, `IAsyncGeometrySync.java` (*new*), `BasicAsyncGeometryManager.java` (256-quad arena), `BasicSectionGeometryData.java` (8 MB sparse pre-commit), `MeshletGeometryData.java` (*new*), `UploadStream.java` (128 MB stall-free ring, no `glFinish()`), `SharedIndexBuffer.java` (**B13b**), `shaders/util/memcpy.comp` (**B11**), `RenderResourceReuse.java` (**B14** 134 MB 5-mip atlas, **B21** sparse free check), `MipGen.java`, `ModelFactory.java`, `ModelStore.java`, `VramBudget.java`, `LightmapLutUbo.java` (*new*), `shaders/lod/block_model.glsl` (**B12** 32 B `BlockModel`), `shaders/lod/quad_format.glsl` |
| **No-Shader Post & Clouds** | `shaders/post/ssao.comp` (**B10** `8×8` WG + uniform invSize), `forge/SaturationPass.java` (`8×8` in-place compute with format check), `forge/NoviuxClouds.java` (hoist `textureSize` & VS ray), `forge/bc/BetterClouds.java`, `betterclouds/betterclouds_coverage.vsh/.fsh` (**B18** `noperspective pass_dh_depth`) | *(Untouched by Track A during parallel phase)* |
| **GL State Guard, Capabilities & Mod / Shader-Pack Compat** | `Capabilities.java` (**B17** remove AMD `testDepthSampler()` 22 `glFinish()` stalls; add AMD extension dump helper) | `FastGlStateGuard.java` (*new*, **B8 & B16** zero-query DSA state barrier + PBO unpack guard), `forge/IrisTerrainPass.java` (remove `fbStage()` query leak, wire `FastGlStateGuard`), `forge/ClientHooks.java`, `compat/ForgeStageFallback.java` (*new*), `compat/DhUniformBridge.java` (*new*, 5 `neovis/` DH rules), `IrisVoxyRenderPipeline.java` (`GL_DEPTH32F_STENCIL8` Standard-Z), `IrisVoxyRenderPipelineData.java` (**B22b** sampler 0 reset), `MixinShaderPackSourceNames.java` (**B22a** `"voxy_taa.glsl"`), `MixinIrisSamplers.java` (`@At("HEAD")`), `VoxySamplers.java`, `VoxyUniforms.java`, `IrisUtil.java` (default `SHADER_SUPPORT = true`) |
| **Tests & Benchmark Tooling** | Run `Autotest` / RGP / RenderDoc on RX 9070 XT and commit benchmark CSVs under `noviux/handoff/benchmarks-amd/` | `src/test/java/.../GlslCompileAndLimitsTest.java` (*new* headless 1×1 GLFW compiler & limit gate), `bench/PerfBenchmarkHarness.java` (*new*), RTX 4070 benchmark CSVs under `noviux/handoff/benchmarks-nvidia/` |

---

## 2. Shared Interface & Shader Contracts (So Track B & Track A Plug Together Cleanly)

To make final integration effortless, both tracks follow these 5 shared rules:

1. **Binding Slot Ceiling (Iris / Neovis + NVIDIA Hardware Limits)**:
   - Graphics / Fragment / Mesh pipelines must stay strictly within:
     - **UBOs**: bindings `0..4` (`5+` reserved by Iris/Neovis shader packs; NVIDIA max is `14`/stage)
     - **SSBOs**: bindings `0..5` (`10+` reserved by Iris/Neovis; NVIDIA max is `16` in fragment stage)
     - **Texture / Sampler Units**: bindings `0..5` (`6..12` reserved by Iris/Neovis)
   - Compute shaders (Hi-Z, traversal, cmdgen, VisBuffer resolve, SSAO, Saturation) must bind **`<= 8` `image2D` units per dispatch** (NVIDIA's hard `GL_MAX_IMAGE_UNITS = 8` limit; use `<= 6` in `ComputeHiZBuffer`).
2. **Atlas Grid Macro (`ATLAS_COLS`, `ATLAS_ROWS`)**:
   - Instead of hardcoding `vec2(3.0, 2.0) * 256.0` in new shaders (`SuperBatchMDICBackend`, `FusedResolvePass`, `MeshShaderBackend`), use:
     ```glsl
     #ifndef ATLAS_COLS
     #define ATLAS_COLS 256.0
     #endif
     #ifndef ATLAS_ROWS
     #define ATLAS_ROWS 256.0
     #endif
     ```
   - That way, Track B can develop against the existing `256×256` atlas without touching `ModelFactory`/`RenderResourceReuse`, and during the Cleanup Crew phase we flip `ATLAS_ROWS` to `64.0` (`134.2 MB` 5-mip atlas, **B14**) in one macro definition!
3. **`BlockModel` Access Wrapper**:
   - In new GLSL shaders, read model face data and flags through helper functions (`getModelFaceData(modelId, face)`, `getModelFlags(modelId)`, `getModelCustomId(modelId)`, `getModelColourTint(modelId)`) in `block_model.glsl` rather than raw struct field copies (`BlockModel model = modelData[id]`). During Cleanup Crew integration, Track A's 32-byte `BlockModel` layout drops in with zero shader rewrites.
4. **Far-Solid Early-Z Distance Threshold Uniform**:
   - Standardize the camera distance threshold for Far-Solid LODs (**B5**) as:
     $$D_{\max,\text{bound}} = \sqrt{(R + 17\sqrt{2})^2 + (R + 17)^2}$$
     where $R = \text{vanillaRenderDistanceBlocks}$. Any section whose closest AABB corner distance squared exceeds $D_{\max,\text{bound}}^2$ and has `!useCutout()` routes to the Far-Solid Early-Z pipeline (`layout(early_fragment_tests) in;`, no `depthTex` fetch, no `discard`).
5. ** Keep the 8-Byte `Quad` Storage Format Unchanged**:
   - Both tracks read the exact same 8-byte (`uvec2`) encoded quad buffer (`BasicSectionGeometryData`), using pure 32-bit `uvec2` `bitfieldExtract` (16-bit `stateId`).

---

## 3. Ready-to-Paste Prompt for Partner's Claude Agent (Track B — AMD RX 9000 Series)

Partner can copy-paste this exact prompt to his Claude agent on the AMD RX 9070 XT machine:

```markdown
You are executing **Track B (AMD RX 9000 / RDNA 4 Optimization Track)** for `noviux/` in `VaroxF7/AF9`.

### 1. Mandatory First Steps
1. Read all 6 files in `noviux/handoff/`:
   - `noviux/handoff/README.md`
   - `noviux/handoff/01-RESEARCH-AND-AUDIT.md`
   - `noviux/handoff/02-HARDWARE-STRATEGY.md`
   - `noviux/handoff/03-PRODUCT-AND-ARCHITECTURE.md`
   - `noviux/handoff/04-MISSION-ROADMAP.md`
   - `noviux/handoff/05-TWO-TEAM-WORK-SPLIT.md`
2. Sync local `main` with `origin/main` (`3d554ffe`) and create branch `perf/noviux-amd-rdna4`.
3. Respect the **Zero-Conflict File Ownership Matrix** in `noviux/handoff/05-TWO-TEAM-WORK-SPLIT.md` Section 1: only edit Track B files so our branch merges cleanly with Track A (NVIDIA + Geometry/Atlas/P99 + Iris/DH Compat).

### 2. Track B Deliverables (In Order)
1. **Phase 0 RX 9070 XT Hardware Probe & Baseline**:
   - In `Capabilities.java`, remove `testDepthSampler()`'s 22 startup `glFinish()` stalls (**B17**) and log all relevant OpenGL extensions on the RX 9070 XT (`GL_EXT_mesh_shader`, `GL_EXT_shader_atomic_int64`, `GL_ARB_texture_filter_minmax`, `GL_EXT_fragment_shader_barycentric`, `GL_KHR_shader_subgroup_*`, `GL_SUBGROUP_SIZE_KHR`, `GL_MAX_IMAGE_UNITS`).
   - Run an A/B benchmark on RX 9070 XT (`origin/main` `3d554ffe`) comparing `-Dnoviux.gpuprofile=false` vs `true` (`GL_PRIMITIVES_GENERATED` OFF vs ON) and record baseline P50/P99 GPU ms in `noviux/handoff/benchmarks-amd/`.
2. **Depth/Stencil Seeding, 2-Pass Compute SPD Hi-Z & Wave64 Traversal (`B1`, `B3`, `B4`, `B6`, `B7`, `B22c`)**:
   - **B1**: Collapse `AbstractRenderPipeline.initDepthStencil` (`L128-172`) from 3 passes into 1 pass using `setup_stencil_depth.frag` with `GL_DEPTH_TEST` **enabled** (`GL_ALWAYS`, `glDepthMask(true)`), preserving `da739aef`'s `scaleFactor` uniform and `GL_NEAREST` `DEPTH_SAMPLER` — restoring Hi-Z culling behind all vanilla terrain.
   - **B7**: Implement `ComputeHiZBuffer.java` + `shaders/hiz/hiz.comp` (2-pass SPD `GL_R32F`, `<= 6` `image2D` units per pass for NVIDIA compatibility, conservative non-PoT mip-0, full mip chain, exact `glMemoryBarrier`, fixed `getPackedLevels()`).
   - **B3, B4, B6, B22c**: Fix `queue.glsl:39` (`inc = ((index + nodeCount + LOCAL_SIZE - 1) >> LOCAL_SIZE_BITS) - ((index + LOCAL_SIZE - 1) >> LOCAL_SIZE_BITS)`), switch `HierarchicalOcclusionTraverser` + `traversal_dev.comp` + `cmdgen.comp` to `local_size_x = 64` (Wave64) with subgroup atomic aggregation (`subgroupBallot`/`subgroupExclusiveAdd`), guard `P.w <= 0` in `screenspace.glsl`, rewrite `inital3.comp` for subgroup sizes `8/16/32/64` (`warpPrefixSum[32]`), remove dead `glPixelStorei` + duplicate barriers in `HierarchicalOcclusionTraverser`, and replace `NodeCleaner`'s CAS spin-loop with single-pass age-threshold eviction.
3. **32-Bit Float Reverse-Z (`NormalRenderPipeline`) & No-Shader Post / Clouds (`B2`, `B9`, `B10`, `B18`)**:
   - Implement the 13-stage 32-bit Reverse-Z checklist (`01-RESEARCH-AND-AUDIT.md` §3.2) for `NormalRenderPipeline` (including explicit `0..1` Reverse-Z frustum planes in `Viewport.java` and restoring `glClipControl(GL_LOWER_LEFT, GL_NEGATIVE_ONE_TO_ONE)` + `glDepthFunc(GL_LEQUAL)` before `finish()`).
   - Fix **B2** (`glMemoryBarrier` after `ssaoCompute`), **B9** (`GL_LINEAR` sampler for `lodAA` + 5-FLOP depth remap in `blit_texture_depth_cutout.frag`), **B10** (`ssao.comp` `8×8` WG + `invSize` uniform; `SaturationPass` `8×8` in-place compute guarded by `GL_TEXTURE_INTERNAL_FORMAT`; `NoviuxClouds` hoisted `textureSize` + VS ray), and **B18** (`noperspective pass_dh_depth` in `betterclouds_coverage.vsh/.fsh`).
4. **AMD RDNA 4 Geometry & Infinity-Cache Visibility Buffer Backends (`B5`, `B13a`, `B19`)**:
   - **B5 & B19**: Fix quad face winding (`(face & 1u) == 0u`) in `quad_util.glsl` + enable `GL_CULL_FACE` on single-sided opaque quads; replace `modf` + line 135's tile-clamp `discard` in `quads.frag` with `clamp(floor(uv), 0.0, maxTile)`; split Far-Solid LODs ($D > D_{\max,\text{bound}}$, `!useCutout()`) into a zero-`discard`, zero-`depthTex`, `layout(early_fragment_tests) in;` path; re-wire 3D spherical `VanillaCull` into `cmdgen.comp`; fix `translucentGenShader` dispatch count (**B13a**).
   - **`SuperBatchMDICBackend`**: Wave64 compute compaction into 1–6 giant NGG-friendly Super-Batches with dynamically uniform section transforms for RDNA 4 SALU scalarization and pure 32-bit `uvec2` math for VOPD dual-issue.
   - **`DirectVisBufferBackend` + `FusedResolvePass` (No-Shader Mode)**: Rasterize opaque LODs into a 4-byte `R32UI` Visibility Buffer + `D32F` Reverse-Z depth (fits inside RX 9070 XT's 64 MB Infinity Cache), resolved by a single `8×8` compute pass (analytical ray-plane `uv` + `dUV/dx, dUV/dy` -> 1 atlas `textureGrad` per screen pixel + fused SSAO + env fog + world-edge fade + LOD-AA + 5-FLOP depth remap + saturation).
```

---

## 4. Our Execution & Final "Cleanup Crew" Checklist (Track A — Us)

### Part 1: Our Parallel Work (While Partner Runs Track B)
1. Sync `main` with `origin/main` (`3d554ffe`) and branch `perf/noviux-nvidia-and-core`.
2. Build `GlslCompileAndLimitsTest` (headless 1×1 GLFW JUnit shader compiler & binding-limit verifier) + `PerfBenchmarkHarness` + fix **B15** (`TimingStatistics.update()`).
3. Land all Geometry, Atlas, Model & P99 Frame-Pacing fixes on Track A files:
   - **B20** (`RenderDataFactory.Mesher.emitQuad` `auxPos + 1` & `& 31` AABB fix + `SealedCavities`).
   - **B14 & B21** (`ModelTextures` 537 MB → 134.2 MB `256×64` slots + all 5 mip levels `0..4` down to `1×1` + on-demand 2× growth; sparse buffer `!cached.isSparse()` fix).
   - **B12** (32 B `BlockModel` + 4 KB `LightmapLutUbo`).
   - **P99 Overhaul & `IAsyncGeometrySync` Seam** (`AsyncNodeManager` 4 MB in-loop byte budget, 256-quad `AllocationArena`, 8 MB NVIDIA sparse pre-commit, 128 MB stall-free `UploadStream` without `glFinish()`, coalesced `memcpy.comp` **B11**, `SharedIndexBuffer` **B13b**).
4. Build **`MeshShaderBackend`** (`GL_NV_mesh_shader` + `nvBarryCoords` + `ExtMeshShaderDispatch` dynamic JNI loader for `GL_EXT_mesh_shader` + `MeshletGeometryData`).
5. Land **`FastGlStateGuard` (`B8`, `B16`)**, **`ForgeStageFallback`**, **`IrisVoxyRenderPipeline` (`GL_DEPTH32F_STENCIL8` Standard-Z + `B22a/b`)**, and **`DhUniformBridge`** (5 verified `neovis/` rules for Complementary, Bliss, BSL, MakeUp-UltraFast).

### Part 2: Final Integration & Cleanup Crew (After Partner Hands Over Track B)
1. **Merge & Reconcile**:
   - Merge Track B (`perf/noviux-amd-rdna4`) into Track A (`perf/noviux-nvidia-and-core`).
   - Flip `#define ATLAS_ROWS 64.0` and wire the 32-byte `BlockModel` + `LightmapLutUbo` helpers into Track B's `SuperBatchMDICBackend` and `DirectVisBufferBackend` / `FusedResolvePass`.
   - Wire Track B's `ComputeHiZBuffer` (`GL_R32F`) and Far-Solid Early-Z split into our `MeshShaderBackend` and `IrisVoxyRenderPipeline` (Photon `voxy_opaque.glsl`).
   - Wire all backends (`MeshShaderBackend`, `DirectVisBufferBackend`, `SuperBatchMDICBackend`, `CleanMDICBackend`) into `BackendSelector.java` with automatic capability selection, `-Dnoviux.backend` override, and instant runtime fallback.
2. **Code Quality, Lint & Hardening Sweep**:
   - Audit every GL state mutation across Track B's new passes (`ComputeHiZBuffer`, `SuperBatchMDICBackend`, `DirectVisBufferBackend`, `FusedResolvePass`, `SaturationPass`) and ensure `FastGlStateGuard` restores every binding (`GL_DISPATCH_INDIRECT_BUFFER`, image units `0..7`, `glClipControl`, `GL_DRAW_BUFFER0..N`, `GL_PIXEL_UNPACK_BUFFER`, samplers).
   - Verify all shaders pass `GlslCompileAndLimitsTest` (0 warnings/errors, `maxImageUnits <= 8`, `UBO 0..4`, `SSBO 0..5`, `Sampler 0..5`).
   - Check RX 9070 XT Phase 0 extension dump: if Janne's Adrenalin driver exposed `GL_EXT_mesh_shader`, test `ExtMeshShaderDispatch` + `MeshShaderBackend` on AMD too!
3. **Final Verification, Build & PR**:
   - Run full `.\gradlew.bat build --no-daemon`, auto-deploy jar to `Noviux LOD Test/mods/`, verify 0 GL errors and P50/P99 non-regression across No Shaders, Photon, Complementary, and MakeUp-UltraFast, and open the PR.
