# Ribben caves and the Acidic Plain

Ribben Lites is a red liquid that eats into the deep of the world. It shows in two places that belong together: the **Acidic Plain** (`novigen:acidic_plain`), a lone island in the
ocean, and the **Ribben caves** (`novigen:ribben_caves`) below it, and only there (Janne, 2026-12-26; before, they also lay below the volcanic caves). Everything is written and drawn
for Novigen; no code and no picture of another mod or of the game is copied. The concept pictures are `docs/pr-images/ribben-ref-*.jpg` and `acidic-plain-ref-*.jpg`.

## Blocks (`NovigenRibbenBlocks`, assets by `tools/gen_ribben_assets.py`, drawn in `tools/ribben_textures.py`)

- **Ribben Lites**: a real fluid with a bucket, flows more slowly than water, light 7, no damage. Its texture drifts slowly through 32 frames.
- **Solid Ribben**: the liquid held still in the crystal, with light moving slowly in it. **Ribben crystal**: see-through, around it. Small crystals: splinters, small shards, clusters,
  each in several looks of flat pointed blades (see Crystals).
- **Rock**: corroded rock, soaked rock, the pale crust on the rims of the pools; on the island pale stone, rubble and acidic soil.
- **Living things**: moss block, carpet and fringe, red grass (two heights), ember fern, trumpet cups (they glow), finger bush, tendrils from the roofs, and four bushes two by two blocks wide:
  giant trumpets (they glow), giant finger bush, parasol bush, ribbon fan. Ribbenwood logs and two colours of leaves for the trees of the island.

`WidePlantBlock` is one plant on four or eight blocks: breaking one part removes the rest, and only one part drops.

### Crystals

The caves had one crystal model in different colours. `HABITS` in `tools/gen_ice_cave_assets.py` now holds four families, each large, small and as shards, in 3 to 6 looks that are turned and mixed
by position: **ice** blunt columns, **Ribben** flat blades with long points that burst out of one spot, **citrine** eight-sided pillars side by side, **sulfur** squat blocks that narrow at both ends.
A new cave gets a family of its own there, not a new colour of an old one. Block ids are unchanged, so existing worlds show the new shapes too.

### GregTech

Electrolyzer (120 EU/t, 10 s): 1000 mB Ribben Lites to 1000 mB Destabilized Redstone (`thermal:redstone`, Thermal). It is in AF9 Core, `HandRecipes.ribbenLites`, and left out where Thermal or
Novigen is missing. GregTech looks up every fluid input by the tag `forge:<fluid name>`, so the liquid needs `data/forge/tags/fluids/ribben_lites.json`; without it the recipe page shows an
empty slot and no machine takes the liquid.

## The caves

`NovigenBiomeSource.ribbenAt` is a pure function of seed and position: everything below y -18 (it waves) under the land of an Acidic Plain, from about 10 blocks inside its coast. Nowhere
else, also not under the sea beside the island, and with `generateAcidicPlain` off there are none. All of it lies deeper than the far terrain shows, so SeedGen has nothing to mirror.
`/locate biome novigen:ribben_caves` leads to the island. Below the volcanic caves are ordinary volcanic caves down to the bottom.

`NovigenRibbenCaverns`:

- **Halls**: one under the middle of every island, more on a 208 block grid where their middle lies 45 blocks or more inside the coast. Their walls follow the coast. Three to six round rooms on a bent line, 17 to 41 blocks high, a lake, terraces of crusted pools
  above it, and clusters of six-sided shards, up to 30 blocks long, that lean out of walls, floor and roof. Their heart is solid Ribben. `carve` hollows them with the other caves.
- **Aquifers**: in the ordinary caves of the biome a level per 46 block cell (half of them dry), everything open below it is liquid. Lava inside the biome becomes Ribben Lites.
- `fill` runs at decoration. Where the liquid would stand beside open air, a dam of corroded rock (crust at the surface) takes its place, so nothing flows and the result does not depend on
  which chunk came first. Geodes and the pieces of structures stay dry and are not overgrown (a check by piece; the box of a whole mineshaft would leave half a hall bare).

- None of the big sulfur caverns is built under the island. A hall near one gets a roof that stays below the deepest basin of it (`UNDER_SULFUR`).

`NovigenRibbenDressing` lays the rock, moss, plants and small shards. Floors stay empty between the patches. No light is above 9, so the red cave light works (`CaveAtmosphere`).

Pitfall: a chunk section that holds nothing but cave air answers with `minecraft:air`. A test for `CAVE_AIR` alone left a whole chunk of a lake two blocks too low.

## The island

`NovigenAcidicPlain` looks for the most open water of each 5120 block cell and puts an island in about half of the cells that have room; on 12 test seeds the nearest one was 4,700 to 7,500 blocks from spawn.
`/locate biome novigen:acidic_plain` finds it. It is 175 to 325 blocks in radius and stands alone.

- **Ground**: terraces two blocks high that build up slowly, one mountain of pale columns, and 13 to 19 smaller outcrops.
- **Rivers**: from a lake in the middle to the coast, with side arms, filled with Ribben Lites. In the sea they go on as red water, which thins
  out over some 110 blocks.
- **Blend**: the sea around is `acidic_plain`, then `acidic_shallows_ocean`, then `acidic_drift_ocean`, then the ordinary ocean, each closer to its water colour.
- **Trees**: Dynamic Trees (`trees/novigen`, written by `tools/ribben_trees.py`): one wood, Ribbenwood, with two species. Ribbenwood has red, flat crowns, Emberwood orange, round and lower ones.
  Both have branches, rooty soils, seeds and saplings. The place, side, reach and shape of a tree follow the seed, so far terrain shows the same ones. `NovigenRibbenLife` keeps them far enough
  apart that branches of two trees never meet (Dynamic Trees would take them for one). Without Dynamic Trees the island has simple trees of logs and leaves in the same places.
- **Life**: bushes and grass. Only birds spawn: parrots, and with the mods installed seagulls and crows (Alex's Mobs), cardinals, robins and finches (Naturalist).

The far terrain uses the same column code. The GPU kernels do not know the island, so `ownLandReaches` sends such an area to the CPU, as for the Arctic.

## Settings (`novigen-common.toml`, also in the settings screen)

`generateRibbenCaves`, `ribbenCaveLight`, `ribbenCaveFog`, `generateAcidicPlain`. All are on. The first and the last apply to new chunks.

## Tests

`NovigenRibbenTest`: limits of the halls, the same column in any order, a hall under the middle of every island, the caves lie only under the island and never open into a sulfur cavern, an island on every seed and none at spawn, the island stands alone and fades into
the sea in steps, the switches. `ColumnParityTest.columnsOfTheAcidicPlainEqualTheColumnsSeedGenBuilds`: chunks of the island equal the far terrain block by block.
