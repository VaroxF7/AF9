# Novigen's Arctic: credits and what was taken

The Arctic comes from **[Sprez's Realistic Terrain Generator](https://github.com/sprezmods/sprezs-realistic-terrain-generator)** (SRTG), its continent
"The Arctic" (`biomes/the_arctic.json`). Copyright (C) Sprez and SRTG's contributors. SRTG is licensed **LGPL-3.0-only** (not MIT), the same licence as
Novigen, so its material may be used here under that licence. The licence text is in
[`licenses/Sprezs-Realistic-Terrain-Generator-LGPL-3.0.txt`](../licenses/Sprezs-Realistic-Terrain-Generator-LGPL-3.0.txt).

| In Novigen | From SRTG (commit efe853fe) | Changed |
|---|---|---|
| `novigen/arctic/arctic_0..4.nam`: ground height and glacier ice of five landmasses, every 8 blocks | output of SRTG's generator for "The Arctic", its own seed and four others | stored as a height map; how to make them again: [`tools/arctic-maps`](../tools/arctic-maps/README.md) |
| `tools/arctic-maps/area.patch` | a patch to SRTG's `area.rs` | hands out two more arrays |
| the ground cover rules of `NovigenArcticGround` | which ground lies where (snow, ice, blue ice, bare rock, tundra) in "The Arctic" | written anew for Novigen's rock layers, plants and Immersive Weathering |
| size, spacing and outline of the small bergs in `NovigenBergs` | SRTG's icebergs | shapes, keels, big bergs and materials are Novigen's own |

Everything else (where the Arctic lies, how the world around it gives way, fine relief, crevasses, the seas, plants, animals, textures) is Novigen's own work.

At 0.8 of its size a landmass is about 6 to 7 kilometres across. The heights are pressed down to about a third, so the land looks like SRTG's picture of its coast; the islands in the
bays are Novigen's own. The fjords are cut 1.55 times deeper than in the original.
