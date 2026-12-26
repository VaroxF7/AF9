# Novigen's oceans and the Arctic

Janne (2026-12-24): a complete redesign of the oceans, deeper, with more plants and animals, each ocean with its own terrain, life, colours and mood, realistic, no science
fiction. The first version (after Subnautica) was turned down the same day: "the ocean biome redesign isn't like Minecraft or Hytale at all". The seas are now built by the
rules of those two games, below. The Frozen Ocean became **Arctic Serene**, the **Breakaway Ocean** lies between it and the Cold Ocean, and
**The Arctic** is the rarest and biggest frozen land of the world.

Everything is our own code, models and textures, except the landmasses of the Arctic ([credits](novigen-arctic-credits.md)). Nothing of Subnautica, Hytale,
Terralith or Upgrade Aquatic was copied; the animals and plants are real species.

## How the seas are built

What the oceans of Minecraft (since 1.13) and Hytale have in common, measured in the game data of the one and in pictures of the other:

1. **Most of the floor is empty and calm.** Four of five neighbouring columns are level, all steps on open ground are one block high and lie 4 to 10 blocks apart, like the
   contour lines of a map. No bumpy noise anywhere.
2. **Few levels, sudden drops.** A shelf 12 to 20 blocks deep, a plain 34 to 52 deep, basins of 56 to 84. The way down is a cliff in one place and a long ramp in the next.
3. **One block for the whole floor**, sand in warm water and gravel in cold, a second one in patches 10 to 30 blocks wide. Rock shows on cliffs, pillars and reef mounds only, in
   level bands 3 to 6 blocks thick; every ledge has loose ground on it.
4. **One thing at a time.** Two or three kinds of plants per ocean, in patches with a clear border: kelp on a quarter of the columns of a forest, stalks of every height, lanes
   between them; grass on less than half of the columns of a meadow; open ground between the patches.
5. **Corals are solid bodies of one colour** on mounds of rock, close together and with every colour next to every other, with sand and sea grass between them; wide open
   sand between the mounds.
6. **Strong blue water**: from above the colours the game gives its oceans, inside a clean azure haze that turns far cliffs into silhouettes.
7. **Mostly open water in the cold.** Ice drifts on it and never closes it.

## The six seas

| Ocean | Climate | Shelf, plain, basin | Terrain | On the floor | Animals (Novigen's own) |
|---|---|---|---|---|---|
| Warm | over 0.30 | 12, 34, 56 | white sand, groups of reef mounds, flat-topped pillars, blue holes in the shelf | corals in 15 colours on the mounds and as shelves on the cliffs, sea grass between and round them, a few kelp forests away from them, a giant clam now and then | fusiliers, manta and sting rays, reef sharks, moon jellyfish |
| Lukewarm | 0.10 to 0.30 | 13, 38, 72 | wide sand terraces, low sand bars, rare outcrops | large sea grass meadows, some of red grass or eelgrass, kelp forests between them | sardines, fusiliers, rays, moon jellyfish, ocean sunfish, reef sharks |
| Ocean | -0.10 to 0.10 | 15, 44, 77 | gravel plains, rounded mounds, flat-floored ravines | kelp forests on close to half of the floor, some with giant kelp, scattered sea grass | sardine shoals, humpback whales, blue sharks, sunfish, jellyfish, spider crabs |
| Cold | -0.36 to -0.10 | 18, 52, 84 | cliffs in two storeys, groups of rock pillars, canyons down to 90 | the tallest kelp, wide forests that crowd at the foot of the cliffs, a little grass, boulders with anemones, vents in the canyons | lion's mane jellyfish, spider crabs, Greenland and blue sharks, humpbacks |
| Breakaway | -0.48 to -0.36 | 18, 48, 76 | low moraines, single cliffs | smaller kelp forests, sugar kelp; floes on the water, more toward Arctic Serene | polar cod, belugas, narwhals, walruses on the floes, humpbacks, crabs |
| Arctic Serene | under -0.48 | 20, 50, 78 | wide bare ground, long rounded rock backs | bare gravel, gardens of feather stars on a few rocks; icebergs | narwhals, belugas, Greenland sharks, walruses, polar cod |

Depths are blocks under the sea level (63). The shore itself stays gentle everywhere (`NovigenOceanTest`).

Squid, dolphins, cod, salmon and tropical fish of the game stay. With Alex's Mobs its orcas and seals live in the polar seas, with Critters and Companions its dumbo
octopus in the cold deep; `novigen:add_optional_spawns` leaves out what is not installed.

## Layers on the sea floor

Janne (2026-12-25): "would it be cool if we do the sand laying / gravel layering in the oceans too?" The one-block steps of open ground are ramps now, as on the dunes and in
the snow: layers of sand, red sand or gravel (`sand_layer`, `red_sand_layer`, `gravel_layer`), as thick as the part of a block by which the ground lies higher than the block it
was rounded to. No step on calm ground is higher than three eighths of a block (`NovigenSeaLayersTest`). Switch: `smoothSeaFloor`.

- **They hold water.** `SandLayerBlock` can be waterlogged, so there is no air around a layer; a layer that loses its ground becomes water.
- **Plants grow out of them.** A plant and a layer cannot share a block, and grass on a whole block of sand beside thinner layers stood on a pedestal. `PlantedLayerBlock`
  (`planted_sand_layer`, `planted_gravel_layer`) is a layer with the foot of a plant in it: sea grass, eelgrass, red grass, sugar kelp, sea pens, sea stars and the stalks of kelp.
  Short plants are lifted with the layer, tall ones stay where they are. Breaking one takes the plant and leaves the layer. `tools/gen_planted_layers.py` writes its files.
  The whole block is drawn in the see-through layer (`NovigenClientInit.renderLayers`): with Continuity in the pack every part of a block is drawn in every layer of it, and
  the grass showed as solid green plates (2026-12-25).
- **Where there are none:** on rock, on the mounds of the reefs, under corals. Clay, mud, silt, till and rubble have no layers; they rise by a whole block where at least half of
  one is due.
- `NovigenSeaLayers` runs last in `NovigenSeaLife`, reads only its own chunk and takes the height from the seed, so far terrain shows the same floor.

Two old faults came to light on the smooth floor and are mended: a hole that a cave carver had cut into the sea floor was filled up with bare rock (`coverRefilledBed`), and
where a canyon of the former Badlands would have run on under the sea, its floor stayed bare rock.

## Code

| What | Where |
|---|---|
| sea floors, a pure function of place, coast distance and climate | `NovigenOcean`, on the graphics card `ocean.cl`, which `tools/ocean_cl.py` writes from it |
| rock, sand, mud, rubble, vents, flooded caves | `NovigenSeabed` |
| layers of sand and gravel on the floor | `NovigenSeaLayers` |
| plants | `NovigenSeaLife`, reefs `NovigenReef`, the shapes of the big corals `CoralShape` |
| corals as trees of Dynamic Trees | `novigen.compat.dt`, data in `resources/trees/novigen` |
| floes, icebergs | `NovigenIce`, `NovigenBergs` |
| the Arctic: where it lies, its ground, its cover, its plants | `NovigenArctic`, `NovigenArcticMap`, `NovigenArcticGround`, `NovigenArcticLife` |
| animals (swimming, gliding, drifting, crawling; whales come up to breathe and breach) | `novigen.entity`, models `client/sea`, drawn from `assets/novigen/sea_models/*.json` |
| light and colour under water | `OceanAtmosphere` (setting `oceanLight`) |

Where two oceans meet, both floors are computed and mixed over a few hundred blocks, so there is no line. The generators for textures, animals and biome files are
`tools/gen_sea_assets.py`, `tools/gen_reef_assets.py`, `tools/gen_coral_kinds.py`, `tools/gen_float_assets.py`, `tools/gen_planted_layers.py`, `tools/gen_sea_animals.py` and `tools/gen_sea_biomes.py`; change those, not the generated files.

**The plants of the game are the main plants.** Kelp, sea grass, corals and fans of Minecraft grow in all oceans but Arctic Serene; Novigen's own plants are
rare accents. The biome files leave the game's own kelp and grass features out because `NovigenSeaLife` places the same blocks itself, so that they follow the
terrain.

**How much kelp.** The first version of these seas had stalks on 1.5 to 5 % of the floor, less than the game itself (5.5 to 8 %), and they ended far under the surface: "why is there
basically no more kelp in the entire oceans" (Janne, 2026-12-24). Now it is about 6 % in the Lukewarm and Breakaway Ocean and 11 to 13 % in the Ocean and the Cold Ocean, one stalk in
three reaches up to 36 or 44 blocks or close under the surface, and some kelp is within 48 blocks of more than nine in ten places there. The Warm Ocean has a few forests on open sand,
away from the reefs, and only Arctic Serene has none. `NovigenSeaLife.grove` says where a forest stands, `NovigenKelpTest` holds the numbers.

**Fifteen corals.** Janne (2026-12-25) showed a line-up of corals in 15 colours from a mod whose files are All Rights Reserved. Five of them are the game's; the other ten are
Novigen's own drawings under own names (`NovigenReefCorals`: lace, sun, lettuce, cactus, hammer, torch, leather, ivory, black and frogspawn coral), nothing was copied. Each has a
block, a coral, a fan and a wall fan, alive and dead, 80 blocks in all. They use the game's own coral classes and tags: out of the water they die, silk touch takes them whole,
bone meal grows them.

**Reefs are formations close together.** On the mounds and thinning out round them a coral formation may stand in every cell of 5 blocks (`ReefFormation`): columns, claws and trees with
bent arms, mounds, tables and arches, 2 to 9 blocks high, each of one colour picked freely, with corals, fans and sea pickles of all colours on their tops and sides. The sand
between them carries sea grass. About a third of the ground of a reef is under corals. One that would run into a larger colony or a stronger neighbour does not grow
(`NovigenReef.Plan.formations`, `NovigenReefTest`).

**Larger colonies stand between them.** `NovigenOcean.reefRock` raises the mounds, `NovigenReef.Plan` lays out the colonies on them: domes, bundles of tubes, thickets, table corals, sea
plumes, sponge rocks and anemone beds, each of one colour. `NovigenReef.shelves` lets flat shelves of coral grow out of cliffs and pillars.
The big corals are trees of Dynamic Trees (its API only, the mod is MIT; no add-on for the sea existed): branches that taper, a root block of coral rubble, felled as a
whole with an axe or pickaxe. They grow from a young coral, by themselves or with bone meal, block by block into the shape that `CoralShape` gives their place. Without
Dynamic Trees the same shapes are built from plain coral branches at once. All of it keeps 3 blocks of water above, in 7 to 42 blocks of water.

**Sargassum along the coasts.** Mats of golden weed drift on up to 13 blocks of water, only along some stretches of coast of the warm, lukewarm and temperate seas (`NovigenSeaLife.weedAt`; some 2 % of the
shallow water, Janne found 15 % far too much): single
leaves round the rim, full bushes hanging down into the water under the middle (block state `length`). Bays of land biomes near the sea have no lily pads or duckweed, which only
live in fresh water. Swimmers and boats go through it. The duckweed of the ponds has short roots under it now.

**Same in the far terrain.** SeedGen decorates chunks in another order than the game. So every column of the sea floor draws random numbers of its own
(`NovigenSeaLife.reseed`), nothing small is planted outside the chunk that is being decorated, and what crosses chunk borders (colonies, boulders, groves) follows from
the seed and the ground alone. Checked with the SeedGen self check in eight places of all six oceans: height and top block are the same in every column, 99.5 to 100 % of the whole
columns are; in one place of the Warm Ocean 92.5 %, because the game's own blobs of granite, diorite and ore lie differently inside its rock walls.

**Animal numbers.** Two mob categories of their own (`novigen_sea_life`, cap 16, and `novigen_shoals`, cap 34) keep the seas full without taking the place of the game's
squid, dolphins and fish.

**Light under water.** The game takes one level of daylight per block of water, so all below 15 blocks was black. Under water, daylight now fades with the depth of the
camera over some 130 blocks instead, each ocean has its blue and its range of sight (98 to 130 blocks), and sea caves need a lamp. Only fog and light map
change; shader packs draw their own water and do not use this.

**Open water.** The game freezes water beside any block in a snowy biome, one block at a time, which would close the polar seas around a player. The biome tag
`novigen:open_sea` stops that (AF9 Core, `OpenSeaMixin`).

## The Arctic

At most one landmass in a cell of 20480 blocks, in its coldest place, at least 8000 blocks from the middle of the world and 13000 from the next one; the nearest is 12000 to
20000 blocks from spawn. `/locate biome novigen:the_arctic` finds it. It is up to 7 kilometres across. The climate falls around it (so the seas run through Breakaway Ocean into
Arctic Serene), and all ordinary land sinks away before it.

It has to look like the [reference picture](pr-images/arctic-reference.jpg): low, round snow domes over open bays with snow-capped islands. Half of the land lies under about 50
blocks over the sea and nothing over about 110 (`NovigenArctic.low`; the map itself goes up to 420). About 70 % of the land is snow; bare ice shows in frayed patches low down
toward the sea (`NovigenArcticGround.worn`), about 12 %, and in the walls of four or more blocks a glacier ends in. Steep ground is dark rock, never ice. No cave breaks open in the
snow fields but in a few places. `NovigenArcticTest.itLooksLikeTheReference` holds these numbers.

- `novigen:the_arctic`: the snow domes, glaciers with a few crevasses, dark rock flanks.
- `novigen:arctic_tundra`: the low, ice-free coasts of gravel and brown soil, moss, reindeer lichen, cotton grass, Arctic poppies, shingle; the reindeer of Environmental live here.

The graphics card does not know the Arctic; the areas it reaches are computed by the processor (`arcticReaches`), with the same result everywhere else.

## The Acidic Plain

A red island that stands alone in the open ocean, with two sea biomes of its own that lead over to the ordinary water: `docs/novigen-ribben.md`.

## Other mods

- **Streams Reflowing**: see [streams-reflowing.md](streams-reflowing.md).
- **Immersive Weathering**: the polar biomes are in its `icy` tag (frost and icicles grow and stay there); permafrost, silt, frosty plants, frost on bare rock and the icicles under the ledges of ice cliffs are placed by Novigen where they belong. Its own features, which cover whole slopes with upright ice spikes and frost, are off there (`no_wild_frost_arctic`): the snow and ice fields stay smooth, and what they place depends on the order in which chunks are made, so far terrain could not match it.
- **YUNG's Better Ocean Monuments**: the monument stands on the sea floor instead of at a fixed height (`compat_packs/betteroceanmonuments`), and only where the water covers its 63 blocks (`NovigenChunkGenerator.createStructures`).
