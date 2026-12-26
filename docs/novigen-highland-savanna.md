# Highland Savanna

`novigen:highland_savanna` stands where the Badlands stood. Badlands, Eroded Badlands and Wooded Badlands, the canyon country and the lead-in round it are gone from
Novigen. The biome is built from one picture (`docs/pr-images/highland-savanna-reference.png`): a savanna plateau, a sunken red basin behind a white escarpment, and
a massif of white terracotta beds with grass on every ledge.

## What was measured in the picture

| What | In the picture | In Novigen |
| --- | --- | --- |
| Massif | 290 to 400 blocks wide, 70 to 90 over the plateau | 150 to 530 wide, 60 to 115 over the plateau |
| Apron under the walls | 20 to 30 blocks of grassy slope | 27 blocks, steeper toward the wall |
| Rock beds | 8 to 12 blocks thick, a grassy ledge on each | 12 blocks, a rounded face and a gentle grassy ledge, dipping up to 15 blocks across the land |
| Rock | white terracotta, thin dark seams | white terracotta, in some beds one light gray band that runs on for a long way |
| Sheer red wall on the right peak | about 25 blocks | a block thrown up along a fault, up to 30 blocks, plain terracotta |
| Escarpment of the basin | 8 to 10 blocks, white over brown | 9 blocks in two rounded steps, white over brown |
| Floor of the basin | red-brown, low mounds, shrubs, cacti | terracotta, coarse dirt and grass in wide patches, mounds up to 4 blocks, shrubs, cacti |
| Plants | flat acacias, dense grass, white flowers | acacias (Dynamic Trees), grass on about 56 % of the ground, oxeye daisies and azure bluets in drifts |
| Grey boulders | groups of square stones, wider than high | the same, 1 to 3 high with half-block steps, one group in every fourth chunk, all stones of a group touch |

## Smooth walls

The first version was "far too rugged, and too many blocks just splattered around" (Janne, 2026-12-26). The second one was built of flat plates and looked square, like
Roblox. What Janne wants is the natural, round shape of the picture, cleaned up and smoothed:

- **Everything is a smooth curve.** No noise finer than 24 blocks touches the height, and no step is a jump. Buttresses are round lobes with troughs between them, the
  foot of a wall runs out into the slope, and the beds are waves of gentle ledge and rounded face. No squares, no plates, no grooves, no fluting.
- **Rock where it is steep, grass where it is not.** The slope is measured on the unrounded height over five blocks, so both lie in whole pieces with a round edge.
  Coarse dirt and the ground of the basins follow noise of 34 blocks. Nothing is picked block by block.
- **Slabs everywhere on the rock** (`NovigenHighlandsGround.halfStep`): the top of a rock column is the half block nearest to the unrounded height, in the stone of the
  wall (`NovigenRedRocks`). Grass has no slabs.
- **No cave opens in a wall** (`NovigenBiomeSource.wallRoof`). Where the land falls by more than 3 blocks within 4, the rock stays whole down to below the foot. Caves
  under the massifs and entrances in level grass stay.
- **No scattered dirt.** Immersive Weathering lays its earthen clay and sandy dirt over every savanna. `no_scattered_earth_highlands.json` takes both out of this biome.
  Patches of a neighbour biome can still reach a few blocks over the border.

| Seed 5807981371709050635, massif of the screenshots, from a drawing of the height formula | First version | Now |
| --- | --- | --- |
| Columns that break the line of a wall | 10.8 % | 2.3 % |
| Lone pillars and pits | 0.24 % | 0.02 % |

`NovigenHighlandsTest.theWallsAreSmooth` and `ColumnParityTest.theWallsOfTheHighlandSavannaAreWholeInBoth` hold these.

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
