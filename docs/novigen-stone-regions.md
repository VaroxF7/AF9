# Novigen stone regions

The stone layer (plain stone from y 0 up to the surface; deepslate and below untouched) is split into regions of about 16x16 chunks. Each region has one main stone, picked from a weighted table by the climate at the region's centre: temperate, cold, desert, or coast (surface under y 58). One region in five uses another climate's table, so far-away stones sometimes turn up. Region borders are a jittered Voronoi diagram with a 3D domain warp: smooth rounded blobs that change slowly with depth.

Tables (weight 3 common, 2 uncommon, 1 rare; stone = vanilla stone):
- Temperate: stone, granite, gabbro, andesite, shale, dolomite (3); rhyolite, chalk, quartzite, phyllite, schist (2); gneiss, marble, diorite, slate (1)
- Cold: marble, stone, shale, dolomite, granite (3); rhyolite, diorite, gneiss (2); slate, quartzite, basalt (1)
- Desert: claystone, conglomerate, limestone (3); chert, chalk, dolomite (2); basalt, rhyolite, quartzite (1)
- Coast: limestone, chalk, basalt (3); stone, claystone (2); dacite, conglomerate (1)

Beds (reworked 2026-12-23, Janne: "no real mountain has that"): inside a region the stone lies in thick beds, 12 to 26 blocks (per region), that DIP across the land (0.25 to 0.7 blocks of height per block, direction from the region hash) plus a broad low undulation (12 blocks over 140) and a 7-block ragged 3D noise warp, so band edges are wavy and patchy, never straight stripes. 85% of the beds are the region's own rock, the rest a weighted pick from the same climate table. No dikes (the thin quartzite crossing lines of PR 362 are gone). Same rule for the real chunks and SeedGen (pure Java, no OpenCL involved).

Code: `NovigenRockLayers` (shared by real chunks and SeedGen). Rock blocks and textures: TerraFirmaCraft, EUPL-1.2 (see `CREDITS-textures.md`).
