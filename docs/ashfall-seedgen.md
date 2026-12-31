# SeedGen in Ashfall LOD (26.4)

SeedGen builds the land around the player that nobody has visited yet and hands it to Ashfall LOD as far terrain. The rule is **1:1**: a LOD shows what the
real chunk will show. Code: `ashfall-lod/src/main/java/com/ashfall/lod/seedgen`. Original code; nothing is taken from Noviux, Voxy or the old SeedGen.

## How it works
- `SeedTile` builds a square of 16 x 16 chunks in memory by running the world's **own chunk generator** through the game's own steps: structure starts and
  references, biomes, terrain, features. It works with every generator, dimension and mod, and there is no second description of the terrain that could drift
  away from the real one. Never add one.
- `SeedRegion` and `SeedStructures` are the game's world views for these steps, without their side effects: no villager work stations are reported to the server,
  no entities are kept, no chunk is loaded, saved or ticked.
- `SeedLight` lights the finished square by the game's rules.
- `SeedGenerator` picks the next square, nearest first, follows the player and skips what the LOD store already has. Threads run at the lowest priority.
- `SeedGenClient` starts it when a world is joined and adds the commands. `SeedTarget` is where the chunks go;
  `SeedLodTarget` hands them to the open `LodWorld` and pauses SeedGen while the store is behind.

## Commands
`/seedgen` or `/seedgen status`, `/seedgen start [radius]`, `/seedgen stop`, `/seedgen rebuild`, `/seedgen pregen <radius> [threads]`, `/seedgen verify`
(compares the loaded chunks around the player with SeedGen). On, radius and threads are on the SeedGen page of the video settings.

## Limits
- Only in your own worlds (singleplayer or the host of a LAN world). A client on somebody else's server has no generator to run.
- Some features depend on the order in which chunks are generated, in the game itself: a tree that finds no room shifts all later trees of that chunk. In a dense vanilla
  oak forest SeedGen with the opposite order has only 71% of the column heights right, with the same order 85 to 90%. That is the game's own floor, not a SeedGen error.
  Terrain mods that place trees from seed and position alone do not have this.
- Flowing water, random ticks and players change real chunks after they were generated.

## Self check without a window
`./gradlew runServer -Dashfall.seedgen.selfcheck="minecraft:overworld,20,-7;minecraft:the_nether,3,3"` (dimension, tile x, tile z; a tile is 16 chunks) builds the tiles
with SeedGen, lets the server generate the same chunks, prints what differs and the time per step, runs the scheduler and stops. `-Dashfall.seedgen.reversed=true` decorates in
the opposite order, to measure the floor. Put mods into `ashfall-lod/run/mods`.
