# Noviux SeedGen

SeedGen draws the far terrain of a world from its seed, before any of those chunks exist. The rule is **1:1**: what a LOD shows is what the real
chunk shows when it arrives. Overworld on Novigen terrain; the Nether and the End still use the older column path.

## How it works
Code: `noviux/src/main/java/me/cortex/voxy/seedgen/core`. SeedGen builds whole chunks the way a server does, in memory, and hands them to Voxy
through the same conversion and mipping that real chunks go through. There is no second, simplified description of any feature any more.

1. **Ground** (`SeedGround`): Novigen's own columns (heights and biomes from the graphics card when it passed its self test), structure starts and
   their ground, the carved ravines and cave mouths. Kept unchanged and shared by all neighbours.
2. **Decoration** (`SeedCore.makeDelta`): the game's own feature steps in the game's own order and with its own random numbers, run in a
   `WorldGenRegion` of 17 x 17 chunks (`SeedRegion`). Only the difference to the ground is kept (`SeedDelta`). Anything a mod adds to the biomes runs
   here: Immersive Weathering, Dynamic Trees, Streams Reflowing, TFC rocks, geysers, structures.
3. **Finished chunk** (`SeedCore.makeChunk`): the ground plus the nine decorations that reach into it, fences and panes joined, rock layers on top.
4. **Tile** (`SeedTile`): 8 x 8 finished chunks, lit with the game's light rules (`SeedLighting`) and stored section by section.

`SeedLevel` is the stand-in for the server's level. It has no server behind it: SeedGen never loads, ticks or changes anything in the real world.

### Mods
- **Dynamic Trees**: trees come from the seed and position alone, on both sides (Novigen's `NovigenDynamicTrees` hooks), so the LOD has the same
  tree with the same branches. On somebody else's server the tree data is read from the client's own jars (`DynamicTreesData`).
- **Immersive Weathering**: runs as is, including its ground patches (first feature step) and its icicles, moss and ivy.
- **Streams Reflowing**: its streams are ordinary placed features and run with the others. Its code is never opened (licence, see
  [streams-reflowing.md](streams-reflowing.md)); if one of its features cannot run without a server the log says which.
- Biome modifiers of every mod and of Forge itself are applied in the client. Without all of them the feature numbers shift and every plant stands
  somewhere else.

### Data packs
SeedGen reads the same data as a server that starts this world (`ClientWorldgen`), because one feature more or less in a biome moves every plant behind it:
the data of all mods, the packs that mods make while the game runs (`AddPackFindersEvent`: Immersive Weathering, Supplementaries, Croptopia...), the packs in the
game folder and `kubejs/data`. The pack removes Tinkers' sky islands and Ad Astra's oil wells there. What mods do to the registries when a server starts (more
village houses, Blueprint's biomes) is done to SeedGen's own copy too (`SeedServerStart`). The log lists the packs that were read.
- Data packs in the folder of a single world are not read. Put a copy into `voxyseedgen-datapacks` in the game folder.
- The number SeedGen keeps with its LODs (`SeedCore.fingerprint`) covers biomes, features and structures, so LODs that were built from other data are built again.
- `kubejs/data/environmental/blueprint/modded_biome_slices` turns off the slices in which Blueprint replaces Novigen's biomes by Environmental's. Novigen
  places those biomes itself.

### Where LODs of real chunks and of SeedGen meet
Voxy's store has five levels. The renderer goes down to a finer level as soon as a part of it exists and shows nothing where the rest is missing. So whoever
writes a finer level for a part of an area has to complete it:
- `LodPyramid` fills the missing neighbours with the coarser blocks that were shown before, when a visited chunk is the first fine thing in its area.
- SeedGen builds the rest of that area in full detail, whatever detail the distance asks for (`ExistingChunks.finestAllowed`).
- The mesher asks the coarser level when a neighbour does not exist in its own one (`LodPyramid.borderFromCoarser`). Otherwise water ends in an upright wall
  there, which looks from above like a strip without a sea floor.
- A visited chunk always updates all five levels, also where its finest level did not change. Otherwise things that only SeedGen had drawn stay visible from afar.

### What can differ
- What happens after a chunk was generated: random ticks (vines, grass spreading, leaves), flowing water and lava that moved later, players, animals.
- Two neighbouring chunks that decorate the same block: a real world depends on which was generated first. A real world compared with itself
  generated in another order differs by the same few percent, so this is the floor of every comparison. It depends on the place: with the mods of the pack 0.3 to
  1.3% of the top blocks in oceans and on coasts, 7 to 10% in Emerald Mountains, 8 to 25% in marshes, whose many small lakes cut into each other.
- Ores, geodes and monster rooms that no open place reaches are left out on purpose: nobody can see them from outside.

## Commands
| Command | What it does |
|---|---|
| `/voxy seedgen start [radius]` | builds the LODs around the player, nearest first; when they move on, what is missing around them comes next |
| `/voxy seedgen pregen <chunks> [threads]` | builds a circle of that many chunks once, as fast as the PC can |
| `/voxy seedgen stop` | builds no new land any more; what is built still gets finer when you come closer, on half the threads. A second `stop` ends that too, until `start` or the next time you join |
| `/voxy seedgen status` | progress, speed, the PC and graphics card it is tuned for |
| `/voxy seedgen rebuild` | forgets what was built before and builds it again |
| `/voxy seedgen seed <seed>` / `seed clear` | the seed of a server that does not share it |
| `/voxy seedgen verify [radius]` | compares the loaded real chunks with SeedGen; all differences go to `noviux-seedgen-verify.txt` |
| `/voxy seedgen bench [tiles]` | measures the speed on this PC with and without the graphics card, without storing anything; a running fill waits and goes on afterwards |

Everything else is on the settings page "Noviux SeedGen" (Video Settings).

## Hardware
`HardwareProfile` reads the processor (cores, threads, performance and efficiency cores, memory) and picks the number of threads. `GpuDevice` lists
all OpenCL cards, takes the strongest one that has its own memory and can work with doubles, tries the work-group sizes that suit the maker
(AMD, Nvidia, Intel) and keeps the fastest. `SeedGpu` then compares its numbers bit by bit with the processor's and measures both: a card that is
wrong or slower than the processor is not used. The result never depends on the hardware, only the speed.

Heights and biomes are only about a tenth of the work of a chunk, and the threads wait while the card works, so a fast processor is often quicker alone. A fill
therefore builds its first squares with the card, the next ones without it, and does the rest in the faster way (`GpuTrial`; the log and the settings page say which).
