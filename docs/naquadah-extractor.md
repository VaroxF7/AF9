# Naquadah Extractor

Naquadah no longer comes out of the void miner (its six naquadah circuits, End and Asteroids, Mk1 to Mk3, are removed) and GT's
naquadah veins stay at weight 0. The ways to naquadah are now:

| Source | What | Tier |
|---|---|---|
| Naquadah Extractor | 2 Nether Star Shards + 4,000 mB hydrogen -> 2 naquadah dust, 600 ticks | IV, 7,680 EU/t |
| Space Elevator | the belt veins of the exotic asteroid (Mk-IV drone) | UV |
| Asteroid field dike | pure naquadah dike of the upper field (`AF9Veins`) | |
| Electric implosion | 4 U-235 dust + 2,000 mB Lunar Acid Vapor -> 1 naquadah dust | EV |

## Nether Star Shard

`af9:nether_star_shard`: the Cutter splits one `minecraft:nether_star` and 50 mB lubricant into 4 shards (HV, 480 EU/t, 400 ticks).
The star still needs a wither.

## The machine

`gtceu:naquadah_extractor`, a 3 x 3 x 5 tower of stable titanium casings round a tritanium frame between two nichrome coil
blocks, the controller in the middle of the front (`startup/machines/NaquadahExtractor.java`). Hatches go in the casings, maximums only:
2 energy, 2 item buses in, 2 out, 2 fluid hatches in, 1 parallel, 1 maintenance. Parallel hatch, non-perfect overclocks.
Recipe type `naquadah_extraction`. Controller craft (shaped): 2 IV circuits, IV field generator, 2 IV emitters, IV hull, 2 IV motors, IV pump.

## Console and face

The controller opens AF9's process console (`NaquadahExtractorMachine`, a `ProcessMachine`): the status LED, the power bar against the
running recipe, what is being made and its progress, and four readouts: the shards in the buses against the 2 a run takes, the hydrogen
in the hatches against 4,000 mB, what the machine still lacks (names the first missing thing with the number), and the 7,680 EU/t it needs.
Statuses it adds: NO SHARDS (code 29) and, from the generic ones, NO HYDROGEN (19), NO POWER, PAUSED, MAINTENANCE. The face is drawn by
`tools/textures/naquadah_extractor.py`: a dark panel with a violet nether-star sparkle that pulses and has four orbiting sparks while it runs
(idle, paused and running faces, emissive layers).

## Checked in a headless run

`af9-core/src/devtest/.../SelfTest.java` (dev runs only, `AF9_SELFTEST=1`) forms the machine from its own preview shape with hatches in
its casings, reads the console, runs the recipe and finds 2 naquadah dust in the output bus.

Open ends: the machine has no moving parts in its model (the face is animated, the tower is plain casing), and the Space Elevator route for naquadah
that the todo mentions is still the existing Mk-IV belt veins.
