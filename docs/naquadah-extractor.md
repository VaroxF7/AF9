# Naquadah Extractor

Naquadah no longer comes out of the void miner (its six naquadah circuits, End and Asteroids, Mk1 to Mk3, are removed) and GT's
naquadah veins stay at weight 0. The ways to naquadah are now:

| Source | What | Tier |
|---|---|---|
| Naquadah Extractor | 2 Nether Star Shards + 4,000 mB hydrogen (circuit 1) -> 2 naquadah dust, 600 ticks | IV, 7,680 EU/t |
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

Open ends: the machine reuses the Large Electric Implosion Compressor's overlay recoloured violet, and it has no console screen;
a nether-star-powered extractor like StarT's (with its own animated model) is still to do.
