# Novigen: rivers

`NovigenRivers` decides where rivers run, `NovigenTerrain` and `NovigenColumns` cut them out of the ground. A river only ever takes ground away. Where it meets deeper water (the sea, a sound, a pond, another river) the deeper bed stays, so no bank can stand in the water.

## The network

- One node per cell of 448 blocks. Every land node drains along the cheapest way to the sea, so rivers form trees that end in the sea. There are no closed rings and no dead ends.
- Edges of the grid cannot cross (of two diagonals only the shorter one is open). Where two rivers arrive at the same node side by side, the smaller one ends at the first point where it touches the other. `NovigenRiversTest.riversDoNotCross` checks this.
- The more springs drain through a river, the wider it is. It starts as a hollow in the ground that deepens until it reaches the water.
- About half of the massifs let rivers through, the others are bypassed (`NovigenRivers.cost`).
- All of it is a pure function of the seed. Real chunks, the biome layer and SeedGen ask the same `NovigenRivers.at`.

## Carving

`NovigenTerrain.computeHeightF` uses four numbers per column: distance to the bank, half width, bend and tunnel.

- `carveValley`: a wide flat valley with gentle sides, cut into higher land.
- `carveChannel`: the bed and its banks. The outside of a bend is deep and steep, the inside shallow.
- `carveMouth`: the bed runs out on the sea floor, and only where the floor is higher than the bed.

The canyon country and its dry washes are gone with the Badlands. In the Highland Savanna, which took their place, the mountains keep 130 blocks off every river
([novigen-highland-savanna.md](novigen-highland-savanna.md)).

## Under the mountains

`NovigenColumns.carveMountainRiver` (config `riversThroughMountains`) carries the river through a massif in one cave: the same bed as outside, rock ledges beside the water, an arched roof, halls under thick rock with pillars on the ledges only. Water and headroom never break off between the two mouths (`NovigenTerrainRiverTest.riversRunThroughMountainsWithoutABreak`). Cave formations grow on its ceiling like in any other cave.
