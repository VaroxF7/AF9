# RX 9070 XT benchmarks (Track B)

`rx9070xt-2026-11-20.csv`: raw per-view results of the Noviux autotest (`-Dnoviux.autotest`), one row per view, LOD pass only.

## Setup
- AMD Radeon RX 9070 XT, Adrenalin OpenGL 26.11.2, 2560×1440, vsync on, max FPS 150 (so FPS caps at ~145: compare the GPU stage times, not FPS).
- Instance "Noviux LOD Test" (Forge 47.4.6, Embeddium 0.3.31), launched directly in offline singleplayer.
- **No-shader rows:** a copy of `New World (20)` (3.3 GB of LOD) as `noviux-bench-w20`, Photon off, `-Dnoviux.autotest.measure=10`, the **Dynamic FPS mod removed for the run**. Dynamic FPS throttles an unfocused window to 15 FPS, which starves LOD streaming (50 node requests per frame), so those runs see a different, coarser LOD set. Earlier runs it affected were discarded.
- **Photon rows:** a freshly generated world (`noviux-autotest`, seed 424242) with little LOD: a smoke/compatibility check, not a benchmark.
- GPU times are `GL_TIMESTAMP` stage times (`GpuProfile`, averaged over the sampled frames); `hook_total_ms` is the whole LOD hook.

## No-shader result, `origin/main` vs branch (back to back, same world)

| view | LOD triangles main → branch | hook total ms main → branch | buildDrawCalls ms |
|---|---|---|---|
| level-n | 2.13 M → 1.73 M (−19%) | 4.32 → 3.65 (−15%) | 0.34 → 0.08 |
| level-e | 7.25 M → 7.00 M (−3%) | 12.61 → 12.73 (≈) | 0.37 → 0.17 |
| level-s | 6.20 M → 5.83 M (−6%) | 10.85 → 10.88 (≈) | 0.20 → 0.28 |
| level-w | 2.67 M → 2.36 M (−12%) | 5.26 → 5.21 (≈) | 0.22 → 0.11 |
| down60 | 6.5 k → 1.4 k (−78%) | 0.89 → 1.03 | 0.14 → 0.01 |
| up45 | 6.8 k → 8.0 k | 1.00 → 1.25 | 0.01 → 0.02 |

- 0 GL errors in every view on both builds (no-shader and Photon). One pre-existing GL error on the first traversal dispatch after joining a world shows on `main` as well.
- Fewer triangles drawn: vanilla terrain now occludes LOD in Hi-Z (B1).
- In the raster-heavy views (east/south, 6–7 M triangles) the frame cost is the triangle draw itself: ~1.5 ms per million triangles in `renderOpaque` on both builds. That is the ceiling the SuperBatch / VisBuffer / early-Z work (not started, see `../TRACK-B-STATUS.md`) has to move. The fixes here do not touch it.
- Single back-to-back pair: run-to-run noise in the small views (down/up, ~0.2 ms in `hook.end`, outside the LOD pipeline stages) is as large as the differences there.

## `GL_PRIMITIVES_GENERATED` A/B
`-Dnoviux.gpuprofile.primitives=false` (new) keeps the timestamps without the primitives query. The runs made with it today happened while LOD was still streaming in, with no triangle counts to normalise by, so they are not a usable A/B. Repeat on a settled world, focused window (or Dynamic FPS removed): the same view with and without the flag, back to back.
