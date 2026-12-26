# Highland Savanna

`novigen:highland_savanna` stands where the Badlands stood. Badlands, Eroded Badlands and Wooded Badlands, the canyon country and the lead-in round it are gone from
Novigen. The biome is built from one picture (`docs/pr-images/highland-savanna-reference.png`): a savanna plateau, a sunken red basin behind a white escarpment, and
a massif of white terracotta beds with grass on every ledge.

## What was measured in the picture

| What | In the picture | In Novigen |
| --- | --- | --- |
| Massif | 290 to 400 blocks wide, 70 to 90 over the plateau | 150 to 530 wide, 60 to 115 over the plateau |
| Apron under the walls | 20 to 30 blocks of grassy slope | 27 blocks, steeper toward the wall |
| Rock beds | 8 to 12 blocks thick, a grassy ledge on each | 9.5 blocks, uneven, dipping up to 15 blocks across the land |
| Rock | white terracotta, thin dark seams | white terracotta, brown seams in short pieces, grooves cut under the beds |
| Sheer red wall on the right peak | about 25 blocks | a block thrown up along a fault, up to 30 blocks, plain terracotta |
| Escarpment of the basin | 8 to 10 blocks, white over brown | 9 blocks, white over brown |
| Floor of the basin | red-brown, low mounds, shrubs, cacti | coarse dirt, terracotta, grass, mounds up to 4 blocks, shrubs, cacti on red sand |
| Plants | flat acacias, dense grass, white flowers | acacias (Dynamic Trees), grass on about 56 % of the ground, oxeye daisies and azure bluets in drifts |
| Grey boulders | groups of square stones, wider than high | the same, 1 to 3 high, about five groups in nine chunks |

## How it is made

- `NovigenTerrain.highlandRegion` (slow noise) says where the country lies, `highlandRoom` how much room the climate (hot only, full from 0.38) and the mountain
  ranges leave it. Region times room is what the massifs see, so they draw back from the edge of the biome instead of being cut by it.
- `NovigenHighlands.height` is the terrain: plateau, basins, apron, outcrops, massif walls with buttresses, gullies and hollows, faults, and last the beds.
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
