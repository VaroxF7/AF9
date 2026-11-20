# Track B (AMD RX 9000 / RDNA 4) — Status After Session 1 (2026-11-20)

Branch: `perf/noviux-amd-rdna4` (from `origin/main` `99dbd548`, which is `3d554ffe` + this handoff pack; no other `noviux/` change in between).
Hardware: AMD Radeon RX 9070 XT, Adrenalin OpenGL `4.6.0 Core Profile Context 26.11.2.261114`, vendor string `ATI Technologies Inc.`.

Every item below was checked against the live source first. Where the audit and the code disagree, the code wins and the difference is noted.

## Landed (one commit per fix, built, shaders compiled + GPU-tested on the RX 9070 XT, run in game)

| ID | Commit subject | Notes |
|---|---|---|
| Phase 0 | GPU extension/limit probe + `-Dnoviux.gpuprofile.primitives=false` | Probe line `noviux gpu probe:` + full extension list in `latest.log`. The primitives toggle keeps the `GL_TIMESTAMP` stage times so the `GL_PRIMITIVES_GENERATED` A/B has GPU times on both sides (`-Dnoviux.gpuprofile=false` records none). |
| — | Probe static-init fix + AMD vendor detection | `isAmd` was `false` on the RX 9070 XT (vendor `ATI Technologies Inc.`). After B17 it is only logged. |
| B1 | Single-pass vanilla mask depth seed | NEAR depth + stencil 0 where vanilla drew, depth test on with `GL_ALWAYS`, `scaleFactor` + nearest sampler kept. **Plus** a stencil-masked pass after `renderTemporal` that puts FAR back under the mask, so SSAO, the final blit, `NoviuxClouds`, and the shader-pack depth samplers (`vxDepthTex*`) see exactly what they saw before. Without it, clouds would vanish in front of vanilla terrain, because `NoviuxClouds` treats LOD depth < 1 as geometry. |
| — | Camera-plane guard (`screenspace.glsl`) | A node corner with `w <= 0` → full-screen bounds, never Hi-Z culled, always descended. |
| B3 + B6 | Queue dispatch count + 64-wide traversal + per-subgroup atomics | `inc` telescopes to `ceil(total/64)`. Pushes and render-list entries are written at one uniform point at the end of `main()` (subgroup ops only in uniform control flow, which is the AMD driver concern the old `inital3` comments mention). `-Dnoviux.noSubgroupAggregate=true` turns the aggregation off. GPU test: 30 random trials each with and without aggregation; exact counts, exact dispatch size, every node pushed exactly once. |
| B4 | Subgroup-size agnostic prefix sum | GPU test: 20 random trials match the CPU prefix sum (subgroup size 64). |
| B7 + B17 | `ComputeHiZBuffer` (`GL_R32F`, 6 image units/pass) + removal of `testDepthSampler()` | Level 0 keeps the power-of-two size `screenspace.glsl` indexes; each texel now reduces every screen pixel it covers. GPU test vs a CPU reference: every level matches for 1920×1080, 2560×1440, 5120×1440, 3840×2160, 1280×720, 854×480, 33×17, 7×300, 640×1, 1×1. The old `HiZBuffer`, `HiZBuffer2` and raster blit shaders are removed. |
| B2 + B10 | SSAO: post-dispatch barrier, 8×8 groups, size uniform, write-only image | |
| B9 | LOD-AA taps filtered by hand over valid (alpha ≠ 0) texels only | A hardware `GL_LINEAR` sampler would blend the empty texels outside the LOD silhouette into the edge (darkened, semi-transparent rims), which the shader explicitly excludes. |
| B10 | Saturation: in-place 8×8 compute when the main colour texture is `GL_RGBA8` | Other formats keep the copy + draw path. |
| B10 | `NoviuxClouds`: `textureSize` once per pixel, not per DDA step | |
| B18 | `noperspective pass_dh_depth` (Better Clouds coverage) | |
| B5 (part) | `quads.frag`: depthTex test before the atlas read; `clamp(floor(uv))` tile instead of `modf`; `ATLAS_COLS/ATLAS_ROWS` macro | Also validated in the `PATCHED_SHADER` (+ `ALLOW_DERIVATIVES`) variants. |

## Not done, and why

| Item | Reason / what it needs |
|---|---|
| **32-bit Reverse-Z** (13 stages) | Stages 1–2 (projection near/far swap, `glClipControl` bracket around the LOD stages) live in `VoxyRenderSystem`, which Track A owns. The Track B stages (Viewport planes, BoundRenderer/outline bias, initDepthStencil, quads, Hi-Z `min`, screenspace, raster, SSAO, finish, clouds) cannot be enabled or tested without it, and the earlier attempt (`63036629`) broke on exactly this coupling. **Needs:** Track A's `isReverseZ()` hook + projection. `ComputeHiZBuffer(true)` (min reduction) and `depthutils.glsl`'s `USE_REVERSE_Z` are ready for it. |
| **B5 Far-Solid Early-Z split** | A whole program has to drop `discard` (otherwise `early_fragment_tests` writes depth for cut-out holes). That needs a per-section "no cut-out quads" flag, which only the mesher can produce (`RenderDataFactory` / `SectionMeta`, Track A files). **Needs:** a `SectionMeta` flag bit from Track A, then cmdgen can route those sections into a second MDIC list drawn with an early-Z program. |
| **B5 `GL_CULL_FACE` / winding** | cmdgen already culls whole face buckets by camera side per section (`relative.y > -1` etc.). Hardware backface culling only adds anything for sections in the camera's own slab, and double-sided + translucent buckets live in the same MDIC call, so enabling it means splitting the draw lists. Small gain, high risk; not worth it before the SuperBatch rework. |
| **B19 3D spherical VanillaCull in cmdgen** | `VanillaCull` was disconnected in the rebase; re-wiring it means a new uniform from the Forge hook (`ClientHooks`, Track A) into cmdgen. Left for integration. |
| **B13a translucent dispatch count** | The extra workgroups exit on their first instruction (`gl_GlobalInvocationID.x >= translucentDrawCount`): microseconds. Not worth an extra indirect-args path. |
| **NodeCleaner "CAS spin-loop"** | This is upstream Voxy's GPU top-128 eviction sort, run only under VRAM pressure. Replacing it changes the eviction policy (which LODs get unloaded), not a bug fix; it needs a VRAM-pressure test scene to validate. |
| **B22c `glPixelStorei`** | Kept. The code labels them a Mesa workaround (unpack state leaking into buffer clears); they are 5 cheap state calls, not queries. The duplicate barriers were removed. |
| **SuperBatchMDICBackend** | Not started. A new geometry backend (compute compaction + new draw path + shader-pack path) is a multi-week item in the roadmap (Phase 2). It also depends on `BackendSelector` (Track A) for selection/fallback. |
| **DirectVisBufferBackend + FusedResolvePass** | Not started (roadmap Phase 3, weeks 6–8). Depends on Reverse-Z and the SuperBatch path for cut-out quads. |
| **5-FLOP depth remap in the final blit** | The final blit needs the 3D point anyway (fog, edge fade), and MC 1.20.1 puts view bobbing into the projection matrix, so a 1D remap is only exact without bobbing. Saving is about one mat4·vec4 per pixel; skipped. |

## Benchmarks

See [`benchmarks-amd/README.md`](benchmarks-amd/README.md). Summary: 0 GL errors (no shader + Photon). Same-world no-shader A/B: up to −19% LOD triangles drawn in level views and −78% looking down (Hi-Z now culls behind vanilla terrain), `buildDrawCalls` roughly halved, hook GPU time −15% in the north view and unchanged in the raster-bound views (~1.5 ms per million triangles on both builds).

## Cloud session (2026-11-20, night): no GPU, compile- and logic-checked only, every new path off by default

Details and the hardware tests to run: [`TRACK-B-REPORT.md` §7](TRACK-B-REPORT.md#7-cloud-session-results-2026-11-20-night).

| ID | Commit subject | Switch | State |
|---|---|---|---|
| B19 | 3D vanilla-distance cull in cmdgen | `-Dnoviux.vanillaCull=true` | Done; needs an in-game A/B |
| Reverse-Z | 32-bit Reverse-Z, no-shader pipeline, 13 stages | `-Dnoviux.reverseZ=true` | Done; needs an in-game A/B + visual check |
| SuperBatch | `SuperBatchMDICBackend`: 4 compacted batches + fallback | `-Dnoviux.backend=supermdic` | Done; logic-tested on llvmpipe; needs an in-game A/B |
| VisBuffer | `DirectVisBufferBackend` + `FusedResolvePass` (material resolve; post passes not fused yet) | `-Dnoviux.backend=visbuf` | Partial: works end to end as far as can be checked without a GPU; TODO list in the report §7 |
| B13a / NodeCleaner / B22c | Re-checked, no safe win, unchanged (reasons in the report §7.1b) | — | Deferred on purpose |
