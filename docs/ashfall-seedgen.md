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
`/seedgen` or `/seedgen status`, `/seedgen start [radius]`, `/seedgen stop`, `/seedgen reset` (builds all SeedGen chunks again; visited chunks stay), `/seedgen pregen <radius> [threads]`, `/seedgen verify`
(compares the loaded chunks around the player with SeedGen). On, radius and threads are on the SeedGen page of the video settings;
automatic threads are a third of the processor's, at most 8. The old `bench` (status shows the speed), `gpu` (nothing runs on the graphics card) and `seed` (servers are not supported
yet) are gone on purpose.

## Speed
Measured without a window on 4 cloud cores, Terra + Biomes O' Plenty + Dynamic Trees, 100 s: **154 chunks/s** over the run, about 195 once the JVM is warm (1.20.1: 143). Before: 34.
- `SeedThread`: everything runs on SeedGen's own lowest-priority threads. `UtilMixin` makes the game's background executor run a task inline there, else generator work would
  land in the pool that real chunks need.
- `SeedGround`: neighbouring squares need each other's bare ground (2 chunks around every square). Within a block of 4 x 4 squares each chunk's ground is built once and copied. Whoever
  reserves a chunk first builds it; a thread always hands over its own promises before it waits, so no two can wait for each other. Chunks without a structure start are remembered too.
- `SeedFarTerrain`: a generator may offer four public methods (`farBiome`, `farTerrain`, `farFeatures`, `farFinish`, see its Javadoc) that leave out what nobody sees from outside: caves
  without an opening, ores and rock layers deep down, cave biomes. Terra has them. `-Dashfall.seedgen.fullTerrain=true` ignores them, to compare. Every other generator works without.
- `SeedBiomes`: with `farBiome` the biomes are worked out only around the ground, with the game's own blurred borders.
- The terrain is built in strips of 10 chunks, because Terra keeps its mountains for 256 x 256 blocks per thread.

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
`-Dashfall.seedgen.checkRadius=100 -Dashfall.seedgen.checkSeconds=100` make the scheduler part a speed test. It needs at least 100 s, the JVM compiles for the first 50. Cloud machines are
not equally fast at all times: compare only runs with a similar "fixed piece of work" line. The "surface" line changes when speed work changes a visible block.
