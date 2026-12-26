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
- It stands in open land of one kind: plains, sunflower plains, meadows and the open green biomes of Biomes O' Plenty (`NovigenRockLook.OPEN_GREEN`), Emerald Mountains, dunes, Sand Swept Savanna.
- Steps of bare rock break its flanks here and there (`ledge`), none in the dunes.

## Alone: landmarks
- One in most cells of 192 blocks, at a place where the ground is gentle enough (`landmarkOfCell`). In the dunes every third is an arch, a balanced rock or a group of spires.
- More on the way to the mountains (`leadInOfCell`, cells of 88 blocks): their number grows with `climb`, how much higher the land gets within 260 blocks. None in flat land.
- The Sand Swept Savanna has its own three grids (`NovigenSandSweptRocks`).

## The stone fits the biome
`NovigenRockLook` swaps stones when a rock is set (slabs with them), the prefab stays as it is.

| country | rocks | stone |
| --- | --- | --- |
| green biomes | mossy crags | as carved: grey with near-black hollows, moss and grass |
| Emerald Mountains | mossy crags | grey rock of the range, pale chalk edges; from five blocks under the snow line on snow where the moss was, no grass |
| dunes | desert rocks, arches, spires | warm limestone and sandstone, a little darker than the sand, packed mud in the hollows, dune sand on the ledges |
| Sand Swept Savanna | desert rocks, buttes, spires | as carved: granite, terracotta and a pale face |

To add a country: a look with its stone pairs, a `Country`, and its line in `chance`, the heights in `hillOfCell` and `look`.

Tests: `NovigenRockHillsTest` (nothing floats, the same from every chunk, no walls round a hill, stones per country).
