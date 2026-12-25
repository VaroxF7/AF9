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

## The rocks (`NovigenSandSweptRocks`)
| shape | grid | what |
| --- | --- | --- |
| Mesa | 224 blocks | half length 23 to 80; walls of shards that hang from the rim or stand on the ground, deep gullies, dark slits; a long curved prow, a hooked shoulder over a flight of steps, thick beds on top, a tapering spire; at the foot sand steps, red ledges, broken fins and fallen blocks |
| Butte, arch, spires | 112 blocks | small mesas, a fin with a window, groups of spires |
| Desert rock | 56 blocks | blocky rock from grey through red to cream, leaning head, hollow flank, skirt of broken slabs; keeps clear of the mesas |

Shards come from jittered cells (`Cell`): a piece is the same over its whole width, so its edges are straight. Fine noise only gave a striped curtain. Pieces that depend on a column's own ground (ledges, fins, skirts) must not be hollow, `settle` cannot see them.

- Pure function of seed and position, written per chunk in the decoration step before the trees. Noviux SeedGen runs the same step.
- Pieces that the noise cuts off are found once per rock (`settle`) and left out, so nothing hangs in the air.
- Rocks need level ground inside the biome and keep clear of the start positions of structures that shape their ground (villages, outposts). Parts of other structures are spared per column.
- Blocks: terracotta, granite, packed mud, brown and light gray terracotta, orange terracotta (desert rocks), sandstone, andesite. No wood.
- Plants: dry grass (Biomes O' Plenty) and dead bushes on sand, also on top of the mesas, dead coral on bare rock.
