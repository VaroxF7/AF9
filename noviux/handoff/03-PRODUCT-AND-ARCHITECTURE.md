# 03 — Product Plan, Modular Architecture, Compatibility & Toolstack

---

## 1. What the Best Outcome Could Be (Quantified Targets)

Grounded in measured baselines (`noviux/STATUS.md:142, 183-185`, local `latest.log`) and hardware limits:

| Scenario / Metric | Current Measured Baseline | Phase 1+2 Target (Bugfixes + Compute Hi-Z + Early-Z + Mesh/SuperBatch) | Phase 3 Stretch Target (+ Infinity-Cache VisBuffer & Fused Resolve) |
|---|---|---|---|
| **AMD RX 9070 XT — Opaque LOD GPU ms** *(no shaders, 512 ch, ~2M tris)* | **~3.1–3.3 ms** *(~1.55 ms/Mtri, measured pre-`3919acfd` with `GL_PRIMITIVES_GENERATED` ON)* | **~0.8–1.5 ms** (**2×–4× faster**) | **~0.35–0.85 ms** (**4×–9× faster**) |
| **AMD RX 9070 XT — Total LOD Hook + Post GPU ms** *(no shaders, 1440p / `5120×1440`)* | **~4.5–6.5 ms** *(1440p)* / **~6.5–9.0 ms** *(`5120×1440`)* | **~1.4–2.4 ms** *(1440p)* / **~2.5–4.0 ms** *(`5120×1440`)* | **~0.8–1.3 ms** *(1440p)* / **~1.8–2.5 ms** *(`5120×1440`)* |
| **NVIDIA RTX 4070 — Total LOD Hook GPU ms** *(no shaders, 1080p–1440p)* | *Phase 0 establishes exact baseline* | **~0.6–1.1 ms** (`GL_NV_mesh_shader` + `nvBarryCoords` + 2-pass SPD Hi-Z + Early-Z) | **~0.4–0.8 ms** (A/B `NVMesh` vs `DirectVisBuffer`) |
| **With Shaders (Photon / Neovis — Secondary)** | **~3.2 ms** LOD hook in 5.4 ms frame (RX 9070 XT, `2558×1401`) | **~1.1–1.7 ms** (NVIDIA `NVMesh` / AMD `EXT_mesh_shader`) or **~1.5–2.2 ms** (AMD `SuperBatchMDIC`) | **~0.9–1.5 ms** (+ broad pack support via `DhUniformBridge`) |
| **CPU Render-Thread Overhead** (`GlStateGuard` ×3, dead queries/updates, dup UBO/barriers) | **~0.55–1.0+ ms/frame** (~600 `glGet*`/frame) | **<0.12 ms/frame** (>80% reduction) | **<0.08 ms/frame** |
| **P99 Frame Pacing & VRAM Efficiency** | 15–50 ms `glFinish()` upload hitches; 1–5 ms 64 MB sparse commits; 40–65% 1024-quad arena waste; 4 MB `BlockModel`; ~60 MB post FBOs at `5120×1440` | Zero `glFinish()` stalls, 8 MB pre-commit, 256-quad arena (+30–50% resident LODs), **2 MB `BlockModel`** | Same + **~30–60 MB framebuffer VRAM saved** (no `colourSSAOTex` or `SaturationPass` copy) |

> **Honest FPS Caveat**: Total in-game FPS speedup depends on Noviux's share of total frame time. In far-LOD no-shader vistas where Noviux is 50–70% of GPU time (e.g., 3.2 ms of 5.4 ms), cutting Noviux from ~4.5 ms → ~1.0 ms yields **~1.8×–2.5× total FPS**. In CPU/entity/vanilla-chunk-bound scenes, total FPS gains are smaller — which is why **per-stage GPU ms (P50 & P99)** is our primary engineering gate.

---

## 2. Proposed Code Architecture (`noviux/`)

```text
noviux/src/main/java/me/cortex/voxy/client/core/
├── gl/
│   ├── Capabilities.java                  # Probe: GL_EXT_mesh_shader (+ dynamic JNI proc loader),
│   │                                      #   GL_NV_mesh_shader, GL_ARB_texture_filter_minmax,
│   │                                      #   GL_EXT/NV_shader_atomic_int64, GL_NV/EXT_barycentric,
│   │                                      #   GL_SUBGROUP_SIZE_KHR, GL_MAX_IMAGE_UNITS, vendor/arch
│   └── FastGlStateGuard.java              # Minimal dirty-tracked DSA state barrier (replaces ~230 glGet* calls;
│                                          #   also guards GL_DISPATCH_INDIRECT_BUFFER, image units 0..7,
│                                          #   glClipControl, GL_PROVOKING_VERTEX, GL_POLYGON_MODE)
├── rendering/
│   ├── RenderProperties.java              # Cleanly separates NormalRenderPipeline (D32F Reverse-Z 0..1)
│   │                                      #   vs IrisVoxyRenderPipeline (D32F Standard-Z)
│   ├── util/
│   │   ├── ComputeHiZBuffer.java          # 2-pass SPD GL_R32F Hi-Z (<=6 image2D/pass for NV maxImageUnits=8,
│   │   │                                  #   conservative non-PoT mip-0, ARB_texture_filter_minmax, full mips)
│   │   ├── LightmapLutUbo.java            # 4 KB UBO updated via 1-WG compute read of MC lightmap (mod-safe)
│   │   └── UploadStream.java              # 128 MB stall-free ring (no glFinish!) + 2 MB reserved uniform ring
│   ├── section/
│   │   ├── IAsyncGeometrySync.java        # Clean seam decoupling AsyncNodeManager from BasicSectionGeometryData
│   │   ├── geometry/
│   │   │   ├── BasicSectionGeometryData.java   # 256-quad (2 KB) AllocationArena + 8 MB proactive sparse commits
│   │   │   └── MeshletGeometryData.java        # Parallel 16 B MeshletHeader SSBO (Morton-ordered in RenderDataFactory)
│   │   └── backend/
│   │       ├── BackendSelector.java            # Auto-capability selection + -Dnoviux.backend + runtime auto-fallback
│   │       ├── CleanMDICBackend.java           # Strict GL 4.6 Core universal fallback
│   │       ├── SuperBatchMDICBackend.java      # AMD RDNA 4 & universal: 1–6 NGG SuperBatches, Far-Solid Early-Z split,
│   │       │                                   #   GL_CULL_FACE fixed winding, 32 B BlockModel, optional USE_SINGLE_TRI
│   │       ├── MeshShaderBackend.java          # Unified GL_NV_mesh_shader (NVIDIA) + GL_EXT_mesh_shader (AMD/Mesa)
│   │       ├── ExtMeshShaderDispatch.java      # Dynamic JNI proc loader for GL_EXT_mesh_shader on LWJGL 3.3.1
│   │       ├── DirectVisBufferBackend.java     # No-Shader Tier 3A (HW R32UI VisBuf) + optional Tier 3B (32b Rev-Z SW)
│   │       └── FusedResolvePass.java           # Single-pass compute: analytical UV/dUV + SSAO + fog + fade + AA + sat
│   ├── hierachical/
│   │   └── ...                            # Fixed queue.glsl, Wave64 local_size_x=64, subgroup atomic compaction,
│   │                                      #   fixed inital3.comp (Wave 8/16/32/64), age-threshold NodeCleaner
│   └── compat/
│       ├── ForgeStageFallback.java        # AFTER_CUTOUT_BLOCKS fallback when Embeddium is absent/replaced
│       └── DhUniformBridge.java           # DH-uniform impersonation (dhDepthTex0/1, dhProjection) for non-voxy packs
└── bench/
    └── PerfBenchmarkHarness.java          # Multi-scene A/B GPU-ms (P50/P99) + PSNR non-regression harness
```

---

## 3. Compatibility Contracts ("Compatible with ANYTHING")

| Mod / Ecosystem | Current Risk / Failure Mode | Hardened Invariant |
|---|---|---|
| **Embeddium / Sodium / Vanilla / Flerovium** | `MixinDefaultChunkRenderer` hard-targets Embeddium; after `ece11d74` rebase, `ClientHooks.onRender` has **no fallback draw** when Embeddium is missing or replaced. | Keep `MixinDefaultChunkRenderer` primary hook; restore `ForgeStageFallback` on `RenderLevelStageEvent.AFTER_CUTOUT_BLOCKS` guarded by `!IrisTerrainPass.drawnThisFrame()`. |
| **Iris / Neovis / Oculus — `voxy.json` Packs (Photon, etc.)** | Contract (`IrisVoxyRenderPipeline.java:166-215`): calls `voxy_emitFragment(VoxyFragmentParameters)` to MRT `opaqueDrawTargets`/`translucentDrawTargets` (up to 32 on Neovis, 16 on Oculus 1.8.0). Reserves **UBO 5, SSBO 10+, Sampler 6+**. Expects Standard-Z. Also `IrisUtil.SHADER_SUPPORT` (`IrisUtil.java:25-33`) currently requires a marker file `config/noviux-iris-shaders.enabled` (missing on fresh instances), and `MixinShaderPackSourceNames` omits `"voxy_taa.glsl"`. | **Binding Ceiling Invariant**: All Noviux backends stay strictly within **UBO `0..4`, SSBO `0..5`, Samplers `0..5`**. Default `IrisUtil.SHADER_SUPPORT = true` (with `-Dnoviux.irisShaders=false` kill switch) and add `"voxy_taa.glsl"` to `MixinShaderPackSourceNames`. Keep Standard-Z `GL_DEPTH32F_STENCIL8` in `IrisVoxyRenderPipeline`. Apply **Far-Solid Early-Z Split** (`layout(early_fragment_tests) in;`, `GL_CULL_FACE` enabled) and `MeshShaderBackend` / `SuperBatchMDICBackend` directly to Photon's `voxy_opaque.glsl` (pure G-buffer bit-packer with no `gl_FragDepth` write), and test `depthTex` before atlas fetch on `voxy_translucent.glsl` (expensive forward PBR water shader). |
| **Iris / Neovis / Oculus — Non-`voxy.json` Packs (Complementary, Bliss, BSL, MakeUp-UltraFast, SEUS)** | **Currently broken on `origin/main`**: falls through to `NormalRenderPipeline`, whose `finish()` blits `gl_FragDepth = 0.99999994 < 1.0` into `depthtex0` and leaves `GL_DRAW_BUFFER1..N` (`colortex1..N`) in an undefined unwritten-MRT state, causing Complementary's `deferred1.glsl` (`depthtex0 < 1.0`) to re-light LOD pixels as unlit vanilla terrain with zero normals/lightmap! | Implement `DhUniformBridge` following the **5 Verified Rules from `neovis/` (`origin/claude/project-thread-v4u8sx`)** below. |
| **ImmediatelyFast / Flywheel / Create / GUI Batchers** | Heavy `GlStateManager` state caching. Current `GlStateGuard` misses `GL_DISPATCH_INDIRECT_BUFFER_BINDING`, image units `0..7`, `glClipControl`, `GL_POLYGON_MODE`, and deleted buffer guards. | `FastGlStateGuard` explicitly restores every GL state Noviux touches (including indirect dispatch, image units, clip control, provoking vertex, polygon mode) and syncs `GlStateManager` mirrors — without 230 synchronous `glGet*` queries. |
| **Zoom / Camera / Portal Mods (`ok_zoomer`, `Zoomify`, `Valkyrien Skies`, `Immersive Portals`)** | `VoxyRenderSystem.computeProjectionMat` (`L458`) calls `gr.getFov(...)` a second time per frame (double-stepping stateful zoom smoothers!) and assumes `near = 0.05`. | Capture FOV once from `ViewportEvent.ComputeFov` (lowest priority) or extract `cot(fov/2)` & aspect directly from `vanillaProjection`, falling back cleanly for oblique/portal projections. |
| **Modded Blocks & Foliage (`DynamicTrees`, `GTCEu`, `Immersive Weathering`, `CullLessLeaves`, `af9-core`)** | `MixinBlockOcclusionCache` (`@At("HEAD")`) shares target with `af9-core:EmbeddiumOcclusionMixin` and `CullLessLeaves`. | Preserve `ModCompat.java` + `SoftwareModelTextureBakery`; coordinate `MixinBlockOcclusionCache` priority with `af9-core` hidden multiblocks and yield cleanly when `CullLessLeaves`/`MoreCulling` is installed. |
| **Modded Framebuffers (`SaturationPass`)** | Blindly binding `image2D` (`rgba8`) on a mod-altered main FBO format causes GL errors or black screen. | Query `GL_TEXTURE_INTERNAL_FORMAT` once per FBO resize; use in-place compute only on compatible sized formats (`GL_RGBA8` / `GL_RGBA16F`), else fall back to existing draw path. |
| **CCVA (`c2me`) / `quantified api`** | Coexists cleanly; if OpenCL density or external Vulkan probes run simultaneously, VRAM budgets share the same pool. | `VramBudget` respects `shaderReserveMb` and monitors free VRAM without causing eviction stalls; keep Phase 4 Vulkan sidecar strictly opt-in/gated. |
| **Honest Compatibility Boundaries** | OpenGL-only ecosystem. | Mods that completely replace OpenGL/Blaze3D (e.g., VulkanMod) cannot share an OpenGL context; OptiFine is unsupported by Embeddium/Neovis. |

### Five Verified Implementation Rules for `DhUniformBridge` (Grounded in `neovis/` Source)
1. **Rule 1 — Never define `DISTANT_HORIZONS` when the active shader pack has a `voxy.json` / `voxy_opaque.glsl` patch**:
   - In `photon_v1.4.zip` (`shaders/include/misc/lod_mod_support.glsl:8-61`), Photon checks `#if defined DISTANT_HORIZONS` *before* `#elif defined VOXY`. Defining `DISTANT_HORIZONS` when `VOXY` is active would hijack Photon away from its native Voxy pipeline.
2. **Rule 2 — Inject `MixinIrisSamplers` at `@At("HEAD")` (matching `MixinMatrixUniforms`) and Do NOT Override `DHCompat.getRenderDistance()` Globally**:
   - In `neovis/`, `ProgramSamplers.Builder` (`ProgramSamplers.java:162-168`) and `ProgramUniforms.Builder` (`ProgramUniforms.java:160-200`) keep the **first** registration per uniform and ignore later duplicates. Because `IrisSamplers.addRenderTargetSamplers` (`L97-98`) registers `"dhDepthTex"`, `"dhDepthTex0"`, and `"dhDepthTex1"` bound to `pipeline.getDHCompat().getDepthTex()` (`-1`), injecting `MixinIrisSamplers` at `@At("HEAD")` lets `VoxySamplers` and `VoxyUniforms` win first registration for `"dhDepthTex*"`, `"dhProjection*"`, `"dhNearPlane"`, `"dhFarPlane"`, and `"dhRenderDistance"`.
   - **Never override `DHCompat.getRenderDistance()` to return LOD distance**: `neovis`'s `ShadowRenderer.java:339, 342, 442` and `MatrixUniforms.java:25-26` use `DHCompat.getRenderDistance()` as the vanilla shadow map orthographic Z near/far range (`[-DHCompat.getRenderDistance(), +DHCompat.getRenderDistance()]`), which would stretch vanilla shadow map Z depth by 256×–512× and destroy shadow precision!
3. **Rule 3 — Restrict `sourceFrameBuffer` DrawBuffers to `GL_COLOR_ATTACHMENT0` and Set `glDepthMask(false)` in `NormalRenderPipeline.finish()` Under Non-`voxy.json` Packs**:
   - When `NormalRenderPipeline.finish()` blits into Iris's terrain G-buffer FBO (`sourceFrameBuffer`), multiple draw buffers (`colortex0..N`) are active while `blit_texture_depth_cutout.frag` only writes `location = 0` (leaving `colortex1..N` undefined per OpenGL 4.6 §17.4.1). Temporarily set `glNamedFramebufferDrawBuffer(sourceFrameBuffer, GL_COLOR_ATTACHMENT0)` (and restore `GL_DRAW_BUFFER0..N` after) and set **`glDepthMask(false)`** during `transformBlitDepth` so `blit_texture_depth_cutout.frag` depth-tests (`GL_LEQUAL`) against `depthtex0` while leaving `depthtex0 == 1.0` on LOD pixels and exposing `fb.getDepthTex().id` via `dhDepthTex` / `dhDepthTex0` / `dhDepthTex1`. (In Complementary's `deferred1.glsl:238-252`, pixels with `depthtex0 == 1.0` and `dhDepthTex < 1.0` preserve `colortex0` and receive Complementary's own atmospheric fog, volumetric clouds, reflections, lightshafts, and TAA!)
4. **Rule 4 — Prepare `frameViewport` in `IrisTerrainPass.onBeginLevelRendering()` for `DhUniformBridge` Packs**:
   - Extend `IrisTerrainPass.java:63, 128-133` so `frameViewport` is updated at `beginLevelRendering` whenever `handlesCurrentPipeline() || DhUniformBridge.isActive()`, guaranteeing current-frame `dhProjection` / `dhProjectionInverse` / `dhPreviousProjection` across all composite passes.
5. **Rule 5 — Set `dhNearPlane = VoxyRenderSystem.getVanillaRenderDistance()` (Not `16.0f`)**:
   - `MakeUp-UltraFast-9.3e.zip` (`shaders/common/solid_blocks_fragment.glsl:44`) dither-discards vanilla `gbuffers_terrain` blocks between `dhNearPlane` and `far` when `DISTANT_HORIZONS` is defined; setting `dhNearPlane` to the vanilla render distance prevents MakeUp from dither-discarding near vanilla chunks.

---

## 4. Profiling, Analysis & Non-Regression Toolstack

### Verified LWJGL 3.3.1 (`lwjgl-opengl-3.3.1.jar`) Binding Matrix
- **Direct Java classes & `GLCapabilities` fields present in `lwjgl-opengl-3.3.1.jar`**:
  - `org.lwjgl.opengl.NVMeshShader` (`glDrawMeshTasksNV`, `glDrawMeshTasksIndirectNV`, `glMultiDrawMeshTasksIndirectNV`, `glMultiDrawMeshTasksIndirectCountNV`, `GL_MESH_SHADER_NV = 0x9559`, `GL_TASK_SHADER_NV = 0x955A`) + `cap.GL_NV_mesh_shader`
  - `org.lwjgl.opengl.ARBTextureFilterMinmax` (`GL_TEXTURE_REDUCTION_MODE_ARB = 0x9366`) + `cap.GL_ARB_texture_filter_minmax` + `cap.GL_EXT_texture_filter_minmax`
  - `org.lwjgl.opengl.KHRShaderSubgroup` (`GL_SUBGROUP_SIZE_KHR = 0x9532`) + `cap.GL_KHR_shader_subgroup`
  - `org.lwjgl.opengl.NVRepresentativeFragmentTest` + `cap.GL_NV_representative_fragment_test`
  - `cap.GL_NV_fragment_shader_barycentric`, `cap.GL_NV_shader_atomic_int64`, `cap.GL_AMD_shader_trinary_minmax`
  - `org.lwjgl.opengl.ARBSparseBuffer`, `ARBSparseTexture`, `AMDSparseTexture`, `EXTMemoryObject`, `EXTMemoryObjectWin32`, `EXTSemaphore`, `EXTSemaphoreWin32`
- **Post-3.3.1 extensions loaded dynamically via `glGetStringi(GL_EXTENSIONS, i)` + `GL.getFunctionProvider().getFunctionAddress(...)`**:
  - `GL_EXT_mesh_shader` (`glDrawMeshTasksEXT`, `glDrawMeshTasksIndirectEXT`, `glMultiDrawMeshTasksIndirectEXT`, `glMultiDrawMeshTasksIndirectCountEXT`)
  - `GL_EXT_shader_atomic_int64` & `GL_EXT_fragment_shader_barycentric` (GLSL extensions; probe via `glGetStringi` + `testShaderCompilesOk`).

### Hardware-Manufacturer Profilers
- **NVIDIA RTX**:
  - **NVIDIA Nsight Graphics** (GPU Trace & Shader Profiler): SM warp occupancy, execution efficiency (quantifies `(gl_VertexID & 3)==1` 25% warp cliff), long scoreboard stalls, L1/L2 hit rates, Task/Mesh shader throughput.
  - **NVIDIA Nsight Systems**: CPU render-thread stalls, `GlStateGuard` sync points, `UploadStream` / `glBufferPageCommitmentARB` hitches.
- **AMD RX 9000 / RDNA 4 (`gfx1201`)**:
  - **AMD Radeon GPU Profiler (RGP)** *(via Radeon Developer Panel)*: Wave64/Wave32 occupancy, NGG primitive group efficiency vs peak, Dynamic VGPR pressure (target ≤96 VGPRs/thread), 64 MB Infinity Cache & L2 hit rates, barrier bubbles.
  - **AMD Radeon GPU Analyzer (RGA)** (`rga -s opengl --asic gfx1201`): Offline ISA disassembly verifying 32-bit `v_bfe_u32` (no emulated 64-bit shifts), SALU scalarization (`s_load` vs `v_load`), VOPD dual-issue pairing, VGPR count, and zero scratch spills.
  - **AMD Radeon Memory Visualizer (RMV)**: VRAM layout, sparse allocations, and fragmentation.

### Cross-Vendor Validation & Automated CI
- **Headless GLFW JUnit Gate (`GlslCompileAndLimitsTest` in `noviux/src/test/java/`)**:
  - Uses `lwjgl-glfw-3.3.1` + `lwjgl-opengl-3.3.1` (already on the Gradle test classpath) to create a hidden (`GLFW_VISIBLE = GLFW_FALSE`) 1×1 OpenGL 4.6 Core context during `./gradlew test`:
    1. Dumps the full GPU extension & limit matrix in ~2 seconds without launching Minecraft; and
    2. Compiles, links, and validates every Noviux shader permutation against the real GPU driver compiler and enforces hard binding budgets (`maxImageUnits <= 8`, `SSBO <= 16`, `UBO <= 14`, and Iris reserved slots `UBO 0..4`, `SSBO 0..5`, `Sampler 0..5`) on every build.
- **NVIDIA FrameView** (`C:\Program Files\NVIDIA Corporation\FrameView\`): Installed locally for unperturbed frame-time, P99 / 1% low FPS, and GPU power/utilization logging.
- **RenderDoc**: Frame captures, depth/stencil/Hi-Z mip inspection, SSBO/indirect buffer verification (pass `-Dnoviux.forceSparseGeometry=false` on NVIDIA per `BasicSectionGeometryData.java:51`).
- **Offline GLSL Validator (`GlslCheck`)**: Extend Gradle tests with `glslangValidator` / Mesa `llvmpipe` compile checks validating every backend shader permutation against **NVIDIA limits** (`maxImageUnits=8`, `SSBO=16`, `UBO=14`, `shared=48 KB`) and **AMD limits** on every build.
- **Deterministic In-Mod Benchmark Harness** (extending `Autotest.java`):
  - **5 locked camera views**: (1) Dense forest horizon (cutout/leaves), (2) 512-chunk alpine vista (raw distant quad density), (3) Ocean/river biome border (translucent/water), (4) Behind vanilla mountain/underground (Hi-Z vanilla occlusion test), (5) High-speed creative/Elytra flight (P99 upload & traversal stress).
  - 300 warmup + 300 timed frames per view, exporting CSV: Avg FPS, **P50/P95/P99/P99.9 frame ms**, per-stage GPU ms (**timestamp-only — NO `GL_PRIMITIVES_GENERATED` during timed runs!**; triangle counts read from `cmdgen` SSBO stats separately), CPU ms (`guardCapture`, `guardRestore`, `upload`), and automated screenshot PSNR check.
  - **Strict Non-Regression Gate**: **Zero PR merges** unless P50 & P99 GPU/CPU ms improve or match baseline on **both RTX 4070 and RX 9070 XT** (No Shaders + Photon), with **0 GL errors** and verified visual parity.
