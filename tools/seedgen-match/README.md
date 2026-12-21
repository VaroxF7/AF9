# SeedGen vs real chunks: column comparison (cloud, no game)

1. Real side: `git apply tools/seedgen-match/headless-server-no-bop.patch` (temporary: Novigen without BOP, so its biome pool equals the Noviux unit-test registries; never commit it), put `level-seed`, `eula=true`, RCON (port 25575, password `probe`) in `novigen/run/server.properties`, `./gradlew runServer`, then
   `python3 rcon.py "forceload add X1 Z1 X2 Z2"` (max 256 chunks per command), wait, `python3 rcon.py "save-all flush"`, `python3 rcon.py stop`.
2. `python3 dumpreal.py novigen/run/world/region/r.<rx>.<rz>.mca X1 Z1 X2 Z2 real.txt` (one line per column: x z topY and the top 8 non-air blocks).
3. SeedGen side: Noviux test `RealMatchDumpTest` (skipped unless MATCH_OUT is set):
   `MATCH_OUT=sg.txt MATCH_SEED=<seed> MATCH_X0=.. MATCH_Z0=.. MATCH_W=128 MATCH_H=128 ./gradlew cleanTest test --tests '*RealMatchDumpTest' --no-daemon -PembeddiumJar=.. -PneovisJar=.. -PnovigenJar=..` (recipe: memory note noviux-cloud-build).
   `MATCH_DEBUG=x,z` with `--tests '*RealMatchDumpTest.debugColumn'` prints the states NovigenColumns builds at one column.
4. `python3 cmp.py real.txt sg.txt` prints the share of equal columns and the commonest top-block differences.
Test-harness limits: mod blocks (novigen:sand_layer, BOP) are not registered in unit tests, so sand layers never show on the SeedGen side there.

Exact decoration (config `exactDecoration`, on by default in the game, off in unit tests that have no config folder): set `MATCH_DECORATE=1` on the SeedGen side. The harness then also registers Novigen's blocks (NovigenTestBlocks), binds the block and fluid tags, initialises every block state cache and applies the data's biome modifiers, so plants, trees, rock types and the feature order are the game's. `python3 cmp.py real.txt sg.txt --margin 16` leaves the outer 16 blocks out (the real world only has the forceloaded area, its border chunks never got what neighbours outside it spill in).
Measured 2026-12-20, interior (margin 16), top block equal: forest 55 -> 89%, coast 82 -> 98%, jungle/badlands 63 -> 96%, ocean 99.5 -> 99.4%, snow mountains 95 -> 98%. Cost about 280 ms per tile chunk on one cloud core (GPU off).
