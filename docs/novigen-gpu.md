# Novigen GPU worldgen (phase 1 only)

Status: **proof of concept, not hooked into worldgen**. Terrain output is unchanged.

The official C2ME OpenCL module cannot be used (All Rights Reserved; Fabric/NeoForge 1.21.1+ only; does not work with mods that replace worldgen). The CCVA fork's own MIT GPU module targets vanilla's density functions, which Novigen does not use. So this is our own clean-room code.

## What exists
- `novigen.gpu.GpuDevice`: OpenCL device, built with `-cl-fp32-correctly-rounded-divide-sqrt`; `open()` returns null when there is no GPU.
- `novigen/gpu/noise2.cl` + `GpuNoise2`: `PerlinNoise.noise2` on the GPU, same tables, FMA contraction off.
- `GpuNoise2ParityTest`: 3 x 1,048,576 values compared bit for bit; skipped without a GPU, `-Dnovigen.gpu.required=true` makes a missing GPU a failure. Result on RX 9070 XT: 0 mismatches.

## Measured (RX 9070 XT, 1M points): GPU 2.4 ms vs 10.2 ms on one CPU thread (4.3x). The GPU only wins above roughly 16k-65k points per batch.

## Why it stops here
- Terrain height uses `OpenSimplexNoise` (double) via `NovigenBiomeSource` terrainNoise; Perlin serves climate and continent warping. A height kernel needs an OpenSimplex port plus rivers, mountains, continents and islands (~60 samples per column).
- Height is only ~41-54% of `buildColumn`, so the ceiling is about 1.8x on column generation, less on whole chunks.
- In game, `lwjgl-opencl` is compile-only and Minecraft 1.20.1 does not ship the binding; it would have to be bundled (jarJar) before any in-game use.
