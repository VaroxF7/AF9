# Rocks in the land

How the rock prefabs ([how they are made](novigen-sand-swept-savanna.md#the-rocks)) are used. Janne's rule (2026-12-26): put them together to form a bigger rock, a hill or a mountain, set them as small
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

## In groups: where a mountain was
Janne (2026-12-26): "they are rocks, so where do they come from?" A rock is what rain and wind left of a mountain, or a piece of it that fell down. So nothing stands just anywhere, and hardly anything stands alone.

![Dunes, green plain, a cold mountain side, snowy land](pr-images/novigen-rocks-where-a-mountain-was.jpg)

| country | how they stand |
| --- | --- |
| dunes, sea islands with mesas | many together (5 to 9, about 7) in a row: the last of a ridge that the sand has not covered |
| green biomes | 2 to 4 together, a first small bit of rock before the hills; about every fourth place has a single one |
| Emerald Mountains, snowy, frozen and bare cold land | 2 or 3 that break out of a mountain side like spikes of a cliff, or lie at the foot of one. Never on a summit, never in flat land (`brokenOut`) |
| Sand Swept Savanna | its own three grids (`NovigenSandSweptRocks`), every rock with one to four others against it |

- `NovigenSandSweptRocks.group` sets the others: each is moved out from the first one until it only just touches the group. If none fits, the place stays empty (only a great mesa may do without). A group reaches at most
  `GROUP` or `GREAT_GROUP` blocks from its first rock; the chunks look that far.
- Places: some cells of 192 blocks (`landmarkOfCell`), more on the way to the mountains (`leadInOfCell`, cells of 88 blocks): their number grows with `climb`, how much higher the land gets within 260 blocks.
- `brokenOut`: the ground climbs by 8 blocks within 26 and by 15 within 64, or it is level and climbs by 20 within 64. In the snowy woods and plains, which have low hills only, 0.42 of that.
- In the cold biomes great mesas and castles stand near the mountains too, in cold stone: in some cells of 420 blocks (`tableOfCell`).
- **No arches on the land.** `arch` and `double_arch` (`NovigenSandSweptRocks.ENTRANCES`) are kept for the entrances of the great caves that are to come.

## The stone fits the biome
`NovigenRockLook` swaps stones when a rock is set (slabs with them), the prefab stays as it is.

| country | rocks | stone |
| --- | --- | --- |
| green biomes | mossy crags | as carved: grey with near-black hollows, moss and grass |
| Emerald Mountains | mossy crags | grey rock of the range, dacite edges (no white chalk: single white blocks made the rocks look torn); snowy grey rocks from five blocks under the snow line, frozen ones from 45 blocks above it |
| dunes | desert rocks, buttes, towers, tors, spires | warm limestone and sandstone, a little darker than the sand, packed mud in the hollows, dune sand on the ledges |
| Highland Savanna | desert rocks and mossy crags, placed by `NovigenHighlandRocks`, never the same one twice within 204 blocks | white terracotta of the massifs, brown in the hollows, grass on the ledges |
| Sand Swept Savanna | desert rocks, buttes, spires | as carved: granite, terracotta and a pale face |
| snowy plains, taigas, groves, slopes | all | cold stone under snow, some of it frozen |
| ice spikes, frozen and jagged peaks | all | cold stone frozen over, some of it under snow |
| windswept hills, stony peaks, cold desert, crag, pine barrens | all | bare cold stone |

**None in the tundra** (Janne, 2026-12-27). Its brown ground has no snow, and there the pale cold stone with its light gravel looked like snowy rocks. It is in no country, and no rock of the land beside it reaches over its
border (`NovigenRockHills.inTundra`).

### Cold variants
Janne's wish (2026-12-26): snowy, frozen and cold stone variants of each rock. There are no extra prefab files: `NovigenRockLook` changes the stone and `NovigenRockCover` lays the cover over any prefab by its shape, so all 57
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

Tests: `NovigenRockHillsTest` (nothing floats, the same from every chunk, no walls round a hill, groups and places per country, stones per country, cold variants of every prefab).
