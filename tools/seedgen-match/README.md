# SeedGen vs real chunks (no game window needed)

SeedGen checks itself: a dedicated server generates squares of real chunks, SeedGen builds the same squares from the seed, and the log says how many
blocks, heights and top blocks are the same and what the others are.

1. A Forge 1.20.1 server folder with the pack's world generation mods (Novigen, Biomes O' Plenty, Dynamic Trees and add-ons, Immersive Weathering, ...)
   plus the Noviux jar, `eula=true` and a `level-seed` in `server.properties`.
2. `java -Dnoviux.seedgen.selfcheck="-7,-8,4;tiles,-10,-20,3,0" -Xmx4G @libraries/net/minecraftforge/forge/1.20.1-47.4.0/unix_args.txt nogui`
   - `x,z,n`: compares n x n chunks starting at chunk x, z (the server stops by itself when done)
   - `light,x,z`: compares the light of 8 x 8 chunks with the server's light engine
   - `again,x,z,n,times`: builds n x n chunks again and again with all threads, every time has to give the same blocks
   - `tiles,x,z,n,finest`: builds n x n tiles of 8 x 8 chunks without storing them and prints the time of every stage
   - `-Dnoviux.seedgen.selfcheck.reversed=true` compares the world with itself, generated in the other order: the floor that no seed can beat
   - `-Dnovigen.featureTimes=true` adds the time of every feature
3. Look for `[selfcheck]` in the log.

In the game the same comparison is `/voxy seedgen verify [radius]`, also on a server.

The older scripts (`dumpreal.py`, `readregion.py`, `cmp.py`, `rcon.py`, `headless-server-no-bop.patch`) read columns out of saved region files. They still work on their own but
SeedGen no longer needs them.
