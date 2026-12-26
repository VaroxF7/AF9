# The islands of the open sea

Janne gave four pictures and a pin (`docs/pr-images/islands-ref-*.jpg`) whose shapes are the base of all islands, not something to copy: a crescent bay with rock spires, table islands with fluted walls,
a terraced island round a lagoon, a big mixed one with red mesas, white dunes and a braided river, and a forested headland on stepped pale rock. `NovigenIslands` makes islands from these parts at random. It replaces the round
"blob" islands of the open sea. The archipelagos of the Normal and Sparse continents, the Arctic and the Acidic Plain are not touched.

![In the game](pr-images/islands-game-giant-spires.jpg)

## An island

- **Where**: four grids of cells, for giant (radius 820 to 1250 blocks), great (330 to 760), middle (130 to 290) and small ones (42 to 112). At most one site per cell, only in open water far enough from the continents, the Arctic, the Acidic Plain
  and bigger islands. A pure function of seed and cell.
- **Outline**, one of seven: crab (arms round a bay), long, horseshoe (lagoon), sprawl, headland (thin pointed capes), crescent, group (several islands with straits). Bays, spits, islets and several scales of warp are set at random on top.
- **Ground**, one to four of six, each with its own part of the island: spires, table, terraces, mesas with dunes, stepped rim, hills. The climate changes how likely each is (mesas in dry places, spires in wet ones), but does not forbid any.
- **Water**: streams run from the high ground to the sea in valleys at sea level, on dune ground in braided arms with sand banks. Around the island a shelf with shoals, bars and sea stacks.
- **Biomes** come from the climate where the island lies, through the same pools as the mainland. Beaches, stony shores, rivers, desert on the dunes and windswept savanna on the mesas follow the ground.

The outline is drawn once per island as a map of true distances to the shore (`NovigenIslandShapes`, one value per 4 to 8 blocks). Everything is measured on it, so beaches, cliffs and the shelf keep their width along any outline.
Greater islands have coarser maps (4, 6 or 8 blocks a point), so making one takes 0.02 s on average and less than 0.2 s for the slowest; the maps are kept in memory (at most about 70 MB, when far terrain shows dozens of islands), the oldest go first.

| Class | Job |
| --- | --- |
| `NovigenIslands` | sites, shore distance, height, streams, sea floor |
| `NovigenIslandShapes` | outlines and the distance map |
| `NovigenIslandReliefs` | heights of the six kinds of ground |
| `NovigenIslandGround` | rock and sand: palettes of TFC rocks (vanilla when TFC is missing), upright ribs or tilted ragged beds, dark hollows, moss on ledges, smooth sand layers |
| `NovigenSandSweptRocks.nearOnIslands` | the desert rock prefabs on the dunes |

## SeedGen and the graphics card

Height, biome and column all go through `NovigenBiomeSource`, which the real chunks and SeedGen share, so the LODs are the same blocks. The OpenCL kernels do not know the islands: `ownLandReaches` sends every area an island
reaches to the CPU, as for the Arctic. The kernels lost the old blob islands, so both sides still agree elsewhere (checked bit for bit with an OpenCL device on the processor, `-Dnovigen.gpu.anyDevice=true`).

## Settings

`generateSeaIslands` (default on, needs a new world) and `islandPlacementChance`, which scales how many cells hold an island.

## Tests and pictures

- `NovigenIslandsTest`: variety, distance to every other coast, no step where the surroundings end, height, biome and blocks agree, true distances.
- `IslandRenderTest` with `ISLAND_SHEET=1` draws maps of many islands into `/tmp/island-sheets`.
- `IslandDumpTest` with `ISLAND_DUMP=list` lists the islands of the test world, `ISLAND_DUMP=3,17` writes their blocks to `/tmp/island-dump`; `tools/islands/voxel.c` draws those in perspective (the trees are stand-ins).

A new kind of ground is a new `Relief` with a height in `NovigenIslandReliefs` and a paint in `NovigenIslandGround`; a new outline is a new `Outline` with its pieces in `NovigenIslandShapes`.
