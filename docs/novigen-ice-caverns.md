# Novigen Ice Caverns

Janne (2026-12-20): "a very huge new feature below snowy and icy biomes ... their own temperature, plants, slabs ... like Hytale".
Written for Novigen; no code or assets of another mod. Textures are drawn by `tools/gen_ice_cave_assets.py`.

## What it is

`NovigenIceCaverns`: domed halls 60 to 125 blocks wide and 24 to 46 blocks high, deep under icy land (snowy land, the cold edge of the cold band,
mountains near the snow line). The halls sit on a jittered 128-block grid (about 70% of the cells under icy land hold one), so a snowy region
has a hall every ~150 blocks. A hall is a pure function of position and seed (neighbouring chunks agree).

- Vaulted roof with hanging masses of ice, stepped floor that rises like a bowl towards the rim.
- Ice pillars (packed ice with a blue-ice core, wide at both ends) from floor to roof.
- Teal pools in the low parts of the floor (`ice_caves` water colour). A column holds water only where its floor is below the pool level and
  every neighbour is higher or water too, so a pool is closed by rock. A tunnel of another cave that opens a side turns that water into clear ice
  at decoration time.
- The whole hall volume is the `novigen:ice_caves` biome (temperature -0.7, snowflakes, teal water), so the existing dressing (packed/blue ice,
  snow floors, frozen falls, icicles) applies. Slabs: `cave_packed_ice_slab`, `cave_blue_ice_slab`, `cave_snow_block_slab` smooth the steps.
- Roof stays `ENTRANCE_DEPTH + 8` blocks under the lowest ground over the hall: below everything SeedGen reproduces (no SeedGen/GPU change).
  Floor never below y=-40. No halls under ground lower than sea level + 10.

## New blocks

`glow_ice_crystal` (light 10), `small_glow_ice_crystal` (light 6): clusters on floors and under the roof, in patches ("crystal fields").
`frost_fern`, `glimmerbell` (light 5): plants on sturdy floors in patches. Creatures are left for later.

## Config

`generateIceCaverns` (default true, also in the Novigen settings screen). New chunks only. Needs `generateCaveBiomes` too.

## Tests

`NovigenIceCavernsTest`: halls found, never warm, floor and roof limits, pools closed, biome inside halls = ice caves.
