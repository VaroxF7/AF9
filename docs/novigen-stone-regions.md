# Novigen stone regions

The stone layer (plain stone from y 0 up to the surface; deepslate and below untouched) is split into regions of about 16x16 chunks. Each region has one main stone, picked from a weighted table by the climate at the region's centre: temperate, cold, desert, or coast (surface under y 58). One region in five uses another climate's table, so far-away stones sometimes turn up. Region borders are a jittered Voronoi diagram with a 3D domain warp: smooth rounded blobs that change slowly with depth.

Tables (weight 3 common, 2 uncommon, 1 rare; stone = vanilla stone):
- Temperate: stone, granite, gabbro, andesite, shale, dolomite (3); rhyolite, chalk, quartzite, phyllite, schist (2); gneiss, marble, diorite, slate (1)
- Cold: marble, stone, shale, dolomite, granite (3); rhyolite, diorite, gneiss (2); slate, quartzite, basalt (1)
- Desert: claystone, conglomerate, limestone (3); chert, chalk, dolomite (2); basalt, rhyolite, quartzite (1)
- Coast: limestone, chalk, basalt (3); stone, claystone (2); dacite, conglomerate (1)

Beds: inside a region the stone is not one block of one rock. It lies in beds 7 to 16 blocks thick (per region), folded into domes and saddles (a cos x * cos z surface about 26 blocks high with a bent, seed-shifted phase, plus a 6 block wobble over 30 and a 1.2 block ragged edge), so the bands curve over peaks instead of running flat. About 55% of the beds are the region's own rock (the pick above), the rest a weighted pick from the same climate table (vanilla stone included). Dikes: thin (about 3 blocks) quartzite veins every 34 to 52 blocks (per region) in a direction from the region hash, leaning 0.35 blocks per block so they cut across the beds, present only where a slow noise is above -0.2. Same rule for the real chunks and SeedGen (pure Java, no OpenCL involved).

Code: `NovigenRockLayers` (shared by real chunks and SeedGen). Rock blocks and textures: TerraFirmaCraft, EUPL-1.2 (see `CREDITS-textures.md`).
