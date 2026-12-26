# Sand Swept Savanna

The dry, balanced-warm country between the desert and the savanna: sand drifts, pockets of dry soil with acacias, and red rock.

## Where it is
`NovigenBiomeSource.sandSweptRegion` (mirrored in `biome_tree.cl` as `nov_sand_swept_region`): a slow noise takes connected stretches out of the hot dry land. The
threshold is highest in the driest land so the desert keeps its share, and lowest on the warm edge; `NovigenLandmarkShareTest` and `NovigenBiomeDistributionTest` hold the shares. It used to be a pick of the arid and savanna pools only, which
gave small scattered patches; a few pool entries are left.

| seed | share of land before | after | biggest patch before | after |
| --- | --- | --- | --- | --- |
| 5807981371709050635 | 2.60% | 6.72% | 1.08 km2 | 2.71 km2 |
| 12345 | 1.66% | 3.85% | 1.55 km2 | 1.43 km2 |
| -42 | 3.89% | 6.29% | 1.56 km2 | 2.75 km2 |

With the 10,000 block continents of PR 479 the shares are 6.03%, 2.75% and 11.01%, and the biggest patches 2.72, 1.96 and 7.94 km2.

## The rocks
Every rock is a prefab: a Sponge schematic (`.schem`, version 2) in `data/novigen/prefabs`, carved block for block by `tools/sand_swept_prefabs/prefabs.py [name ...]` and set into the ground by
`NovigenPrefab`. The set is our own work in the style of two builders (a mesa by 3exu, desert rocks and mossy rocks by Calven). None of their builds is copied (Calven sells the originals).

| prefabs | grid | where |
| --- | --- | --- |
| `sand_swept/large`: prow mesa, broken table, castle, horseshoe, window mesa, shelf, leaning mesa | 272 blocks | Sand Swept Savanna |
| `sand_swept/medium`: butte, tower, arch, double arch, spires, twin spires, balanced rock | 128 blocks | Sand Swept Savanna |
| `sand_swept/small`: 29 desert rocks, three rubble heaps, two ledges | 60 blocks | Sand Swept Savanna, clear of the bigger ones |
| `mossy_rocks`: ten grey crags (peaks, twins, crests, overhanging brows, ramps) | see [Rocks in the land](novigen-rocks-in-the-land.md) | the biome tag `novigen:mossy_rocks` (plains, meadows, forests, taigas), the Emerald Mountains |

- How the rocks form hills, stand alone and change their stone from biome to biome: [Rocks in the land](novigen-rocks-in-the-land.md).
- `NovigenSandSweptRocks` and `NovigenRockHills` choose place, prefab and one of eight turns (four rotations, mirrored or not) from the seed and the position alone, so every chunk and Noviux SeedGen get the same rock.
  A cell tries several places until the ground carries the rock.
- The foot follows the ground, the upper part stays level. Overhanging parts that would lose their hold on uneven ground are left out (`dropLoose`), a test looks for floating blocks.
- Rocks keep clear of the start positions of structures that shape their ground (villages, outposts). Parts of other structures are spared per column.
- To add a rock: put the `.schem` into the folder and its name into the list of the class. Its offset's y says how deep it stands in the ground. A prefab may use any block of Minecraft and Novigen; an unknown one is an error the prefab test finds.
- Blocks: mostly the stones the two builders use (granite, terracotta, light gray and white terracotta, sandstone, dripstone, dead coral blocks; tuff, stone, andesite, deepslate for the grey rocks) with six stones and two dry tufts of our own (`NovigenRedRocks`, assets from `tools/gen_red_rock_assets.py`). No wood.
- Slabs: every stone steps down in its own slab. The game's stones without one get theirs from `NovigenRedRocks` (terracottas, packed mud, dead coral blocks) or from the cave slabs (`NovigenCaveSlabs`: tuff, moss, dripstone, gneiss, dacite, claystone).

### How the rocks get their look
The numbers come from measuring the pictures of the two builders' rocks. The shapes are drawn from a seed, so they are our own and no two are alike.

**Desert rocks** (`boulders.py`: `desert_rock(seed, kind)`, kinds in `shape`; to get more, raise the count in `prefabs.py` and `NovigenSandSweptRocks.DESERT_ROCKS`)
- About 24 long and 10 to 18 high: one to five round bodies that rest on each other with a dark joint between them. The surface follows the curve in steps of one block, plates in it lie one block deeper.
- One pale face (`pale_rock`, sandstone), a body of granite with slanting streaks of terracotta, a tail of mauve, striped and grey. The border between them is stepped.
- Level dark cracks with dead coral and dry grass, stepped stones round the foot.

**Mossy grey rocks** (`mossy_rock(seed, kind)`)
- Steep crags of several buttresses that stand in front of each other, cut into standing plates 1 to 2 wide and 2 to 8 high, up to two blocks deep, with upright slots and holes.
- The depth comes from the stones too (`mossy`): nearly black deepslate in every hollow and on the damp side, tuff and stone between, light stone on what stands out, a few warm patches.
- Moss lies in clumps on the flat tops and hangs down one to three blocks. It never covers a whole slope.

**Mesas, arches and spires** (`carve.py`, then `boulders.flute`)
- Terracotta walls in standing plates 1 to 2 wide and 3 to 8 high, a ragged granite rim under the sand, upright mud seams, a mauve foot. Dark stones only in slits.
- `plates`, `knobs` and `calm` take away lumps and single odd blocks.

**Slabs** (`carve.py`: `halves`, for every rock)
- Where the rock beside a ledge goes on upward, a half block fills the corner; where it falls away, the edge is taken down by half a block. Undersides of overhangs get the same upside down. About a quarter to a third of the tops of the small rocks are half blocks.
- Upright walls keep their full steps, that is where the depth comes from. No single half blocks, and no plants on half blocks.
- `least` sets how much is rounded: lower is rounder.
