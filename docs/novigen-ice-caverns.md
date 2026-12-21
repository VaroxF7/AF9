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

## 2026-12-21 changes (Janne: "insanely huge caves", floating pools, no lush caves in the cold)

- Halls are now smaller: 34-62 wide, 12-24 high, ~38% of the grid cells under icy land. Pillars are thin (radius 0.9-2, hourglass), fewer.
- Halls were built against `surfaceAt` (no mountains) and stood in open air on massifs; they use `groundAt` (the real height) now.
- Floor lining: where a noise cave left air under a hall floor or pool, packed ice fills it, so a pool never hangs over a void.
- Cave field (`NovigenCaveField`): the cheese caverns open only inside isolated pockets (`ROOMS` mask noise, fewer under tall ground); the wide
  `cave_entrance` blobs are closed above y=35; tunnels get thinner under ground above y=110 (up to `MOUNTAIN_TUNNEL_PENALTY`). A mountain keeps
  about 1.4% cave air (lowland about 9%). SeedGen reads the same field, so LODs stay equal to real chunks.
- Lush caves never appear under snowy or cold land (`caveBiomeAt`): ice caves under icy land, dripstone caves in the rest of the cold.
