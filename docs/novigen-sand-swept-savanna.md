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
| `sand_swept/small`: five desert rocks, four desert boulders, rubble, ledges | 60 blocks | Sand Swept Savanna, clear of the bigger ones |
| `mossy_rocks`: crag, brow, pair, low | 192 blocks | the biome tag `novigen:mossy_rocks` (plains, meadows, forests, taigas) |

- `NovigenSandSweptRocks` and `NovigenMossyRocks` choose place, prefab and one of eight turns (four rotations, mirrored or not) from the seed and the position alone, so every chunk and Noviux SeedGen get the same rock.
  A cell tries several places until the ground carries the rock.
- The foot follows the ground, the upper part stays level. Overhanging parts that would lose their hold on uneven ground are left out (`dropLoose`), a test looks for floating blocks.
- Rocks keep clear of the start positions of structures that shape their ground (villages, outposts). Parts of other structures are spared per column.
- To add a rock: put the `.schem` into the folder and its name into the list of the class. Its offset's y says how deep it stands in the ground. A prefab may use any block of Minecraft and Novigen; an unknown one is an error the prefab test finds.
- Blocks: six red rock stones with stairs, slabs and walls plus two dry tufts (`NovigenRedRocks`, assets from `tools/gen_red_rock_assets.py`), granite, sandstone, dead coral blocks, terracotta. No wood.

### How the rocks are smoothed
The rules come from looking closely at the two builders' rocks, `tools/sand_swept_prefabs/carve.py` applies them:
- A rock is a smooth round body (`boulder`). Its surface is laid in flat plates, lying (3 to 6 wide, 1 to 3 high) or standing (2 to 4 wide, 2 to 5 high), that differ from their neighbours by about one block.
- `plates` gives every face that shows a least size, `grooves` closes upright grooves and pits one block wide, `knobs` takes small lumps off the crowns.
- `halves` steps the tops and the undersides of overhangs down in half blocks (slabs). There are no single stairs and no loose blocks.
- `paint` gives whole plates one stone, in zones with clear borders (grey, red, cream), `calm` removes single odd blocks. Dark level cracks are the only deep cuts.
- Moss covers about two fifths of the tops of a mossy rock.
