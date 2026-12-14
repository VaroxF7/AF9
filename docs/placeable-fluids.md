# Placeable world fluids

Every GregTech **liquid** (including molten metals) is placeable in the world, the way GregTech's own fluid blocks
work. It is built into the GTCEu fork (`gtceu-fork/patches/0039-*`), not into af9-core.

## What exists
- A liquid block `gtceu:<fluid>` per liquid fluid (`FluidBuilder` turns `hasFluidBlock` on for every `FluidState.LIQUID`
  builder; `.disableBlock()` opts one out). Gases and plasmas get no block: they vaporize like GT's buckets always did.
- The block (`GTLiquidBlock`) takes everything from the fluid, so nothing can drift apart:
  - colour and texture: the fluid's own client extension (still/flowing texture and tint);
  - light level, map colour, name: from the fluid type / material;
  - temperature: >= 450 K ignites and burns whoever is in it (lava damage from 1000 K), <= 120 K freezes;
  - acid attribute: hurts living entities;
  - viscosity: tick delay is viscosity/200 (water 5, lava-thick 30), thick fluids (>= 3000) reach less far down slopes.
- Flow rules are GT's: no infinite source conversion, a fluid only replaces another downwards.
- Buckets: GT's own `gtceu:<fluid>_bucket` places the bucket's own fluid (a molten bucket places molten fluid) and picking
  up a source block gives the same bucket back.
- Models: GT's dynamic resource pack writes a blockstate and a particle-only model for every fluid block at runtime
  (`GTModels.registerMaterialFluidModels`), so no assets are shipped per fluid.

## Replaces
The old `af9:<fluid>` liquid blocks / `af9:<fluid>_bucket` buckets of 21 curated fluids (af9-core `fluid/`) are gone: their
blocks never flowed (GT fluids had no block to spread into) and only cold fluids qualified.
