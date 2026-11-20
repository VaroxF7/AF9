# 04 — Phased Mission Roadmap, Phase 0 Runbook & Open Items

> **Rule #1 ("Performance Must Improve and Never Decrease")**: Every phase ends with a mandatory A/B benchmark gate across all 5 locked scenes on **both NVIDIA RTX 4070 and AMD RX 9070 XT** (No Shaders first, Photon second). Any optimization that regresses either GPU or fails PSNR/GL-error checks is reverted or gated behind vendor capabilities.

---

## Phase 0 — Sync, Hardware Probe & Ground-Truth Baseline (1–2 Days)

### Tasks
1. **Sync Repository**: Fast-forward local `main` to `origin/main` (`3d554ffe`), inheriting commits `3919acfd` (GPU query gating) and `da739aef` (Photon TAAU depth scaling). Create feature branch `perf/noviux-phase0-baseline`.
2. **Runtime Capability & Extension Probe (RTX 4070 + RX 9070 XT)**:
   - Log full `glGetStringi(GL_EXTENSIONS, i)` filtered for key extensions + limits on both GPUs:
     - `GL_EXT_mesh_shader`, `GL_NV_mesh_shader`
     - `GL_EXT_shader_atomic_int64`, `GL_NV_shader_atomic_int64`
     - `GL_ARB_texture_filter_minmax`
     - `GL_NV_fragment_shader_barycentric`, `GL_EXT_fragment_shader_barycentric`
     - `GL_KHR_shader_subgroup_basic/arithmetic/ballot/clustered/vote`
     - `GL_SUBGROUP_SIZE_KHR`, `GL_MAX_IMAGE_UNITS`, `GL_MAX_SHADER_STORAGE_BUFFER_BINDINGS`
   - Verify exact LWJGL 3.3.1 class presence (`NVMeshShader`, `ARBTextureFilterMinmax`, `NVFragmentShaderBarycentric`) vs. dynamic JNI proc pointers needed for `GL_EXT_mesh_shader`.
3. **Solve the RX 9070 XT `1.5 ms/Mtri` Mystery**:
   - Run clean timestamp-only A/B benchmark on RX 9070 XT comparing **`GL_PRIMITIVES_GENERATED` OFF vs ON** (remember `3919acfd` gated it off *after* the Nov 15 profiling!).
   - Capture 1 **AMD RGP** trace (RX 9070 XT) + 1 **Nsight Graphics GPU Trace** (RTX 4070) + 1 **RenderDoc** capture on No-Shader & Photon scenes.
4. **Lock Baseline Benchmark CSVs**:
   - Build deterministic 5-scene `PerfBenchmarkHarness` (extending `Autotest.java`), ensuring SeedGen is idle during render benchmarks, and save ground-truth P50/P95/P99 GPU & CPU ms CSVs + reference screenshots.

### Exit Gate
- Full extension matrix known for both RTX 4070 and RX 9070 XT.
- Exact post-`3919acfd` bottleneck breakdown verified by RGP & Nsight Graphics.

---

## Phase 1 — Universal Critical Bugfixes, Sync Cleanup & Compute Hi-Z (Weeks 1–2)
*High-certainty wins across ALL GPUs, both No-Shader and With-Shaders, zero architectural risk.*

### Work Items
1. **Fix B1 (`AbstractRenderPipeline.initDepthStencil`)**: Collapse 3 fullscreen passes → **1 pass** (`setup_stencil_depth.frag`, `GL_DEPTH_TEST` enabled, `GL_ALWAYS`, `glDepthMask(true)`, preserving `da739aef`'s `scaleFactor` + `GL_NEAREST`). **Restores Hi-Z culling behind all vanilla terrain!**
2. **Fix B2, B3, B4, B6, B11, B13, B15, B17, B20, B21, B22**:
   - `NormalRenderPipeline.java`: add missing `glMemoryBarrier` after `ssaoCompute`.
   - `queue.glsl:39`: fix dispatch-explosion bug (`inc = ((index + nodeCount + LOCAL_SIZE - 1) >> BITS) - ((index + LOCAL_SIZE - 1) >> BITS)`).
   - `inital3.comp`: subgroup-size-agnostic rewrite supporting Intel `8/16`, NVIDIA `32`, AMD `64` (`warpPrefixSum[32]`, uniform subgroup control flow).
   - `HierarchicalOcclusionTraverser` + `traversal_dev.comp` + `cmdgen.comp`: switch `LOCAL_WORK_SIZE_BITS = 6` (`local_size_x = 64` for AMD Wave64), compact atomics via `subgroupBallot`/`subgroupExclusiveAdd`, guard `P.w <= 0` in `screenspace.glsl`, remove 5 dead `glPixelStorei` calls and 2 duplicate `glMemoryBarrier` calls (**B22**).
   - `RenderDataFactory.java:198-225, 1769-1776` (**B20**): fix `Mesher.emitQuad` normal-axis upper bound to `Math.max(..., auxPos + 1)` and mask `& 31` when packing `aabb` so flat ocean/terrain sections never underflow `(max - min - 1) = -1` (`-1 << 20 = 0xFFF00000`).
   - `RenderResourceReuse.java:138` (**B21**): only add `cached.size()` to `freeNow` when `!cached.isSparse()`.
   - `TimingStatistics.java` / `VoxyRenderSystem.java:358` (**B15**): call `TimingStatistics.update()` once per frame at the end of `renderOpaque()`.
   - `MixinShaderPackSourceNames.java` & `IrisVoxyRenderPipelineData.java:506` & `IrisUtil.java:25-33` (**B22**): add `"voxy_taa.glsl"`, bind sampler `0` when `ts.sampler == -1`, and default `IrisUtil.SHADER_SUPPORT = true`.
   - `memcpy.comp`: switch to coalesced grid-stride copy.
   - `MDICSectionRenderer`: fix `translucentGenShader` dispatch count, eliminate duplicate `uploadUniformBuffer` (`L243`), fold 1-thread `prep.comp`, prune redundant `glMemoryBarrier` calls.
   - `SharedIndexBuffer.generateQuadIndicesInt`: fix `* 2` → `* 4` byte allocation.
   - Re-enable `SealedCavities.hideSealedCavities()`, re-wire `VanillaCull` using **3D spherical distance** (`dot(far, far) <= vanillaCullRadiusSq`, **B19**), replace CAS spin-loop in `NodeCleaner` with single-pass age-threshold eviction.
3. **Fix B7 & B17 (`ComputeHiZBuffer` & Startup `testDepthSampler` Stall)**: Replace 12-pass raster `HiZBuffer` with **2-pass SPD `ComputeHiZBuffer`** (`GL_R32F`, ≤6 `image2D`/pass for NVIDIA `maxImageUnits=8`, conservative non-PoT mip-0, `GL_ARB_texture_filter_minmax` fast path, fixed `getPackedLevels()`, full mip pyramid, exact barriers) and remove `Capabilities.testDepthSampler()`'s 22 startup `glFinish()` stalls on AMD (**B17**).
4. **Fix B8, B14, B16, B18 (CPU/GL Overhead, 537 MB → 134 MB Atlas & Compat)**:
   - Right-size `ModelTextures` (**B14**) from `256×256` (`537 MB`, 4 mip levels `0..3`) to `256×64` slots (`12288×2048` = **134.2 MB**, saving **402.7 MB** VRAM, with 5 complete mip levels `0..4` down to `1×1` and on-demand 2× row growth via `glCopyImageSubData`) across `RenderResourceReuse.java:38-40`, `MipGen.java:107`, `ModelFactory.java:435`, `VramBudget.java:24`, and `quads.frag:67-68, 112, 116`.
   - Replace 230-query `GlStateGuard` across all call sites with `FastGlStateGuard` (explicitly saving/restoring indirect dispatch, image units `0..7`, `glClipControl`, `GL_PROVOKING_VERTEX`, `GL_POLYGON_MODE`, and unbinding `GL_PIXEL_UNPACK_BUFFER = 0` to prevent PBO crashes in `ModelFactory.processUploads()`, **B16**).
   - Remove the 12 duplicate `glGetInteger*` queries and invalid `glBlendFunc(0, 0)` in `VoxyRenderSystem.renderOpaque()` (**B16**), unconditional `IrisTerrainPass.fbStage()` queries, dead `GPUTiming.INSTANCE` queries, dead `WaterColumns.update()` / `SeamFade.update()` / disconnected `WaterTintMap`, and redundant `UploadStream` buffer-update barriers.
   - Restore `ForgeStageFallback` (`AFTER_CUTOUT_BLOCKS`) for non-Embeddium compat; replace `gr.getFov()` in `VoxyRenderSystem.computeProjectionMat` with `BetterClouds.buildOwnProjection`'s analytical column-norm extraction (`sx`, `sy`) and qualify `noperspective out/in float pass_dh_depth` in `betterclouds_coverage.vsh/.fsh` (**B18**).
5. **Fix B9 & B10 (No-Shader Post & Clouds)**:
   - `ssao.comp`: `8×8` WG + `invSize` uniform + `GL_WRITE_ONLY`.
   - `blit_texture_depth_cutout.frag`: `GL_LINEAR` sampler object for `lodAA` + interpolated view ray + 5-FLOP 1D depth remap.
   - `SaturationPass`: `8×8` in-place compute (`imageLoad`/`imageStore`, guarded by `GL_TEXTURE_INTERNAL_FORMAT` check).
   - `NoviuxClouds`: hoist `textureSize(uClouds, 0)` out of DDA loop + VS ray interpolation.

### Exit Gate
- Beat Phase 0 P50 & P99 GPU/CPU ms on both RTX 4070 & RX 9070 XT (No Shaders + Photon); Hi-Z occlusion verified in RenderDoc behind vanilla mountains; 0 GL errors; PSNR pass.

---

## Phase 2 — Geometry Pipeline Modernization, 32-Bit Reverse-Z, P99 Hardening & Hardware Backends (Weeks 3–5)

### Work Items
1. **Shared Geometry & Shader Modernization**:
   - Compact `BlockModel` 64 B → **32 B** (`(flagsA & 0xFF) | (customId << 8)`), load only `modelData[modelId].faceData[face]`.
   - Unify `quad_format.glsl` to pure 32-bit `uvec2` `bitfieldExtract` (fixing line 65's 20-bit bug & removing 64-bit shift penalties).
   - Replace VS `texture(lightSampler, ...)` with 4 KB `LightmapLutUbo` + branchless face shading.
   - Fix quad face winding (`(face & 1u) == 0u`) and re-enable `GL_CULL_FACE` for single-sided opaque buckets.
   - **Far-Solid Early-Z Split & `modf` UV Fix**: Separate LOD sections whose closest AABB corner exceeds $D_{\max,\text{bound}} = \sqrt{(R + 17\sqrt{2})^2 + (R + 17)^2}$ (and `!useCutout()`, including solid-baked leaves — tagged in `SectionMeta`) into a pure `layout(early_fragment_tests) in;` shader (**zero `depthTex` fetch, zero `discard`** via `clamp(floor(uv), 0.0, maxTile)` replacing `modf` + line 135's tile-clamp `discard`, works in both `NormalRenderPipeline` and `IrisVoxyRenderPipeline` `voxy_opaque.glsl`!); reorder near-border & translucent shaders to check `depthTex` before `blockModelAtlas` fetch.
2. **P99 Frame-Pacing Overhaul**:
   - Refactor `AsyncNodeManager` around `IAsyncGeometrySync`.
   - Shrink `AllocationArena` granularity 1,024 quads (8 KB) → **256 quads (2 KB)** (~30–50% higher VRAM efficiency).
   - Byte-budgeted `AsyncNodeManager` drain (4 MB/frame cap checked *inside* loop).
   - Stall-free 128 MB `UploadStream` + 2 MB reserved uniform sub-ring (defer geometry overflow instead of `glFinish()`).
   - 8 MB proactive sparse page pre-commits on NVIDIA; batched TLN clears.
3. **32-Bit Float Reverse-Z (`NormalRenderPipeline`)** + **`GL_DEPTH32F_STENCIL8` Standard-Z (`IrisVoxyRenderPipeline`)**:
   - Implement all 13 stages in [01-RESEARCH-AND-AUDIT.md](01-RESEARCH-AND-AUDIT.md#32-complete-13-stage-checklist-for-32-bit-reverse-z-no-shader-mode).
   - Verify zero clipped far trees and zero snow/ice z-fighting across 64–512 chunks in RenderDoc.
4. **Hardware-Targeted Geometry Backends**:
   - **`SuperBatchMDICBackend` (AMD RX 9000 & Universal Fast Path)**: Compute-compact visible draws into **1–6 giant NGG-friendly SuperBatches** with dynamically uniform section transforms for RDNA 4 SALU scalarization; A/B test `USE_SINGLE_TRI` on far LOD≥1 quads; verify VGPRs/VOPD/zero scratch spills in **RGA (`gfx1201`)**.
   - **`MeshShaderBackend` (NVIDIA RTX `GL_NV_mesh_shader` + AMD/Mesa `GL_EXT_mesh_shader` if exposed)**: Wire `IUsesMeshlets` + Morton-ordered `MeshletGeometryData` (A/B 16-quad vs 32-quad meshlets); Warp32 Task+Mesh + `perprimitiveNV` + `GL_NV_fragment_shader_barycentric` (`nvBarryCoords`) attribute stripping & single-triangle A/B.

### Exit Gate
- Side-by-side A/B of `CleanMDIC` vs `SuperBatchMDIC` vs `MeshShader` on both RTX 4070 & RX 9070 XT (No Shaders + Photon); Nsight & RGP confirm Early-Z, high occupancy, zero P99 flight stutters.

---

## Phase 3 — No-Shader Ultimate Tier: Infinity-Cache Visibility Buffer & Fused Compute Resolve (Weeks 6–8)

### Work Items
1. **Tier 3A — `DirectVisBufferBackend` (HW `R32UI` Visibility Buffer + `FusedResolvePass`)**:
   - Rasterize opaque LODs into `R32UI` (`(drawId << 14) | quadLocalId`, 14.7 MB @ 1440p / 29.5 MB @ `5120×1440` — resident inside Navi 48's **64 MB Infinity Cache**) + `D32F` Reverse-Z with zero color/texture work during rasterization.
   - `FusedResolvePass` (`8×8` compute): 1 atlas `textureGrad` per visible screen pixel using analytical ray-plane `uv` + `dUV/dx, dUV/dy` (1 divide/ray), fusing **SSAO + env fog + world-edge fade + LOD-AA + 5-FLOP depth remap + Saturation** into one pass (eliminating `colourSSAOTex`, separate SSAO pass, `blit_texture_depth_cutout`, and `SaturationPass`!).
2. **Tier 3B (Conditional on RGP/Nsight Proof) — Hybrid Compute SW Micro-Quad Rasterizer**:
   - **Only** build if RGP/Nsight after Tier 3A proves 2×2 pixel-quad helper inefficiency still consumes significant GPU time on distant 1–4 px quads.
   - Full 32-bit IEEE float Reverse-Z over compacted `SurvivingQuad[]` (`uvec2 { globalQuadIdx, drawId }`, zero tile bins, zero overflow): 1-pass 64-bit `atomicMax` where `GL_EXT/NV_shader_atomic_int64` exists, or 2-pass 32-bit GL 4.6 Core fallback; large/cutout quads routed to `SuperBatchMDICBackend`.

### Exit Gate
- Must decisively beat Phase 2 on RX 9070 XT (and A/B compete against `NVMesh` on RTX 4070) across all 5 views including `5120×1440`, with zero water/leaf/cloud/seam artifacts.

---

## Phase 4 — Shader-Pack Ecosystem, Optional Cross-Vendor Upscaling & Gated R&D (Weeks 9–10+, Secondary)

1. **Broad Shader-Pack Optimization & Compatibility**:
   - Inspect `neovis/` source (remote branch `origin/claude/project-thread-v4u8sx`) for exact `IrisRenderingPipeline`, `ProgramSet`, and `dhDepthTex*` hooks.
   - Validate `MeshShaderBackend` (NVIDIA + AMD/Mesa `EXT_mesh_shader`) and `SuperBatchMDICBackend` across **Photon, Complementary, Bliss, and BSL**.
   - Implement `DhUniformBridge` (`dhDepthTex0/1`, `dhProjection`, `dhNearPlane`/`dhFarPlane`) for non-`voxy.json` packs + safe fallback for legacy packs.
   - Evaluate opt-in deferred `voxy_emitFragment` VisBuffer resolve *only* for packs passing static `opaquePatchData` safety verification (no `gl_FragDepth` mutation).
2. **Optional Cross-Vendor Upscaling**:
   - Clean, self-contained GL 4.6 compute **AMD FidelityFX FSR 3.1** (MIT) toggle for ultrawide `5120×1440` and heavy shader-pack users.
3. **Strictly Gated R&D**:
   - **AMD Vulkan Sidecar (`VK_EXT_mesh_shader` + Win32 external memory/semaphore interop)**: **Only** pursue if Adrenalin Windows lacks `GL_EXT_mesh_shader` AND post-Phase 3 RGP proves ≥20% net recoverable GPU time after cross-API sync & `lwjgl-vulkan` packaging.
   - *(Non-Render Optional)*: Offload SeedGen CPU noise/column generation (`77.8 ms/chunk` in local `latest.log`) to async cross-vendor **GLSL Compute Shaders** throttled outside render frame budgets.

---

## Open Verification Items for Next Session
1. **RX 9070 XT live OpenGL extension dump** (`GL_EXT_mesh_shader`, `GL_EXT_shader_atomic_int64`, `GL_ARB_texture_filter_minmax`, `GL_EXT_fragment_shader_barycentric`, `GL_SUBGROUP_SIZE_KHR`).
2. **RX 9070 XT post-`3919acfd` A/B measurement** (`GL_PRIMITIVES_GENERATED` OFF vs ON) + first RGP trace.
3. **RTX 4070 clean baseline GPU-ms breakdown** (SeedGen idle, No Shaders + Photon) + first Nsight Graphics trace.
4. **Check RGA CLI availability** (`rga -s opengl --asic gfx1201`) on AMD test PC for offline ISA verification.
5. **Inspect `neovis/` remote branch (`origin/claude/project-thread-v4u8sx`)** & active CurseForge shader packs before implementing Phase 4's `DhUniformBridge`.
6. **Empirical A/B tests** (never enable blindly): `USE_SINGLE_TRI` fragment-cost tradeoff under heavy shader packs; Hi-Z `floor(log2)-1` vs `ceil(log2)` culling tightness; 16-quad vs 32-quad meshlet size on NVIDIA.
