# 02 — Hardware-Manufacturer Optimization Strategy (NVIDIA RTX & AMD RX 9000 / RDNA 4)

> Principle: Optimize directly for each manufacturer's real silicon physics and OpenGL 4.6 driver realities — never use cross-API gimmicks that hurt latency or break universal mod/shader compatibility.

---

## 1. NVIDIA RTX (Turing / Ampere / Ada RTX 40 / Blackwell RTX 50 — "CUDA" Architecture)

### 1.1 Why Native GLSL 4.6 Compute + Mesh Shaders — NOT CUDA-OpenGL Interop
- **CUDA-GL interop (`cudaGraphicsGLRegisterBuffer` / `cudaGraphicsMapResources`) loses on real-time rendering**: Mapping/unmapping OpenGL buffers and textures into CUDA forces implicit cross-API pipeline flushes and synchronization stalls every frame, introduces a native `nvcuda.dll` / JNI dependency, breaks AMD/Intel GPUs, and cannot invoke Iris/Neovis GLSL fragment shaders directly.
- **Native GLSL 4.6 Compute & `GL_NV_mesh_shader` execute on the exact same CUDA Cores / Streaming Multiprocessors (SMs)**, compiling directly to identical NVIDIA SASS machine instructions with pure `glMemoryBarrier` coherency, zero cross-API sync overhead, and 100% Iris/Neovis compatibility.
- **RT Cores / Tensor Cores / DLSS (Streamline)**: OpenGL has no hardware ray-tracing pipeline, and NVIDIA Streamline / DLSS supports **DX12 / DX11 / Vulkan ONLY** (no OpenGL backend; win32 external-memory bridging is unsupported and fragile with arbitrary Minecraft mods). **Do not pursue CUDA-GL interop or DLSS in OpenGL.**

### 1.2 Verified NVIDIA OpenGL 4.6 Limits (Measured on Local RTX 4070)
- `gl_SubgroupSize == 32` (**Warp32** lockstep execution)
- `GL_MAX_IMAGE_UNITS = 8` (**hard ceiling** — naive 12-mip single-pass Compute Hi-Z will fail to compile!)
- `MAX_SHARED = 48 KB`, `MAX_FRAGMENT_SSBO = 16`, `MAX_UBO / stage = 14`, `UBO_ALIGN = 256 B`, `SSBO_ALIGN = 16 B`
- Supported extensions (already present in MC 1.20.1's `lwjgl-opengl-3.3.1.jar`): `GL_NV_mesh_shader`, `GL_NV_fragment_shader_barycentric` (`Capabilities.INSTANCE.nvBarryCoords`), `GL_NV_representative_fragment_test`, `GL_ARB_texture_filter_minmax`, `GL_NV_shader_atomic_int64`, `GL_KHR_shader_subgroup_*`.

### 1.3 NVIDIA Tier-1 Signature Backend (`MeshShaderBackend` — `GL_NV_mesh_shader`)
Works identically for **both No-Shader mode AND every Iris/Neovis shader pack** (`voxy_emitFragment`):
1. **Meshlet Granularity**: A/B benchmark **16-quad meshlets** (`64` verts, `32` tris — NVIDIA's recommended 64-vertex SM attribute-block sweet spot) vs **32-quad meshlets** (`128` verts, `64` tris — 1 quad/Warp32 lane, zero divergence).
2. **Task Shader (`local_size_x = 32`)**:
   - Performs per-meshlet frustum, directional-face, and Hi-Z culling using **1-tap `GL_ARB_texture_filter_minmax`** (hardware 2×2 min/max filter) or 4-tap tight coverage.
   - Compacts surviving meshlet IDs via `subgroupBallot` + `subgroupBallotExclusiveBitCount` directly into `taskNV` payload — replacing `prep.comp` + `cullShader` + `cmdgen.comp` + tens of thousands of MDIC `DrawCommand` VRAM writes with **1 `glDrawMeshTasksIndirectCountNV`**.
3. **Mesh Shader (`local_size_x = 32`)**:
   - Unpacks each 8-byte quad **once** using pure 32-bit `uvec2` `bitfieldExtract` (eliminating 4× vertex unpacking and the 75%-idle `(gl_VertexID & 3) == 1` branch!).
   - Reads only `modelData[modelId].faceData[face]` from the compacted **32-byte `BlockModel`** and **4 KB `LightmapLutUbo`**.
   - Emits flat attributes **once per primitive (`perprimitiveNV`)** and 8-bit `gl_PrimitiveIndicesNV` (eliminating `SharedIndexBuffer` and IA bottlenecks).
4. **Barycentric Single-Triangle & Attribute Stripping (`GL_NV_fragment_shader_barycentric`)**:
   - Strip interpolated `out vec2 uv` (vertex export drops 24 B → 16 B `gl_Position` only) and A/B test **`USE_SINGLE_TRI`** (1 oversized triangle per quad clipped cleanly via `gl_BaryCoordNV` = **50% fewer primitives & rasterizer setups**).
5. **NVIDIA No-Shader Optional Competitor (Phase 3)**:
   - Compare `MeshShaderBackend` against `DirectVisBufferBackend` (HW `R32UI` VisBuffer + Fused Resolve, plus optional 1-pass 64-bit `GL_NV_shader_atomic_int64` SW micro-quad rasterizer for ≤2 px quads). `BackendSelector` auto-selects whichever wins on P50/P99.

---

## 2. AMD Radeon RX 9000 Series (RDNA 4 / Navi 48 / `gfx1201`, e.g., RX 9070 XT)

### 2.1 Verified RDNA 4 Silicon Profile & Windows Adrenalin OpenGL Realities
- **Compute & Cache Architecture**: **64 CUs / 32 WGPs / 4,096 Stream Processors** (2× SIMD32/CU; dual-issue FP32 **VOPD** up to 8,192 FP32 ops/clk on eligible instruction pairs), **128 KB LDS per WGP (64 KB/CU, 32 banks)**, **8 MB L2 + 64 MB 3rd-Gen Infinity Cache** (enhanced delta color/depth compression), **4 Shader Engines** with NGG hardware geometry culling and hardware Mesh Shaders, `maxImageUnits = 48`.
- **Dynamic VGPR Allocation (RDNA 4 signature)**: Dynamically allocates/releases VGPR blocks around high-register scopes, dramatically boosting wave occupancy when cold/divergent paths are cleanly isolated (target ≤96 VGPRs/thread in hot loops).
- **Wave32 Hardware vs. Windows OpenGL Wave64**: Although RDNA 4 silicon is natively Wave32, AMD Windows Adrenalin OpenGL defaults compute shaders to **`GL_SUBGROUP_SIZE_KHR = 64` (Wave64)** (`STATUS.md:99`) and OpenGL has no `VK_EXT_subgroup_size_control`.
  - **Mandatory Rule**: Every compute shader MUST use `local_size` = multiple of **64** (`64 / 128 / 256` — fixing `traversal_dev.comp`'s 50% idle lane waste!) and strictly subgroup-size-agnostic GLSL.
- **OpenGL Extension Reality (PROBE IN PHASE 0 — NEVER ASSUME!)**:
  - `GL_EXT_mesh_shader` was merged into the Khronos Registry in Oct 2025 and is supported on **Linux Mesa RadeonSI (RDNA 2–4)** and Zink, but AMD's official Windows OpenGL ICD has historically omitted it (favoring Vulkan/DX12). `GL_ARB_texture_filter_minmax` is also commonly absent on AMD Windows OpenGL, while `GL_EXT_shader_atomic_int64` varies by driver release.
  - **ROCm / HIP & FSR 4**: Neither HIP-OpenGL Windows interop nor FSR 4 (FP8 WMMA, DX12/Vulkan only) is available in OpenGL. Use **pure GLSL 4.6 Compute** for all GPU work and optional **AMD FidelityFX FSR 3.1 compute** (MIT, pure GLSL) for upscaling.

### 2.2 AMD RX 9000 Tier-1 Optimization Stack (Works 100% on Pure OpenGL 4.6 Core!)
1. **Solve the `1.5 ms/Mtri` Baseline First (Phase 0)**:
   - Measure post-`3919acfd` GPU ms **with `GL_PRIMITIVES_GENERATED` OFF** + capture an **AMD RGP** trace so we know exact NGG efficiency, occupancy, VGPR pressure, and barrier bubbles before committing to deep architecture bets.
2. **Primary No-Shader & Shader-Pack Geometry Engine — `SuperBatchMDICBackend` (NGG + SALU + Early-Z)**:
   - **Feed NGG at Full 128–256 Primitive/Group Width**: Compact visible draws in compute into **1–6 giant contiguous SuperBatches** (grouped by Solid vs Cutout + Near-Vanilla vs Distant), passing per-section/run metadata via SSBO instead of breaking NGG waves across 60,000 tiny `baseInstance` MDIC draws!
   - **Enable Hardware Early-Z & Backface Culling**: Fix quad face winding (`GL_CULL_FACE` enabled on single-sided opaque buckets) and split Far-Solid LODs (including solid-baked leaves!) into a zero-`discard`, zero-`depthTex`, `layout(early_fragment_tests) in;` shader.
   - **Exploit RDNA 4 SALU Scalarization & VOPD Dual-Issue**: Keep section origin, `MVP`, and model base pointers dynamically uniform across quad runs (offloads transform setup to dedicated **SALU + Scalar L1**, zero VALU/VGPR cost!) and write branchless 32-bit FMA math (`uvec2` `bitfieldExtract`, no emulated 64-bit shifts) for VOPD pairing + verify via **RGA (`gfx1201`)** for zero scratch spills and high wave occupancy.
   - **Opportunistic `GL_EXT_mesh_shader`**: If Phase 0 detects `GL_EXT_mesh_shader` on Adrenalin Windows (or Linux Mesa RadeonSI), automatically activate `MeshShaderBackend` via dynamic `JNI` function-pointer bindings (zero new LWJGL jars required!).
3. **Primary No-Shader Ultimate Tier (Phase 3) — Infinity-Cache `DirectVisBufferBackend` + Fused Compute Resolve**:
   - **Tier 3A — Hardware-Raster `R32UI` Visibility Buffer + Fused Single-Pass Compute Resolve**:
     - Rasterize opaque LOD geometry into a **4-byte `R32UI` Visibility Buffer** (`(drawId << 14) | quadLocalId`) + **`D32F` Reverse-Z depth** with **zero color writes and zero texture fetches** during rasterization.
     - **Fits completely inside Navi 48's 64 MB 3rd-Gen Infinity Cache!** At `2560×1440`: `R32UI` (14.7 MB) + `D32F` (14.7 MB) = **29.4 MB**; at `5120×1440`: `R32UI` (29.5 MB) + `D32F` (29.5 MB) = **59.0 MB** (stays on-chip with delta compression!).
     - **Fused Single-Pass Compute Resolve (`8×8` WG)**: Shades **strictly 1 winning quad per visible screen pixel** (zero overdraw in the 535 MB `blockModelAtlas`!), computes analytical ray-plane `uv` + `dUV/dx, dUV/dy` (1 divide/ray) for exact `textureGrad`, fuses **SSAO + env fog + world-edge fade + LOD-AA + 5-FLOP depth remap + Saturation** in registers — eliminating `colourSSAOTex`, the separate SSAO pass, `blit_texture_depth_cutout`, and `SaturationPass`!
   - **Tier 3B — Conditional Hybrid Compute SW Micro-Quad Rasterizer (Only if RGP/Nsight proves 2×2 helper-pixel waste still dominates after Tier 3A)**:
     - Routes ≤4×4 px solid quads (~85% of distant 512-chunk quads) through a direct full-32-bit IEEE float Reverse-Z compute rasterizer over compacted `SurvivingQuad[]` (`uvec2 { globalQuadIdx, drawId }`, ~12 MB → 24-bit `compactedQuadId`, **zero tile bins, zero 20-bit Z-fighting, zero tile overflow**):
       - *If `GL_EXT_shader_atomic_int64` / `GL_NV_shader_atomic_int64` exposed*: 1-pass 64-bit `atomicMax((floatBitsToUint(z_rev) << 32) | compactedId)`.
       - *Pure GL 4.6 Core fallback*: 2-pass 32-bit (`atomicMax(depthBuf32, floatBitsToUint(z_rev))` → atomic-free `if (z == depthBuf32) visBuf32 = compactedId`).
     - Large (>4×4 px) and `useCutout()` quads route cleanly to `SuperBatchMDICBackend`.
4. **Strictly Gated Phase 4 R&D — AMD Vulkan Sidecar (`VK_EXT_mesh_shader` + `GL_EXT_memory_object_win32` + `GL_EXT_semaphore_win32`)**:
   - **NOT built by default** (requires bundling `lwjgl-vulkan`, pays cross-API semaphore sync, risks mod/overlay conflicts). **Only** pursued if (a) Adrenalin Windows lacks `GL_EXT_mesh_shader` AND (b) post-Phase 3 RGP traces still prove ≥20% net recoverable GPU time after interop overhead.

---

## 3. Universal GPU Selection & Automatic Fallback Matrix

| Hardware / Driver Tier | No-Shader Primary Backend | Shader-Pack Backend (`voxy.json` / DH) | Automatic Fallback |
|---|---|---|---|
| **NVIDIA RTX 20/30/40/50** (Win/Linux) | `MeshShaderBackend (GL_NV_mesh_shader + nvBarryCoords)` vs `DirectVisBufferBackend` (auto-picked by A/B winner) | `MeshShaderBackend (GL_NV_mesh_shader)` | `SuperBatchMDICBackend` → `CleanMDICBackend` |
| **AMD RX 9000 / RDNA 4 & RDNA 2/3** (Windows Adrenalin) | `DirectVisBufferBackend` + `SuperBatchMDICBackend` (`GL_EXT_mesh_shader` if driver exposes it) | `MeshShaderBackend (GL_EXT_mesh_shader)` if exposed, else `SuperBatchMDICBackend` | `CleanMDICBackend` |
| **AMD RDNA 2/3/4** (Linux Mesa RadeonSI / Zink) | `DirectVisBufferBackend` / `MeshShaderBackend (GL_EXT_mesh_shader)` | `MeshShaderBackend (GL_EXT_mesh_shader)` | `SuperBatchMDICBackend` → `CleanMDICBackend` |
| **Intel Arc / UHD / Older GPUs** | `SuperBatchMDICBackend` (fixed `inital3.comp` for subgroup 8/16!) | `SuperBatchMDICBackend` | `CleanMDICBackend` |

- **Manual Override & Kill Switch**: `-Dnoviux.backend=auto|mesh|visbuf|supermdic|legacy`.
- **Zero-Crash Guarantee**: Any capability probe failure, shader link error, or runtime GL error in a specialized backend logs once and atomically falls back to `CleanMDICBackend` (strict GL 4.6 Core).
