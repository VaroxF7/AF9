# Novigen cave biomes: Ice Caves, Sand Caves, Volcanic Caves

Three cave biomes of Novigen's own (`novigen:ice_caves`, `novigen:sand_caves`, `novigen:volcanic_caves`), placed by
`NovigenBiomeSource.caveBiomeAt` and dressed by `NovigenCaveBiomes` during decoration. Lava tubes are carved by `NovigenLavaTubes`.
All code is written for Novigen. Nothing is copied from Terralith (its licence forbids copying) or from any other mod. The look is modelled on
real caves. The Sulfur Caves (`novigen:sulfur_caves`): `docs/novigen-sulfur-caves.md`. Every other cave and the vibrant caverns (`novigen:vibrant_caverns`): `docs/novigen-rock-caves.md`. The red caves below the volcanic ones (`novigen:ribben_caves`): `docs/novigen-ribben.md`.

## Where they appear

| Biome | Under | Heights | Share |
|---|---|---|---|
| Ice Caves | snowy land (base temperature below 0.15), the cold edge of the cold band, mountains near the snow line | full above y=8, none below y=-24 | about 60% of the caves under snowy land |
| Sand Caves | deserts, dunes, mesas, the Highland Savanna (red sandstone and terracotta under the Highland Savanna and red deserts) | full above y=16, none below y=-8 | about 60% of the caves under deserts and the Highland Savanna |
| Volcanic Caves | everywhere deep down, more under hot climates, most under volcanic land | below y=-8 (below y=24 under volcanic land), full 16 blocks deeper | about 13% of the underground below y=-24 |

Rules kept from the other cave biomes: never in the top 16 blocks under the ground and never above y=50. Deep dark keeps priority (only the vibrant caverns go before it), because
ancient cities need it. Lush, dripstone and Terralith caves fill the rest. Land kinds come from biome ids and climate, never from tags,
because tags are not bound yet when the biome source is built.

## What they look like

- **Ice Caves** (Eisriesenwelt, glacier caves): dark frostrock with big bodies of glacier and deep ice in it, rimed rock around them, one ash layer through the ice of a place;
  floors of rime, gravel and clear frozen pools. Growths and the big glacier caves: `docs/novigen-ice-caverns.md`.
- **Sand Caves** (sandstone caves, slot canyons): wavy, cross-bedded bands of sandstone (red sandstone and terracotta under the Highland Savanna). Floors
  have sand drifts smoothed with Novigen's sand layers. Walls get honeycomb weathering (tafoni) and fossil bone spines, and rarely there is
  suspicious sand with desert-pyramid archaeology loot. There are no stalactites, because real sandstone caves have none.
- **Volcanic Caves** (lava tubes, Fingal's Cave): Novigen basalt with columnar streaks, glassy smooth-basalt linings, blackstone zones, thin
  tuff ash beds, magma spots and calcite crusts. Floors get Fingal's Cave basalt column clusters and lava pools. Basalt walls grow
  lavacicles. Lava tubes are round tunnels (floor at y=-52 to -28, 5 to 13 blocks wide) with a lava river sunk into the floor and a ledge
  along both walls.

## Lava safety

Cave fluids stay off (`generateCaveFluids=false`), and the lava here is separate from them (`volcanicCaveLava`). Lava is placed only where
every side and the block below hold it. The tube carver predicts the caves of the neighbouring chunks. At decoration time, when every chunk
around is carved, `NovigenLavaTubes.sealOpenLava` turns any lava with an open side into magma crust. Pools check the real blocks around them.

## Config (`novigen-common.toml`, also in the Novigen settings screen)

- `generateCaveBiomes` (default true): all three biomes, their dressing and the lava tubes.
- `volcanicCaveLava` (default true): lava pools and tube rivers. When off, the tubes stay dry.

Both apply to new chunks only.

## SeedGen and the GPU kernels

Nothing to mirror. The biomes change no terrain height. The tubes stay more than `ENTRANCE_DEPTH + 4` blocks under the ground, below the
zone SeedGen reproduces (the column parity test runs the entrance-only carve, which skips the tubes). The OpenCL kernels compute height
only.

## Tests

`NovigenCaveBiomesTest`:
- biome shares and heights over 3 seeds
- land kinds from biome ids
- the biome files load and keep vanilla's feature order (a wrong order stops world loading with "Feature order cycle found")
- tube lava never left open, including after a neighbour's tunnel opens a side
- ice and sand dressing on a small world
- volcanic pools are held
- dressing is the same whichever chunk is generated first

## Cave network update (2026-12-20)

Janne asked for a longer, connected cave system with small ways in from above, wider sand caves and smooth changes between cave kinds.

- **Link tunnels** (`caveLinkTunnels`, default on): a second network of winding tunnels in `NovigenCaveField` (vanilla's 3D spaghetti recipe with
  its own noises `novigen_link_*`, a slightly wider cut). It crosses the vanilla caves everywhere, so they join into one longer system.
- **Small entrances** (`generateCaveShafts`, default on): one winding ramp per 64x64 cell in 80% of the cells, 2 to 3 blocks wide, sloping 25 to
  45 degrees down for 18 to 32 blocks and ending in a small room. They are a pure function of the seed and the column's ground height, so they
  are cut by real chunks and by SeedGen (inside its 34 block zone) in exactly the same way. They are never ravines: the tests demand that no new
  opening is bigger than 60 columns.
- **Sand caves 1.2x wider**: `NovigenBiomeSource.sandCaveWeight` (0..1, the sand cave mask softened at its edge) is sampled on the field's
  lattice, and the tube, spaghetti and cheese thresholds grow with it, so tunnels are about 1.2x wider in diameter and the width blends smoothly
  over the zone's edge.
- **Smooth cave biome transitions**: `NovigenCaveBiomes.Pass.blendedKind` pushes the kind lookup around by up to 7 blocks of smooth noise and
  mixes the two kinds with a finer noise, so ice, sand and volcanic rock grade into each other over a band of patches (no straight plane).

SeedGen: the field is shared, so nothing needs mirroring. `NovigenCaveNetworkTest` covers the widening, the entrances, connectivity and field
reuse; `ColumnParityTest` compares the entrance-only carve with the full carve.
