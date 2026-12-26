# Highland Savanna

`novigen:highland_savanna` stands where the Badlands stood. Badlands, Eroded Badlands and Wooded Badlands, the canyon country and the lead-in round it are gone from
Novigen. The biome is built from one picture (`docs/pr-images/highland-savanna-reference.png`): a savanna plateau, a sunken red basin behind a white escarpment, and
a massif of white terracotta beds with grass on every ledge.

## What was measured in the picture

| What | In the picture | In Novigen |
| --- | --- | --- |
| Massif | 290 to 400 blocks wide, 70 to 90 over the plateau | 150 to 530 wide, 60 to 115 over the plateau |
| Apron under the walls | 20 to 30 blocks of grassy slope | 22 blocks, an even slope without steps of its own |
| Rock beds | 8 to 12 blocks thick, a grassy ledge on each | 11 blocks, a sheer face and a flat shelf, dipping up to 15 blocks across the land |
| Rock | white terracotta, thin dark seams | white terracotta, in some beds one light gray band that runs on for a long way |
| Sheer red wall on the right peak | about 25 blocks | a block thrown up along a fault, up to 30 blocks, plain terracotta |
| Escarpment of the basin | 8 to 10 blocks, white over brown | 9 blocks in two sheer steps, white over brown |
| Floor of the basin | red-brown, low mounds, shrubs, cacti | terracotta, coarse dirt and grass in wide patches, mounds up to 4 blocks, shrubs, cacti |
| Plants | flat acacias, dense grass, white flowers | acacias (Dynamic Trees), grass on about 56 % of the ground, oxeye daisies and azure bluets in drifts |
| Grey boulders | groups of square stones, wider than high | the same, 1 to 3 high with half-block steps, one group in every fourth chunk, all stones of a group touch |

## Calm walls

The first version was "far too rugged, and too many blocks just splattered around" (Janne, 2026-12-26). These rules keep it calm:

- **The shape is set for squares of 3 x 3 blocks**, so a wall has flat plates and no single columns that stand out or are missing. No fine noise lies on the rock.
- **A bed is a sheer face with a flat shelf on it.** Nothing stands halfway up a wall. The bedded rock only shows where it is higher than the grassy land around it.
- **Whole patches of one material.** Soil or rock is picked by the shape (a shelf wide enough for soil carries grass over its whole width) or by noise of 34 blocks and
  more, never block by block. There are no grooves and no short seams.
- **Slabs** in the stone of the wall (`NovigenRedRocks`, `NovigenHighlandsGround.halfStep`), by the rule of the rock prefabs: the edge of a bare shelf is taken down by
  half a block, the foot of a wall and a step of one block get half a block more, high walls stay full. Slabs lie on bare rock only, not on grass.
- **No cave opens in a wall** (`NovigenBiomeSource.wallRoof`). Behind a wall higher than 3 blocks the rock stays whole down to below its foot. Caves under the massifs
  and entrances in the grass stay.
- **No scattered dirt.** Immersive Weathering lays its earthen clay and sandy dirt over every savanna. `no_scattered_earth_highlands.json` takes both out of this biome.
  Patches of a neighbour biome can still reach a few blocks over the border.

| Measured on the massif of the screenshots (seed 5807981371709050635) | First version | Now |
| --- | --- | --- |
| Columns that stand halfway up a wall | 22.3 % | 5.2 % |
| Columns with another ground than all their neighbours | 3.1 % | 0.8 % |

`NovigenHighlandsTest.theWallsAreCalm` and `ColumnParityTest.theWallsOfTheHighlandSavannaAreWholeInBoth` hold these.

## How it is made

- `NovigenTerrain.highlandRegion` (slow noise) says where the country lies, `highlandRoom` how much room the climate (hot only, full from 0.38) and the mountain
  ranges leave it. Region times room is what the massifs see, so they draw back from the edge of the biome instead of being cut by it.
- `NovigenHighlands.height` is the terrain: plateau, basins, apron, outcrops, massif walls with broad buttresses and hollows, faults, and last the beds.
- **No mountain at a coast or over a river.** A massif starts 175 blocks from the coast and 130 blocks from a river bank. Rivers run between the massifs: a valley cut
  through one would wear its walls down to plain slopes.
- `NovigenHighlandsGround.paint` lays the ground for the real chunks and for Noviux SeedGen. `populateBoulders` and `populateLife` do the boulders and the plants.
- The terrain and the biome pick are mirrored line for line in `terrain_parts.cl`, `mountains.cl`, `height.cl` and `biome_tree.cl`. A change in Java needs the same
  change there (`Gpu*ParityTest`). `x^1.5` is written as `x * sqrt(x)`, because `pow` differs between a CPU and a GPU.

## What the Badlands had and the Highland Savanna keeps

Extra gold ore, mesa mineshafts, terracotta and red sand caves under it. It is in the tags `is_savanna`, `village_savanna`, `pillager_outpost` and
`ruined_portal_mountain`. It has the animals of the savanna plus llamas, goats and rabbits.

## Numbers

On three seeds the biome covers 0.5 to 5.7 % of the land within 16,000 blocks (the Badlands had 0.5 to 3.1 %), in areas of up to 4.7 km², with 1 to 12 massifs.
`NovigenHighlandsTest` holds the measures.

Good views on the seed 5807981371709050635 (spectator mode):

- `/tp @s 884 88 3384 129 -4`: the massif from the savanna.
- `/tp @s 700 140 3010 -20 15`: the red basin in front, the thrown-up peak behind it.
- `/tp @s 12236 117 -4588 159 0`: another massif.

Existing worlds: chunks that were already made keep their Badlands. New chunks beside them get the new land, so use a new world.
