# Rocks in the land

How the rock prefabs ([how they are made](novigen-sand-swept-savanna.md#the-rocks)) are used. Janne's rule (2026-12-26): put them together to form a bigger rock, a hill or a mountain, set them alone as small
landmarks where the land climbs to the mountains, and make them fit every biome.

![Rock hills in the plains, the Emerald Mountains, the dunes and the Sand Swept Savanna](pr-images/novigen-rock-hills.jpg)

## Together: rock hills
`NovigenRockHills.Hill`. A dozen rocks (4 to about 27) grown into each other on a rise of the ground: one raised in the middle, a ring close round it that hides its foot, looser rings down the sides, the last ones
loose round the foot.

| size | radius | rise in the plains | rocks on top add |
| --- | --- | --- | --- |
| tor | 52 | 16 | 15 to 20 |
| hill | 78 | 23 | 20 to 25 |
| small mountain | 112 | 34 | 25 to 30 |

- The rise is part of the terrain: `NovigenBiomeSource.heightAt` and `heightFAt` add it, `naturalHeightAt` is the land without it. So the surface rules of each biome cover it like any other ground: grass and scree, snow, dune
  sand in smooth layers, red beds. Trees, plants, villages and Noviux SeedGen see it as ground too. The GPU height kernel does not know it; a column with a hill is always worked out on the CPU.
- One hill at most in a cell of 384 blocks, and wholly inside it, so a column looks in one place only. The hill comes first: mesas and single rocks keep clear of it.
- It stands in open land of one kind: plains, sunflower plains, meadows and the open green biomes of Biomes O' Plenty (`NovigenRockLook.OPEN_GREEN`), Emerald Mountains, dunes, Sand Swept Savanna, and the
  snowy, frozen and bare cold biomes (sets `SNOWY`, `FROZEN`, `STONY` in the same class).
- Steps of bare rock break its flanks here and there (`ledge`), none in the dunes.

## Alone: landmarks
- One in most cells of 192 blocks, at a place where the ground is gentle enough (`landmarkOfCell`). In the dunes every third is an arch, a balanced rock or a group of spires.
- More on the way to the mountains (`leadInOfCell`, cells of 88 blocks): their number grows with `climb`, how much higher the land gets within 260 blocks. None in flat land.
- In the cold biomes the great mesas, windows and castles stand too, in cold stone: in some cells of 420 blocks (`tableOfCell`).
- The Sand Swept Savanna has its own three grids (`NovigenSandSweptRocks`).

## The stone fits the biome
`NovigenRockLook` swaps stones when a rock is set (slabs with them), the prefab stays as it is.

| country | rocks | stone |
| --- | --- | --- |
| green biomes | mossy crags | as carved: grey with near-black hollows, moss and grass |
| Emerald Mountains | mossy crags | grey rock of the range, pale chalk edges; snowy grey rocks from five blocks under the snow line, frozen ones from 45 blocks above it |
| dunes | desert rocks, arches, spires | warm limestone and sandstone, a little darker than the sand, packed mud in the hollows, dune sand on the ledges |
| Highland Savanna | desert rocks and mossy crags, placed by `NovigenHighlandRocks`, never the same one twice within 204 blocks | white terracotta of the massifs, brown in the hollows, grass on the ledges |
| Sand Swept Savanna | desert rocks, buttes, spires | as carved: granite, terracotta and a pale face |
| snowy plains, taigas, groves, slopes | all | cold stone under snow, some of it frozen |
| ice spikes, frozen and jagged peaks | all | cold stone frozen over, some of it under snow |
| windswept hills, stony peaks, tundra, cold desert, crag, pine barrens | all | bare cold stone |

### Cold variants
Janne's wish (2026-12-26): snowy, frozen and cold stone variants of each rock. There are no extra prefab files: `NovigenRockLook` changes the stone and `NovigenRockCover` lays the cover over any prefab by its shape, so all 58
rocks, and every rock that is added, have all 12 of them.

![Bare, snowy and frozen rocks in four kinds of stone](pr-images/novigen-cold-rocks.jpg)

| stone | body | second | light edge | hollow | odd patch |
| --- | --- | --- | --- | --- | --- |
| grey | stone | andesite | dacite | smooth basalt | tuff |
| dark | phyllite | shale | gabbro | blackstone | dolomite |
| pale | quartzite | chalk | calcite | andesite | diorite |
| granite | granite | rhyolite | diorite | smooth basalt | gabbro |

- **Bare** (`COLD_`): gravel where the soil was, nothing green.
- **Snowy** (`SNOWY_`): snow blocks and thick layers on the level parts, thin on the edges and deep in the corners. Walls, single teeth and what lies under an overhang stay bare. Never one layer of snow.
- **Frozen** (`FROZEN_`): rime on the level parts, wide runs of glacier ice down the walls (deep ice only in the heart of the widest), icicles under the overhangs.
- The kind of stone changes over about 900 blocks and the cover over about 420, and a hill has one of each, so the rocks of a neighbourhood belong together.
- The game's own snow step lays one layer on everything in the cold. `NovigenSnowCleanup.restoreRocks` takes it off the rocks again.

To add a kind of stone: five stones in `NovigenRockLook.Cold`, three looks, and the pick in `NovigenRockHills.cold`.

To add a country: a look with its stone pairs, a `Country`, and its line in `chance`, the heights in `hillOfCell` and `look`.

Tests: `NovigenRockHillsTest` (nothing floats, the same from every chunk, no walls round a hill, stones per country, cold variants of every prefab).
