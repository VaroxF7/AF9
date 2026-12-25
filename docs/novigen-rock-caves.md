# Novigen ordinary caves and vibrant caverns

Janne (2026-12-24): the normal caves should look like Hytale's too, with Immersive Weathering, Novigen and TerraFirmaCraft, a little like the ice caves. The shapes of the
ordinary caves (`NovigenCaveField`) are unchanged; what is new is what their floors, walls and roofs are made of, what grows there, and big vibrant caverns among them. No code, model
or texture of Hytale. TerraFirmaCraft's files (EUPL-1.2) are listed in `CREDITS-textures.md`.

Rules for the look, as in the ice caves: natural rock is most of the picture, everything else lies in big patches of one material, lights are small (level 9 or less) and
stand in groups with dark between them.

## Which caves

Every cave that is in no cave biome of its own (`NovigenBiomeSource.hasOwnCaveLook`): not the ice, sand and volcanic caves, not lush caves, dripstone caves, the deep dark or
Terralith's caves. At all heights, but not within about 22 blocks (17 to 27) of the ground: the far terrain draws cave mouths without the cave passes, so what can be seen
from outside stays bare rock. Measured on 262,144 columns of a generated world: 31 (0.01 %) have a new cave material as their highest block, at big cave mouths.

## Materials (`NovigenRockCaves`, walked by `NovigenCaveBiomes`, kinds `ROCK` and `VIBRANT`)

Moss is the exception (Janne 2026-12-24: "not all caves should be covered in moss"). Ordinary caves are green only in places a cave or two wide (`green`, a wide noise): about
one in six under rainy land, none under dry land, less going down from y=12 and none below y=-28. The other caves are bare rock with gravel, rubble, flowstone, pools
(`wetness`) and glowworms. Only the vibrant caverns, a biome of their own, are always green.

| Face | What it gets |
|---|---|
| Floor | moss in the green places, gravel of the rock around it (TFC), rubble, flowstone under flowstone walls, else bare rock |
| Wall, roof | flowstone in limestone, dolomite, chalk, marble and stone, with darker layers that run through a whole cave and an amber heart; mossy cobble (TFC) in damp broken zones, plain cobble in dry ones; else bare rock |
| Deepslate | rubble, and pockets of calcite with citrine crystals |

- The deepslate starts everywhere at y=0. On cave faces its edge goes up and down by up to nine blocks, so no straight line runs round a hall.
- Gravel is only laid on something that carries it, water only where all four sides and the block below hold it and where at least two neighbours are pool too. Cave water used
  to float, this cannot.
- Everything is a function of the position and the seed; `dressingDoesNotDependOnWhichChunkComesFirst` checks it for two chunks in both orders.

## Growths (`NovigenCaveLife`)

Wet moss: `cave_fern`, `glowcap` (light 8), `glowcap_buttons` (5), moss carpet. Wet walls: Immersive Weathering's `moss` (nothing without the mod), `shelf_fungus`. Roofs:
`glowworm_threads` (5) under flowstone and carbonate rock, `beard_moss`, hanging roots within 48 blocks of the ground. Floors: `<rock>_loose` stones at the feet of walls and on
gravel. Calcite in the deep: `citrine_crystal` (9), `small_citrine_crystal` (7), `citrine_shards` (5). `moss_fringe` draws the torn edge of a moss floor on the rock beside it;
it has no item. Formations (`NovigenCaveFormations`) also grow in flowstone, and flowstone has a slab for the steps.

## Vines and dripleaves (`NovigenLushLife`)

Janne (2026-12-25, with a picture of a lush cave): glow berry vines and dripleaves were missing; all of them back in the lush caves, some in the vibrant caverns. The game's features
for them only grow in `minecraft:air`, and Novigen's caves are `minecraft:cave_air`, so next to nothing came up. This pass places them itself, for the lush caves and the vibrant
caverns:

| | Lush caves | Vibrant Caverns |
|---|---|---|
| Glow berry vines, up to 20 long, two blocks of air under them | groups that cover up to 55 % of the roof, single ones between them | a few groups |
| Big and small dripleaf on moss and clay, and in one block deep water | up to 19 % of the floor, 24 % of the pools | patches, mostly at the stream (on clay of their own there) |
| Azaleas, spore blossoms | from `NovigenCaveDecor`, as before | single ones |

In the test world 16 x 16 chunks of lush caves went from 289 blocks of vines to 18,650, from 3 big dripleaves to 843 and from 84 blocks of small dripleaf to 1,432; the pass takes about 0.3 ms per chunk. The berries give the
game's own light (14), so they are warm in the green light of the vibrant caverns too. Each plant stays in one column, so the order of the chunks does not matter
(`NovigenLushLifeTest`). The mossy creature of the picture (the Glare of the mod Caverns & Chasms) is left out on purpose: Janne chose "only the plants".

## Vibrant Caverns (`NovigenVibrantCaverns`, biome `novigen:vibrant_caverns`)

The shaft, passage, terraced hall and low room of the glacier caves (`NovigenIceSystem`) in natural rock, under land that is neither icy, sandy, volcanic nor dry. Where the
glacier caves have ice bodies there are flowstone flows, an arch and curtains (in carbonate rock always, else in about a third of the vibrant caverns), where they have a frozen stream
there is a held one. All are closed: at least 42 blocks of rock lie over them, so the far terrain does not change; where a structure lowered the ground, the hollow ends 35 blocks under the new ground. At most one in each cell of a 224 block grid
(`NovigenCaveGrid`, shared with the glacier caves, whose places are unchanged). The vibrant cavern biome goes before the deep dark.

## Blocks

`flowstone`, `amber_flowstone`, `banded_flowstone` (connected textures, `novigen:spread`), `flowstone_slab`, `formation_flowstone`; for each of the 20 rocks `<rock>_gravel` (falls),
`<rock>_mossy_cobble`, `<rock>_loose` (also stone and deepslate; 1 to 3 on a block, four make a cobble); the growths above. Resources:
`python3 tools/gen_rock_cave_assets.py [assets/tfc of the TFC jar]` and `python3 tools/gen_formation_assets.py`.

## Light and fog (client)

`CaveAtmosphere` (was `IceCaveAtmosphere`) has a second profile for the vibrant caverns: weak light is a soft green, torches stay warm, and a thin haze closes at 132 blocks (84 in the
ice). Ordinary caves keep the game's light and have no haze. Shader packs replace both.

## Config

`dressRockCaves`, `generateVibrantCaverns`, `rockCavePools` (new chunks), `vibrantCavernLight`, `vibrantCavernFog`; all on, all in the Novigen settings screen. All need `generateCaveBiomes`.
