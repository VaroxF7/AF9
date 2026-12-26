# Novigen GPU terrain height

Status: **built and proven bit-identical in tests; off by default** (`gpuHeight`, Novigen settings, category Features). Not yet tried in a running game.

The official C2ME OpenCL module cannot be used (All Rights Reserved; Fabric/NeoForge 1.21.1+ only; does not work with mods that replace worldgen). The CCVA fork's own MIT GPU module targets vanilla's density functions, which Novigen does not use. So this is our own clean-room code for Novigen's terrain.

## What exists
- `novigen/gpu/*.cl`: OpenCL ports, line for line, of `OpenSimplexNoise.noise2`, the river carving, Highland Savanna, island, coast and shore functions, the mountain system with its slope limiter, hill relief, the sea floors (`ocean.cl`), and `NovigenTerrain.computeHeight` itself (`height.cl`). Areas the Arctic reaches stay on the CPU (`NovigenArctic.reaches`). Built with `-cl-fp32-correctly-rounded-divide-sqrt`, FMA contraction off, so floats round the way Java's do.
- The river network itself (`NovigenRivers`) is traced on the CPU. The kernels get its result per column: bank distance, half width, bend and tunnel for heights, river yes or no for biomes.
- `novigen.gpu.GpuDevice`, `GpuHeightTile` and friends: the OpenCL host side (LWJGL binding, compile-only here).
- `GpuHeightService` (worldgen package): behind `NovigenBiomeSource.heightAt`. When `gpuHeight` is on, a 256x256-column tile is computed on the GPU once 96 of its columns have been asked for; sparse callers (far LODs) stay on the CPU. The CPU still supplies, per column, the biome layer's flatness, lowland, flooded, temperature, rain and the raw continent value, plus the blurred continent grid. Any failure switches the GPU off for the session and the CPU answers.

## Proof (RX 9070 XT, OpenCL 2.0)
- Every part and the whole height equal the CPU in every bit: noise (3.1M values), 16 river/coast/island parts (1.57M columns), 8 mountain parts (0.92M columns), whole height (1.31M columns, worst difference 0 blocks), and `heightAt` with the GPU on vs `computeHeight` (2.1M columns, 32 tiles).
- Speed of the whole height for a tile, GPU against `computeHeight` on all CPU threads: about 10x GPU alone, 4.5-8x counting the CPU prep. Height is only about half of a column's cost (the rest is surface, caves, rock layers), so whole-chunk generation gains roughly 1.3-1.5x at best.

## Known limits
- Math.pow, cos, sin, sqrt and hypot run in double on the GPU and may differ from Java in the last bit on other GPUs; the tests found no float that shows it on this one. Other GPUs/drivers are untested.
- The OpenCL binding (lwjgl-opencl) is **not bundled** by Novigen. It is found at run time; CCVA (the C2ME fork in `c2me/`) nests it. Without it `gpuHeight` logs nothing harmful and the CPU computes. Bundling it in Novigen would repeat CCVA's dedicated-server module-descriptor problem (see `c2me/build.gradle`), so it needs care and a server test.
- No pack instance currently carries CCVA (they still use c2meforge 0.2.0), so the in-game path is untested.
- Only `tectonicTerrain=true` is covered by the parity tests (the other setting is compiled but unproven).


## Update 2026-12-18: the column inputs on the GPU (PR 387)
Bit-equal to the CPU, proven on the RX 9070 XT and on a CPU OpenCL device (pocl):
- `continent.cl` / `GpuContinent`: `ContinentalNoise.getValue` (1,671,168 columns of 3 seeds incl. coasts) and the blurred 16-block grid `gridContinent` (64,000 points). 4096x4096 values in about 65-73 ms; the CPU on all threads needs about 7.7 s.
- `climate.cl` / `GpuClimate`: `NovigenBiomeSource.computeClimate` (temperature, rain, warped x/z as doubles; 589,824 columns).
- `GpuHeightService` takes the raw continent value, the grid, temperature and rain from those kernels; flatness, lowland and flooded stay on the CPU (bilinear over a coarse biome grid). A tile the GPU cannot answer exactly (the kernels return NaN) uses the CPU numbers. `heightAt` with the GPU: 2,097,152 columns, 0 mismatches.
- How the point fields were ported without porting their recursion: the CPU builds, per query cell, the list of points the cell sees (`PoissonPointNoise.regionTable`, `IslandPointNoise.regionTable`, same order as the CPU lookup) and the kernel does the per-column maths. `StrictMath.hypot` (fdlibm) is ported and checked on 1M pairs.
- Noviux ships the OpenCL binding (`lwjgl-opencl` 3.3.1, shaded) and its `SeedGpu` self-test; `/voxy seedgen status` shows the result in game.

Still on the CPU (the next ports, biggest first): `NovigenColumns.buildColumn` (surface rules, water life, cave entrances, mountain river tunnels, rock layers), then the biome pick (`computeBiomeUnshrunk`: about fifteen terrain helpers, most already in `terrain_parts.cl` / `mountains.cl`, plus `pickByClimate`).
