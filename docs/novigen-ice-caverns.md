# Novigen Ice Caves

Janne (2026-12-22): the ice caves were "just ice, just snow"; they should look like Hytale's and follow real ice caves. This replaces the domed halls of
2026-12-20. Written for Novigen: no code, model or texture of Hytale or of another mod. Textures are drawn by `tools/ice_cave_textures.py`.

## What real ice caves have, and what became of it

| In nature | In Novigen |
| --- | --- |
| A moulin: a stream falls into the glacier and melts a shaft | `NovigenIceSystem` shaft, fluted, with a ledge that winds down (gaps need a jump); some open at the surface |
| The stream runs on under the ice and leaves a round tunnel with a slot in its floor | the tunnel, walls of scalloped ice, a frozen stream in the slot |
| Rock caves where water freezes in winter (Eisriesenwelt): ice pours from ledges, dark rock around it | the hall: ice flows, an ice arch, ice curtains, rime only near the ice |
| The gap between a glacier and its bed: ice roof, gravel floor, boulders of ice | the contact room |
| Old ice is blue, young ice pale; volcanic ash lies in it as one layer | glacier ice outside, deep ice inside, ash bands at one height |

Rules for the look: dark rock is most of the picture, ice lies in big bodies of one material (no block by block mix), light is small and teal.

## Where they are

`NovigenIceCaverns`: at most one system in each cell of a 224 block grid under icy land. The cells that find no room (sea, ground too low or uneven) stay empty: about
one in three holds a system, so there is one every 350 to 400 blocks. A system is 80 to 200 blocks long. It is a pure function of position and seed, so neighbouring chunks agree.

- About one in five has a shaft that opens at the surface. Those shafts are carved for the far terrain too (`carve(..., surfaceOnly)`, `skin(..., surfaceOnly)`), and nothing
  grows in their upper 40 blocks, so SeedGen shows the same.
- Every other roof keeps `ENTRANCE_DEPTH + 8` blocks of ground over it, below what the far terrain shows. No floor below y=-40.
- The hollows are `novigen:ice_caves` biome. Where another cave crosses a system the two stay joined; ice bodies and floors are filled in.
- The dark rock comes with the decoration (`skin`), over natural rock only: ores stay in sight.

The ordinary noise caves under icy land get the same materials (`NovigenCaveBiomes`, kind `ICE`), so the two read as one place.

## Blocks

Ice: `glacier_ice`, `deep_ice`, `scalloped_ice`, `ash_banded_ice`, `lake_ice`, `glow_ice` (light 9). Ground: `rime`, `frostrock`,
`rimed_frostrock`, `glacial_till`; the last three draw a torn edge of the ice or rime beside them (`IceEdgedBlock`). Slabs for glacier ice, deep ice, rime and frostrock.

Growths (`NovigenIceDressing`, in patches with empty floor between): `glow_ice_crystal` (light 9), `small_glow_ice_crystal` (7), `glow_ice_shards` (5), `glimmerbell` (Glow Sprout, 7),
`frost_plume`, `rose_plume`, `frost_fern` (Frost Feather), `frozen_shrub`, `ice_stump`, `icicle_curtain` under ice, `frostbeard` under rock.

With Immersive Weathering installed the dressing also places that mod's blocks (looked up by name, nothing happens without the mod): `icicle` under ice in the icicle patches, 1 to 5 long,
and standing on ice and rime; `frost` on the walls and roofs of bare frostrock; patches of `permafrost` in rock and till floors with `frosty_grass` and `frosty_fern`, which stand on
nothing else here. `novigen:ice_caves` is in that mod's `icy` biome tag, otherwise its icicles would vanish by day. Icicles can fall when somebody makes noise below, as everywhere in that mod.
Permafrost thaws and falls next to light above 11, so it is only placed on solid ground.

The ids `glow_ice_crystal`, `small_glow_ice_crystal`, `frost_fern` and `glimmerbell` are the old ones, so old worlds keep theirs with the new look.

Look: the blocks are drawn like the game's own (16 pixels per block, about five close colours, small soft patches, no outlines, drawn cracks or fine detail); contrast and patch size
were measured on stone, deepslate, tuff, gravel and packed ice. The growths have Hytale's shapes but are drawn like TerraFirmaCraft's plants: stem and separate leaves with air between
them, two or three tones each, two crossed pictures. All of it is our own drawing. `docs/pr-images/ice-caves-vanilla-look.png` is Janne's reference for the blocks.

Connected textures: the ten full blocks and the four slabs use the model loader `novigen:spread` (`SpreadModel`, client). One picture, 2, 4 or 8 blocks wide and high, lies over the
world and every block shows its part of it, so patches cross the block edges and no tile shows. `frostrock` and `rimed_frostrock` are the same rock and meet without a seam. The part comes from the
position, not from a block state; where the position is not known (items, far terrain) the block shows the top left part, which the generator makes the most ordinary one.

Resources: `python3 tools/gen_ice_cave_assets.py`. The sides of the textures are powers of two (padded where needed): anything else would lower the mipmaps of the whole atlas.

## Light and fog (client)

`IceCaveAtmosphere`, only while the camera is in the biome, faded over two seconds:

- the lightmap: levels up to 9 are teal, higher ones warm. Everything that glows here stays at 9 or below, so only torches and lamps are warm. Daylight in a shaft turns blue.
- a teal haze from 6 to 84 blocks, weaker in daylight. Blindness and fog under water stay as they are.

A shader pack replaces both. Only one mod's overworld effects count, and Noviux has its own for the clouds: `NoviuxClouds.Effects` passes the lightmap on to
`NovigenClientApi.adjustLightmap`, and Novigen registers none when Noviux is there.

## Config

`generateIceCaverns` (new chunks), `iceCaveLight`, `iceCaveFog`, all default true and in the Novigen settings screen. Everything needs `generateCaveBiomes`.

## Tests

`NovigenIceCavernsTest`: limits of every system over three seeds, share of open shafts, biome inside; whole systems block by block: nothing floats, one can walk from the shaft to the
last room. `NovigenCaveBiomesTest`: the materials of an ordinary ice cave. `ColumnParityTest`: the far terrain's columns equal the real ones.
