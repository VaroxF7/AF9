# Novigen's oceans and the Arctic

Janne (2026-12-24): a complete redesign of the oceans, deeper, with far more plants and animals, each ocean with its own terrain, life, colours and mood; Subnautica
is the reference, but realistic, no science fiction. The Frozen Ocean became **Arctic Serene**, the **Breakaway Ocean** lies between it and the Cold Ocean, and
**The Arctic** is the rarest and biggest frozen land of the world.

Everything is our own code, models and textures, except the landmasses of the Arctic ([credits](novigen-arctic-credits.md)). Nothing of Subnautica, Hytale,
Terralith or Upgrade Aquatic was copied; the animals and plants are real species.

## The six seas

| Ocean | Climate | Deep floor | Terrain | On the floor | Animals (Novigen's own) |
|---|---|---|---|---|---|
| Warm | over 0.30 | 62 | coral platforms with spurs and channels, lagoons, atolls, flat-topped pinnacles, blue holes | coral colonies, sponges in groups of one colour, sea grass meadows and white sand between them, giant clams, starfish | fusiliers, manta and sting rays, reef sharks, moon jellyfish |
| Lukewarm | 0.10 to 0.30 | 72 | plateaus in steps of 9 to 13 blocks, sandy channels between them | sea grass meadows, red on the deeper slopes, kelp groves, a few small reefs, sea whips | sardines, fusiliers, rays, moon jellyfish, ocean sunfish, reef sharks |
| Ocean | -0.10 to 0.10 | 86 | kelp banks, rolling hills, craggy reefs, ravines | kelp forests to the surface with giant kelp in their heart, sea grass, urchins, anemones | sardine shoals, humpback whales, blue sharks, sunfish, jellyfish, spider crabs |
| Cold | -0.36 to -0.10 | 110 | sharp ridges, groves of rock spires up to 55 blocks tall, trenches down to 140 | tall kelp forests down to 58 blocks, heaps of boulders, gardens of soft coral on rock, sea pens on mud, tube worms round vents | lion's mane jellyfish, spider crabs, Greenland and blue sharks, humpbacks |
| Breakaway | -0.48 to -0.36 | 96 | moraines, till banks, furrows ploughed by icebergs | kelp and sugar kelp, algae and brinicles under the floes | polar cod, belugas, narwhals, walruses on the floes, humpbacks, crabs |
| Arctic Serene | under -0.48 | 104 | wide glacial troughs with flat silt floors, smooth banks, whaleback rocks | feather stars, soft corals, glass sponges, sparse | narwhals, belugas, Greenland sharks, walruses, polar cod |

Depths are blocks under the sea level (63). Before, every ocean ended at 60 on one smooth slope. The shore itself stays gentle everywhere (`NovigenOceanTest`).

Squid, dolphins, cod, salmon and tropical fish of the game stay. With Alex's Mobs its orcas and seals live in the polar seas, with Critters and Companions its dumbo
octopus in the cold deep; `novigen:add_optional_spawns` leaves out what is not installed.

## Code

| What | Where |
|---|---|
| sea floors, a pure function of place, coast distance and climate | `NovigenOcean`, on the graphics card `ocean.cl`, line for line |
| rock, sand, mud, rubble, vents, flooded caves | `NovigenSeabed` |
| plants | `NovigenSeaLife`, reefs `NovigenReef`, the shapes of the big corals `CoralShape` |
| corals as trees of Dynamic Trees | `novigen.compat.dt`, data in `resources/trees/novigen` |
| floes, icebergs | `NovigenIce`, `NovigenBergs` |
| the Arctic: where it lies, its ground, its cover, its plants | `NovigenArctic`, `NovigenArcticMap`, `NovigenArcticGround`, `NovigenArcticLife` |
| animals (swimming, gliding, drifting, crawling; whales come up to breathe and breach) | `novigen.entity`, models `client/sea`, drawn from `assets/novigen/sea_models/*.json` |
| light and colour under water | `OceanAtmosphere` (setting `oceanLight`) |

Where two oceans meet, both floors are computed and mixed over a few hundred blocks, so there is no line. The generators for textures, animals and biome files are
`tools/gen_sea_assets.py`, `tools/gen_reef_assets.py`, `tools/gen_sea_animals.py` and `tools/gen_sea_biomes.py`; change those, not the generated files.

**The plants of the game are the main plants.** Kelp, sea grass, corals, fans and sea pickles of Minecraft grow in all oceans but Arctic Serene; Novigen's own plants are
accents between them. The biome files leave the game's own kelp and grass features out because `NovigenSeaLife` places the same blocks itself, so that they follow the
terrain. Nothing is strewn evenly: grass stands in meadows, kelp in groves with lanes between them, everything else in small clumps of one kind (`Spot.clump`).

**Reefs are colonies.** `NovigenReef.Plan` lays out mounds, thickets, table corals, sea plumes, sponge rocks and anemone beds, each of one colour, with sand between them.
The big corals are trees of Dynamic Trees (its API only, the mod is MIT; no add-on for the sea existed): branches that taper, a root block of coral rubble, felled as a
whole with an axe or pickaxe. They grow from a young coral, by themselves or with bone meal, block by block into the shape that `CoralShape` gives their place. Without
Dynamic Trees the same shapes are built from plain coral branches at once. All of it keeps 3 blocks of water above, in 7 to 42 blocks of water.

**Same in the far terrain.** SeedGen decorates chunks in another order than the game. So every column of the sea floor draws random numbers of its own
(`NovigenSeaLife.reseed`), nothing small is planted outside the chunk that is being decorated, and what crosses chunk borders (colonies, boulders, groves) follows from
the seed and the ground alone. Checked with the SeedGen self check in five areas of the four milder oceans: the top block is the same in every column, 99.3 to 100 % of the whole columns are.

**Animal numbers.** Two mob categories of their own (`novigen_sea_life`, cap 16, and `novigen_shoals`, cap 34) keep the seas full without taking the place of the game's
squid, dolphins and fish.

**Light under water.** The game takes one level of daylight per block of water, so all below 15 blocks was black. Under water, daylight now fades with the depth of the
camera over 78 to 115 blocks instead, further in the clear warm seas than in the cold ones, each ocean has its colour and its range of sight (80 to 130 blocks), and trenches and sea caves need a lamp. Only fog and light map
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

## Other mods

- **Streams Reflowing**: see [streams-reflowing.md](streams-reflowing.md).
- **Immersive Weathering**: the polar biomes are in its `icy` tag (frost and icicles grow and stay there); permafrost, silt, frosty plants, frost on bare rock and the icicles under the ledges of ice cliffs are placed by Novigen where they belong. Its own features, which cover whole slopes with upright ice spikes and frost, are off there (`no_wild_frost_arctic`): the snow and ice fields stay smooth, and what they place depends on the order in which chunks are made, so far terrain could not match it.
- **YUNG's Better Ocean Monuments**: the monument stands on the sea floor instead of at a fixed height (`compat_packs/betteroceanmonuments`), and only where the water covers its 63 blocks (`NovigenChunkGenerator.createStructures`).
