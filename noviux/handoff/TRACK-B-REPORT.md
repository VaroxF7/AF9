# Track B Report: AMD RX 9000 / RDNA 4 (Session 1, 2026-11-20)

Branch `perf/noviux-amd-rdna4`, PR [#170](https://github.com/VaroxF7/AF9/pull/170) (open, **not merged**). Branched from `origin/main` `99dbd548`, which is `3d554ffe` plus the handoff pack. No other `noviux/` change sits between them.
Tested on: AMD Radeon RX 9070 XT, Adrenalin OpenGL 26.11.2 (vendor string `ATI Technologies Inc.`, compute subgroup size 64).
Details per fix: [`TRACK-B-STATUS.md`](TRACK-B-STATUS.md). Raw numbers: [`benchmarks-amd/`](benchmarks-amd/README.md).

---

## 1. What is done

One commit per fix. Each was checked against the live source first; where the audit was wrong, the code won (see the notes).

| ID | Change | How it was verified |
|---|---|---|
| Phase 0 | Startup log: the extensions and limits the backends branch on, plus the full extension list. `-Dnoviux.gpuprofile.primitives=false` keeps the GPU stage times but drops the `GL_PRIMITIVES_GENERATED` query. | In game (log lines `noviux gpu probe:` / `noviux gl extensions`) |
| — | AMD detection fixed: `isAmd` was `false` on the RX 9070 XT (vendor string "ATI Technologies Inc."). | In game |
| B1 | Vanilla terrain mask: 3 passes → 1, depth test on, so **Hi-Z now culls LOD behind vanilla terrain**. A second, stencil-masked pass after the culling puts FAR depth back, so SSAO, the final blit, `NoviuxClouds` and shader-pack depth samplers see exactly what they saw before. Without it, clouds would vanish in front of vanilla terrain. | In game, no shader + Photon |
| — | `screenspace.glsl`: a node with a corner behind the camera (`w <= 0`) is never Hi-Z culled and always descended into. | Compiled on AMD |
| B3 | Traversal indirect dispatch = exactly `ceil(nodes/64)`, not one workgroup per pushing thread. | GPU test: 60 random trials, exact counts |
| B6 | Traversal 64 wide (Wave64); child pushes and render-list entries aggregated per subgroup at one uniform point. `-Dnoviux.noSubgroupAggregate=true` turns the aggregation off. Duplicate barriers removed. | GPU test (with and without aggregation) |
| B4 | Translucency prefix sum works for any subgroup size, 8 to 64 (Intel was broken). | GPU test: 20 trials vs the CPU |
| B7 | New `ComputeHiZBuffer` + `hiz.comp`: `GL_R32F`, 6 image units per pass (NVIDIA limit 8), conservative level 0 on non-power-of-two screens. It replaces the 10–12 pass raster Hi-Z. | GPU test: every level matches a CPU reference at 10 screen sizes up to 5120×1440 |
| B17 | `testDepthSampler()` removed (22 `glFinish` stalls at startup and a fatal exception on AMD); old `HiZBuffer`/`HiZBuffer2` deleted. | — |
| B2 | Memory barrier after the SSAO compute dispatch (was a data race). | In game |
| B10 | SSAO 8×8 workgroups with a size uniform; saturation is an in-place compute pass when the colour target is RGBA8 (other formats keep the old path); clouds read `textureSize` once per pixel. | Compiled on AMD + in game |
| B9 | LOD anti-aliasing taps really filter now: by hand, over valid texels only. A hardware `GL_LINEAR` sampler would have blended the empty pixels outside the LOD edge in. | Compiled on AMD + in game |
| B18 | Better Clouds LOD depth `noperspective`. | Compiled on AMD |
| B5 (part) | `quads.frag`: the bounding-depth test runs before the expensive atlas read; `clamp(floor(uv))` instead of `modf` (no atlas bleed, no edge discard); `ATLAS_COLS/ATLAS_ROWS` macro (default 256). | Compiled on AMD incl. shader-pack variants; in game |

**Results (same world, no shader, `main` vs branch back to back):** 0 GL errors everywhere.

| | Change vs `main` |
|---|---|
| LOD triangles drawn | −19% north, −12% west, −78% looking down |
| `buildDrawCalls` cost | about half |
| LOD GPU time | −15% north; unchanged in the heavy east/south views |

The heavy views cost ~1.5 ms per million triangles on both builds: drawing the triangles is the bottleneck, and these fixes don't touch it.

---

## 2. What is not done yet (started or partly done)

| Item | State |
|---|---|
| **B5 Far-Solid Early-Z split** | Only the reorder above. The real split (a no-`discard` early-Z program for far, cut-out-free sections) **needs a per-section "no cut-out quads" flag** from the mesher. |
| **B5 `GL_CULL_FACE` / winding fix** | Not done on purpose. cmdgen already culls whole face buckets by camera side; hardware culling would only help sections in the camera's own slab, and it needs the MDIC draw lists split. Small gain, high risk; revisit with SuperBatch. |
| **`GL_PRIMITIVES_GENERATED` A/B** | The switch exists, but there is no clean result yet: those runs ran while LOD was still streaming in. |
| **Benchmarks** | One clean back-to-back pair. No RGP trace, no 5-scene harness (that is Lucai's `PerfBenchmarkHarness`). |

## 3. What has not started at all

> **2026-11-20, evening:** handed to a **cloud session** (Janne's PC was shutting down). It continues on this branch with Reverse-Z, `SuperBatchMDICBackend`, `DirectVisBufferBackend` + `FusedResolvePass`, B19, and a second look at B13a / NodeCleaner / B22c. A cloud machine has no RX 9070 XT, and probably no GPU, so its work is compile- and logic-checked only. Everything it adds is behind switches that are **off by default**, and the hardware tests are listed in section 7 for whoever has the GPU next. Its results are recorded in section 7.

- **32-bit Reverse-Z** (13 stages) for `NormalRenderPipeline`.
- **`SuperBatchMDICBackend`** (NGG SuperBatches, SALU/VOPD-friendly path), roadmap Phase 2.
- **`DirectVisBufferBackend` + `FusedResolvePass`** (R32UI visibility buffer, fused resolve), roadmap Phase 3.
- **B19** 3D spherical `VanillaCull` in cmdgen.
- **B13a** translucent dispatch count (skipped: the extra workgroups exit on their first instruction, microseconds).
- **NodeCleaner** "CAS spin-loop" replacement (skipped: it is upstream's GPU top-128 eviction sort and only runs under VRAM pressure; replacing it changes which LODs get evicted, not a bug fix).
- **B22c** `glPixelStorei` calls kept on purpose: they are labelled a Mesa workaround and cost 5 state calls, no queries.

## 4. What Track B needs (from Lucai / Track A)

1. **Reverse-Z hook in `VoxyRenderSystem`** (your file): an `isReverseZ()` flag; the near/far swap in `computeProjectionMat`; `glClipControl(GL_LOWER_LEFT, GL_ZERO_TO_ONE)` around the LOD stages only; `GL_NEGATIVE_ONE_TO_ONE` + `GL_LEQUAL` restored before `finish()`. The Track B side is prepared: `ComputeHiZBuffer(true)` gives the `min` reduction, and `depthutils.glsl` has `USE_REVERSE_Z`.
2. **A `SectionMeta` flag "section has no cut-out quads"** from `RenderDataFactory` (your file), for the Far-Solid Early-Z split. Ideally in the same change as your B20 AABB fix.
3. **`BackendSelector`** before SuperBatch / VisBuffer can be wired in with fallback.
4. **A uniform from the Forge hook** (`ClientHooks`) with the vanilla cull radius, for B19 in cmdgen.
5. **Your `GlslCompileAndLimitsTest`.** I used a scratch harness (not committed) that compiles every shader the way `ShaderLoader` does (`#version 460 core`, defines after line 1, `#import` resolved) on the real driver. Your test should do the same, including the patched quad variants (`PATCHED_SHADER`, `PATCHED_SHADER_ALLOW_DERIVATIVES`).

## 5. Problems that could occur

| Risk | Where | What to watch / how to undo |
|---|---|---|
| **Merge conflict in `quads.frag`** | Your B14 atlas change edits the same lines (`getBaseUV`, the uv scale). | I already use `vec2(ATLAS_COLS, ATLAS_ROWS)` in all three places: take my version and only define `ATLAS_ROWS 64.0`. |
| **Files outside the ownership matrix** | `forge/GpuProfile.java` (new primitives switch), `client/VoxyClient.java` (removed the `hasBrokenDepthSampler` check, 4 lines). | Small. Keep mine unless you changed the same lines. |
| **`hasBrokenDepthSampler` field removed** | `Capabilities` | Any of your code referencing it no longer compiles; the check is obsolete with the R32F Hi-Z. |
| **Shader packs see the same LOD depth, but the culling changed** | B1 | More LOD is culled behind vanilla terrain (intended). If a pack shows holes where LOD should be visible through vanilla gaps, check B1 first. Only Photon was tested. Complementary/Bliss/MakeUp: not tested. |
| **Subgroup ops on other drivers** | B6 aggregation, B4 prefix sum | Tested on AMD Windows (Wave64) only. NVIDIA (Warp32), Intel (8/16) and Mesa: untested on hardware. Kill switch for B6: `-Dnoviux.noSubgroupAggregate=true`. B4 has no switch (it falls back to `simple.comp` only without subgroup support). |
| **NVIDIA image unit limit** | `hiz.comp` binds 6 image units | Within NVIDIA's 8, but check on the RTX 4070. |
| **Saturation compute path** | Needs `GL_RGBA8` main colour | Other formats fall back automatically. If a mod makes the main target multisampled, the image bind would fail (not seen). |
| **LOD-AA look changed slightly** | B9 | Edges are now smoothed as the author intended (before, the taps snapped to single pixels). Visual change, not a bug. |
| **Pre-existing GL error** | First traversal dispatch after joining a world (`id=1028`, once) | Also on `main`. Not caused by this branch; worth finding. |
| **Benchmark traps** | The test instance | The **Dynamic FPS** mod drops an unfocused window to 15 FPS, and with it LOD streaming (50 requests per frame). `pauseOnLostFocus` opens the pause menu. Disable both for autotest runs or the numbers are wrong. |

## 6. What Lucai needs to do now

1. **Don't merge #170 into `main` yourself yet.** Merge `perf/noviux-amd-rdna4` into your `perf/noviux-nvidia-and-core` (it merges cleanly into `main`; expect conflicts only in `quads.frag`, see section 5).
2. **Run it on the RTX 4070:**
   - no shader + Photon autotest, checking `glErrors=0` in every view;
   - look for LOD holes behind vanilla terrain (B1);
   - `-Dnoviux.noSubgroupAggregate=true` as an A/B for B6 on Warp32;
   - check the `noviux gpu probe:` log line.
3. **Add the Reverse-Z hook and the `SectionMeta` no-cut-out flag** (section 4, items 1 and 2). Tell Janne when they're on your branch, then Track B does the Reverse-Z stages and the Early-Z split.
4. **Add the harness / `GlslCompileAndLimitsTest`** so shader changes from both tracks compile-check on every build.
5. **Test the other shader packs:** Complementary, Bliss, MakeUp-UltraFast with B1 (only Photon was tested here).
6. **Decide on `BackendSelector`** (interface + fallback) before SuperBatch / VisBuffer work starts. Those are the remaining big wins: the triangle draw is now the bottleneck at ~1.5 ms per million triangles on the RX 9070 XT.

---

## 7. Cloud session results (2026-11-20, night)

Same branch, continued in a cloud container: **no GPU, no RX 9070 XT, nothing here was run in game.** Everything new is behind a switch that is **off by default**, so the branch behaves as in session 1 unless a switch is set.

**How it was checked:**
- **Build:** `gradlew build` (compile + unit tests) on Linux with Java 21, after every commit. The compile-only jars were stand-ins: Embeddium 0.3.31 (the real one), **Oculus 1.8.0 in place of Neovis** (Neovis isn't downloadable; same `net.irisshaders` API), and Novigen compiled from this repo's source. A Neovis-only API change would not show up here.
- **Tools:** [`tools/`](tools/README.md) has the shader check and the SuperBatch compute test, so they can be rerun.
- **Shaders:** every changed shader was compiled in every variant the Java side builds, the way `ShaderLoader` does it (`#version 460 core`, defines after line 1, `#import` resolved recursively, `printf` stripped). Two compilers were used: Mesa llvmpipe (OpenGL 4.6 core, headless EGL) and `glslangValidator`. Subgroup variants (`SUBGROUP_AGGREGATE`) went through glslang only, because llvmpipe has no `GL_KHR_shader_subgroup`. A driver can still reject what these accept; the AMD and NVIDIA compilers were not run.

### 7.1 Implemented

| Item | Switch (default) | What it does | Checked |
|---|---|---|---|
| **B19** 3D vanilla-distance cull | `-Dnoviux.vanillaCull=true` (**off**) | `cmdgen.comp` skips every draw of a LOD section whose farthest AABB corner is inside the sphere where vanilla terrain is loaded and built (`dot(far,far) <= r²`, 3D). It never culls more than the old xz test did. The radius goes through `SceneUniform.vanillaCullRadius`, std140 offset 92, which sits in `cameraSubPos`' padding, so the other fields keep their layout. `VanillaCull` now uses squared integer block distances, with a 2-block margin for the block-grid rounding. | Build, shaders |
| **Reverse-Z**, 32-bit, no-shader pipeline only | `-Dnoviux.reverseZ=true` (**off**) | All 13 stages of audit §3.2 (the commit message lists them one by one). The Iris pipeline stays standard Z. `VoxyRenderSystem` has a small, marked hook: `isReverseZ()`, the projection depth row and the `glClipControl(GL_ZERO_TO_ONE)` bracket. `GL_NEGATIVE_ONE_TO_ONE` and `GL_LEQUAL` are restored in `AbstractRenderPipeline.runPipeline` right before `finish()`. LOD depth is `GL_DEPTH32F_STENCIL8`; the vanilla bound is `GL_DEPTH_COMPONENT32F`. The extra shader variants (traversal, Hi-Z, bound, setup) are only compiled when the switch is on. | Build, shaders in both variants, projection and plane math against JOML (scratch test) |
| **`SuperBatchMDICBackend`** | `-Dnoviux.backend=supermdic` (**off**, default stays `MDICSectionRenderer`) | Keeps cmdgen and adds three compute passes after it (`shaders/lod/superbatch/`): (1) the per-section opaque/temporal commands become runs in **4 batches**: opaque/temporal × near/far; (2) runs are expanded into per-quad references `(quad, drawId)`; (3) each batch becomes `ceil(quads/16380)` draws. A few hundred draws instead of tens of thousands. Same 8-byte quads, same bindings plus SSBO 0. The **far batches skip the vanilla-bound texel fetch** (`NO_BOUND_TEST`, rule 4 distance). Overflow (`-Dnoviux.supermdic.maxQuads`, default 4M quads = 32 MB) falls back to per-section draws, never holes. No-shader only; any start failure → legacy backend. Selected in `TrackBBackends` (stand-in for `BackendSelector`) via one marked line in `VoxyRenderSystem`. | Build, shaders, and the 3 compute passes **run on llvmpipe against a CPU reference** (80 random trials incl. overflow): every quad exactly once, right batch, right chunks. That test found and fixed a hole bug (a run straddling the capacity). |
| **`DirectVisBufferBackend` + `FusedResolvePass`** (partial) | `-Dnoviux.backend=visbuf` (**off**) | Opaque and temporal LOD draws write only depth plus a `GL_RG32UI` visibility value `(quad index, draw id)`, sharing the pipeline's depth-stencil, so the vanilla mask, Hi-Z, SSAO depth and blit depth are unchanged. The bound and cut-out discards stay in the raster, so depth is exact. After the temporal draw, **one 8×8 compute resolve** rebuilds each visible pixel's quad, gets the uv by intersecting the pixel ray with the quad's plane, takes **analytical derivatives** from the neighbouring pixel rays for `textureGrad`, and writes the same colour + metadata `quads.frag` writes: each visible pixel is shaded once, with no overdraw in the block atlas. Translucent stays legacy. No-shader only. | Build, shaders, and the uv reconstruction checked numerically against the rasterizer's interpolation (random quads and cameras, error 1e-12 in double) |

**Only partly done: VisBuffer TODO** (in order):
1. **Fuse the post passes into the resolve:** SSAO (needs the neighbours' depth, which is already in the depth texture), environmental fog, world-edge fade, LOD-AA and saturation still run as separate passes. NormalRenderPipeline's post parameters (fog, fade, AA, saturation) should move into a shared UBO so the resolve can read them, and then `colourSSAOTex`, the SSAO dispatch and the saturation pass can go.
2. **Pack the ID into R32UI** if it is worth the bandwidth: it needs per-draw quad offsets (draw id plus a local index of 14–16 bits) instead of the absolute quad index. The strategy's R32UI does not fit with 16-bit per-section quad counts, so RG32UI is used, 29 MB at 2560×1440.
3. **Draw the visibility pass from the SuperBatch lists** (both switches together) instead of the per-section commands.
4. **Precision:** the ray is built in float from `inverse(MVP)` at NDC z = 0.5. Far quads (tens of thousands of blocks) may show a slight uv shimmer; if they do, reconstruct the ray in camera space with the inverse projection only.
5. Not done: the Tier 3B compute micro-quad rasterizer (only worth it if an RGP trace shows 2×2 helper-pixel waste after this).

**Audit corrections (Reverse-Z):**
- The checklist's stage 1 formula (`m22 = far/(near-far)`) is the standard zero-to-one projection, not a reversed one. What was implemented is `m22 = n/(f-n)`, `m32 = n·f/(f-n)`: near maps to 1, far to 0.
- With near 16 and far 48000, everything beyond the far plane lies between NDC z = 0 and z ≈ −3.3e-4; anything more negative is behind the camera.
- The occlusion raster (stage 10) got no extra depth bias: it had none in standard Z either.

**For Lucai:** `VoxyRenderSystem` changes are inside the `Track B Reverse-Z hook (begin/end)` block, plus 4 one-line call sites marked `Track B Reverse-Z`. `MDICSectionRenderer` has two marked lines (B19 uniform, `USE_REVERSE_Z` define).

### 7.1b Re-checked and left as they are (item 5)

| Item | Finding | Decision |
|---|---|---|
| **B13a** translucent dispatch count | `buildtranslucents.comp` still runs on cmdgen's indirect args (one group per 128 sections); groups past `translucentDrawCount` exit at their first instruction. Exact args would need cmdgen to write a second indirect triple after its atomics, i.e. one more barrier and dispatch dependency per frame, to save microseconds. | Unchanged. |
| **NodeCleaner** "CAS spin-loop" | `sort_visibility.comp` is upstream's top-128 least-recently-visible selection (`atomicCompSwap` insertion). `NodeCleaner.tick` only dispatches it when less than **256 MB** of geometry capacity is free. Replacing it changes which LODs get evicted (behaviour, not speed), and it can't be validated without a VRAM-pressure scene on a GPU. | Unchanged. Revisit together with Track A's 256-quad arena, which changes the pressure point anyway. |
| **B22c** `glPixelStorei` in `traverseInternal` | 5 unpack-state resets per traversal, labelled a Mesa workaround (unpack state leaking into `glClearNamedBufferSubData`). The game and other mods can change unpack state between frames, so doing it once is not safe, and the cost is 5 state calls. | Unchanged. It belongs in Track A's `FastGlStateGuard` (PBO / unpack guard) at integration. |

### 7.1c What could not be verified here

- **Nothing ran on a GPU or in game:** no frame was rendered with any switch, there are no performance numbers, and the AMD and NVIDIA shader compilers were not run (only Mesa llvmpipe and glslang).
- **Neovis-specific API:** the build used Oculus 1.8.0 as the compile-only stand-in.
- **Untestable without a GPU:** Reverse-Z depth precision and visual correctness, the `glClipControl` bracket interacting with other mods, SuperBatch draw-call savings, the VisBuffer image (mip selection, cut-outs, tinting).
- **Shader packs:** no change expected (every new path is no-shader only or behind a switch), but not re-tested.

### 7.2 In-game tests for the RX 9070 XT (not done; nothing here was run on hardware)

**Before every run:** disable the **Dynamic FPS** mod and set `pauseOnLostFocus:false` in `options.txt`, or the numbers are wrong.

Run the autotest once with no switch (the baseline), then once per switch, same world and same views:

```
-Dnoviux.autotest=<world>
-Dnoviux.autotest=<world> -Dnoviux.vanillaCull=true
-Dnoviux.autotest=<world> -Dnoviux.reverseZ=true
-Dnoviux.autotest=<world> -Dnoviux.backend=supermdic
-Dnoviux.autotest=<world> -Dnoviux.backend=supermdic -Dnoviux.supermdic.noFarSplit=true
-Dnoviux.autotest=<world> -Dnoviux.backend=visbuf
-Dnoviux.autotest=<world> -Dnoviux.backend=visbuf -Dnoviux.reverseZ=true
```

For each run, compare against the baseline: `glErrors` (must stay 0), the GPU stage ms (`renderOpaque`, `buildDrawCalls`, `renderTemporal`, `finish`) and the LOD triangle count.

| Switch | What to look for |
|---|---|
| `vanillaCull` | LOD triangles should drop near the camera. No holes at the vanilla/LOD border while flying fast or right after joining (that is what the column-ready rule is for). High above the ground the cull switches itself off. |
| `reverseZ` | Startup log `noviux: Reverse-Z on`. No z-fighting on far LOD, no LOD showing through near vanilla terrain, no change in which LOD is Hi-Z culled behind vanilla terrain (B1). SSAO, fog, world-edge fade and LOD-AA should look the same, and so should Noviux clouds and Better Clouds in front of LOD. With a shader pack on, the log must **not** say Reverse-Z is on. |
| `backend=supermdic` | Log `noviux: SuperBatch MDIC backend on`; F3 shows `Noviux backend: SuperBatch MDIC`. Same image as default (no missing / flickering LOD, temporal pop-in unchanged). Main number: `renderOpaque` + `renderTemporal` GPU ms in the heavy east/south views (the ~1.5 ms per million triangles case), and `buildDrawCalls` (3 extra passes). If the log says the capacity was exceeded, rerun with `-Dnoviux.supermdic.maxQuads=8388608`. `noFarSplit` isolates the bound-fetch saving from the batching. |
| `backend=visbuf` | Log `noviux: visibility buffer backend on`. **The image must match the default backend**: compare screenshots of the same view. Things to check: textures not blurred or over-sharp at grazing angles (mip selection from the analytical derivatives), no seams at merged-quad tile edges, cut-out leaves still cut out, tinted grass/leaves the same colour, SSAO the same. Numbers: `renderOpaque` + `renderTemporal` GPU ms (raster only now) plus the resolve (in `renderTemporal`), against default and against `supermdic`. |

## 8. Hardware results for the cloud session's work (RX 9070 XT, 2026-11-21)

Run by the local session on Janne's PC: section 7.2's tests, done.
- **Build:** `gradlew build` with tests passes on Windows.
- **Shaders:** all **38 shader variants** from `tools/checkall.sh` compile and link on the **AMD driver** (26.11.2), including the `SUBGROUP_AGGREGATE` ones that the cloud could only check with glslang.
- **In game:** autotest on `noviux-bench-w20` (3.3 GB LOD), no shader pack, Dynamic FPS removed, `pauseOnLostFocus:false`. Views north, east and 60° down; 60 s warm-up, 4 s measuring per view.
- **Raw data:** [`benchmarks-amd/rx9070xt-switches-2026-11-21.csv`](benchmarks-amd/rx9070xt-switches-2026-11-21.csv).

LOD keeps streaming in between runs (east view 5.8 M → 7.0 M triangles), so the table compares `renderOpaque` per million triangles in the heavy east view.

| Switch | GL errors | Image vs default | East view `renderOpaque` per M triangles | Verdict |
|---|---|---|---|---|
| (none) | 0 | — | 1.70 ms | baseline |
| `vanillaCull=true` | 0 | same | 1.70 ms | Works, but no triangle drop in these views (camera above the vanilla area). Needs a ground-level test. |
| `reverseZ=true` | 0 | **identical** (no z-fighting, clouds/fog/AA unchanged) | 1.70 ms | **Works.** Log shows `Reverse-Z on`. |
| `backend=supermdic` | 0 | same | 1.75 ms | Works, but **no speed-up**: raster-bound, the batching doesn't move the ~1.7 ms/M triangle cost on this GPU. Hi-Z/traversal (`innerPrimaryWork`) was lower (0.25 vs 0.45 ms east), but that is within run-to-run noise. |
| `supermdic` + `noFarSplit` | 0 | same | 1.73 ms | Same: skipping the bound fetch on far batches saves nothing measurable. |
| `backend=visbuf` | 0 | **wrong** (fixed, see 8.1) | 1.71 ms | **Visual bugs**, no speed-up yet (post passes not fused). |
| `visbuf` + `reverseZ` | 0 | (as `visbuf`) | 1.71 ms | **1st run: native crash** `0xC0000374` (heap corruption) ~5 s after joining, no Java exception, no `hs_err`. The 2nd run was clean. Not reproduced; treat it as an open risk (driver or a race in the VisBuffer + Reverse-Z path). |

**VisBuffer bugs** ([screenshot, default on top, VisBuffer below](benchmarks-amd/visbuf-vs-default-2026-11-21.png)):
1. **Black pixels on cut-out quads:** lily pads, flowers and grass along the river. The raster keeps a cut-out fragment (its exact-uv alpha test passes), but the resolve's reconstructed uv/mip lands on a transparent texel and writes black. Fix: do the cut-out alpha test in the resolve with the same `textureLod(.., 0)` uv as `quads.frag`, and, where the resolve's texel is transparent, fall back to the next sample rather than writing black. Or keep cut-out quads out of the visibility pass (raster them with the normal shader).
2. **Tint mismatch:** grass and leaves come out browner/yellower than the default renderer, so the biome tint / `tintingState` / lighting path in `resolve.comp` differs from `quads.frag` (`computeColour`). Compare the two line by line, especially the partial-tint test (`tintingFunction == 1`) and the face shading.

**Conclusion for the roadmap:** on the RX 9070 XT the LOD cost is the triangle raster itself (~1.7 ms per million triangles), unchanged by every switch. Draw batching (SuperBatch) and deferred shading (VisBuffer, still unfused) don't touch it. What can: **fewer triangles** (Hi-Z culling as in B1, meshlet/cluster culling, coarser far LODs) and **cheaper per-triangle work** (the Early-Z split needs Track A's no-cut-out flag; single-triangle quads). Worth an RGP trace next to see whether the limit is primitive setup or vertex work.

**Defaults:** all switches stay **off**. Reverse-Z is the only one ready to be turned on by default after a shader-pack check (it is no-shader-only anyway). VisBuffer must not be turned on until both bugs are fixed.

### 8.1 VisBuffer bugs fixed (2026-11-21)

Both VisBuffer bugs had **one cause**, so they are fixed in the same change.
- **Cause:** the visibility buffer stores `(quad index, draw id)`, and the resolve finds a draw's section through `positionBuffer[drawId]`. The opaque pass draws *last frame's* commands but was resolved after `buildDrawCalls` had rewritten `positionBuffer` for *this* frame. Wherever the visible section list had shifted, quads were rebuilt in the wrong section, which caused both the black cut-out pixels and the tint mismatch.
- **Fix:** resolve the opaque pass right after it is drawn, clear the visibility buffer, and give the temporal pass its own resolve with this frame's ids.

| Check | Result |
|---|---|
| Image | Matches the default renderer: no black pixels, same tints ([screenshot, default on top, fixed VisBuffer below](benchmarks-amd/visbuf-fixed-vs-default-2026-11-21.png)). |
| GL errors | 0 in every view. |
| Cost | `renderOpaque` now includes the first resolve. Still no speed-up over default: the visibility raster carries the same per-triangle cost. |

Still open for VisBuffer:
- the post-pass fusion (TODO items 1–5 in section 7.1);
- the one unreproduced native crash with `reverseZ`.

It stays **off by default**.

## 9. The real bottleneck, and the AMD mesh shader backend (2026-11-21)

### 9.1 The "1.7 ms per million triangles" was the profiling query
Same world and views, `GL_PRIMITIVES_GENERATED` on vs off (`-Dnoviux.gpuprofile.primitives=false`):

| View | `renderOpaque`, query on | Query off |
|---|---|---|
| East (~8 M triangles) | 13.8 ms | 1.2–2.3 ms |
| North | 3.4 ms | 0.4–0.9 ms |

On AMD the query switches off the primitive culling path, as the handoff suspected. **Every earlier backend comparison (sections 8 and 8.1, the cloud session's verdicts) ran with the query on and is void.** Players never paid this cost: the query only runs in autotest / `-Dnoviux.debugflags`. **Benchmark with `-Dnoviux.gpuprofile.primitives=false` from now on.** The catch is that you then get no triangle count.

### 9.2 Phase 0 probe: this driver has mesh shaders
RX 9070 XT, Adrenalin OpenGL 26.11.2 exposes:
- `GL_EXT_mesh_shader` and `GL_NV_mesh_shader`; all four `glDrawMeshTasks*EXT` entry points are exported;
- `GL_NV_shader_atomic_int64`;
- `GL_ARB_texture_filter_minmax`;
- subgroup size 64, all subgroup features.

### 9.3 `MeshAmdBackend` (`-Dnoviux.backend=meshamd`, off by default)
An AMD-specific `GL_EXT_mesh_shader` path, separate from Track A's NV `MeshShaderBackend`. Files: `backend/mesh/MeshAmdBackend.java`, `shaders/lod/meshamd/`.
- **Work items:** a compute pass turns cmdgen's bucket commands into work items of consecutive quads; one indirect mesh dispatch per pass.
- **Per quad, in the mesh shader:** decoded once, then culled against the frustum sides and, for single-sided buckets, backfaces (per quad, which `GL_CULL_FACE` couldn't do here).
- **Output:** surviving quads are packed, and the flat attributes go out per primitive. No task shader.
- **Layouts:** `wave64` (64 lanes / 64 quads, default) and `perlane` (`-Dnoviux.meshamd.layout=perlane`: 128 lanes / 32 quads, one export per lane, which is AMD's guidance).

**Status:** compiles and links on the AMD driver and renders in game with 0 GL errors. Not yet done:
- a screenshot comparison against the default;
- the `perlane` layout has not been run in game.

### 9.4 Query-off results (east view, `renderOpaque` ms, two runs each where available)

| Backend | Run 1 | Run 2 | Notes |
|---|---|---|---|
| default | 1.39 | 1.18 | |
| `meshamd` (wave64) | 2.17 | 1.04 | Noisy: about equal to default, not yet a clear win |
| `supermdic` | 1.80 | – | Slower than default |
| `visbuf` | 0.48 raster | – | Whole hook 3.0 ms, north view 21 FPS: the resolve is expensive. Slower overall. |
| `visbuf` + `reverseZ` | clean | clean | 2 more runs without the crash, 1 crash in 4 runs total; still unexplained |

Raw logs: the autotest `-summary.txt` files under `bench/debug/autotest` (labels `c-q-*`).

### 9.5 Next steps (Track B)
1. ~~Screenshot-compare `meshamd` against the default, then run `perlane` vs `wave64`~~ (done, see 9.6; repeat on an idle GPU), 3 runs each with the query off: the run-to-run noise here is ±0.5 ms.
2. If neither mesh layout beats the default, try smaller meshlets with Hi-Z culling in the temporal pass. If the default still wins, keep the mesh path for its per-quad culling only.
3. VisBuffer: the resolve cost has to come down before it can compete. At these triangle costs, a deferred resolve is less attractive than the handoff assumed.

### 9.6 Mesh layouts compared (2026-11-21, query off)
One run each, back to back, same world. Another game was running on the same GPU, so treat these numbers as indicative only.

| `renderOpaque` | default | `meshamd` wave64 | `meshamd` perlane |
|---|---|---|---|
| North | 0.51 ms | 0.43 ms (−16%) | 0.43 ms (−16%) |
| East | 1.17 ms | 1.10 ms (−6%) | 1.05 ms (−10%) |

- 0 GL errors on all three.
- The image matches the default renderer ([screenshot, default on top, perlane below](benchmarks-amd/meshamd-vs-default-2026-11-21.png)).
- **Verdict:** the mesh path is correct and slightly faster; `perlane` (AMD's one-export-per-lane guidance) is the better of the two layouts.
- **Before making it the default:** 3 runs each on an otherwise idle GPU, plus a Photon check (the backend falls back to the default with a shader pack).

### 9.7 AMD mesh path is now the default (2026-11-21)
At Janne's request the default backend is now `auto`. On an **AMD GPU whose driver exposes `GL_EXT_mesh_shader`, with no shader pack**, the opaque LOD is drawn by `MeshAmdBackend` with the `perlane` layout; everything else (NVIDIA, Intel, shader packs, drivers without the extension) keeps the legacy renderer, and a start failure falls back to it.
- **Opt out:** `-Dnoviux.backend=legacy`.
- **Older layout:** `-Dnoviux.meshamd.layout=wave64`.
- **Still opt-in:** `supermdic`, `visbuf` and `reverseZ`.
- **Vendor switch:** the startup log says which renderer was picked (`noviux: GPU AMD: AMD mesh shader renderer`).
  - AMD → AMD mesh path.
  - NVIDIA → the legacy renderer for now. **Lucai:** plug `MeshShaderBackend` in at the marked line in `TrackBBackends.createForVendor` when it is merged.
  - Intel / other → legacy renderer.
