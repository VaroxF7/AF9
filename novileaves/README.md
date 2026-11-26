# Novileaves

Bushy leaves for **every** leaf block in the pack: vanilla, Dynamic Trees and the mods' own leaves.

Novileaves is a small **add-on** that goes on top of **rainbow's foliage: polytone edition v2.1** by PoeticRainbow
(<https://modrinth.com/resourcepack/rainbows-foliage>, source <https://github.com/PoeticRainbow/rainbows-foliage>).
Rainbow's Foliage already gives the bushy look to vanilla, Dynamic Trees, BOP, Twilight Forest and ~50 other
namespaces (936 blockstates). Novileaves covers the 19 full-block leaf blocks in the AF9 mod list it misses.

Load order: Novileaves **above** rainbow's foliage (polytone). Requires the Polytone mod (free-angle rotations).

## Licence and credits

* Rainbow's Foliage is **All Rights Reserved** (Modrinth), and its GitHub repo has no licence file.
  Therefore **none of its files are copied or modified here**; Novileaves only *refers* to its bushy models/textures by
  resource id, exactly as its author invites ("add support by putting your pack on top of rainbow's foliage").
  Do **not** copy the base pack into this repo or ship it with a release without PoeticRainbow's permission.
  Ship Novileaves together with a link to the original pack, not a bundled copy.
* Everything in this folder (the generator, the three-crossed-planes bushy model, the blockstates) is original AF9 work.
  It references, but does not contain, textures of Ad Astra, GTCEu, Thermal, Tinkers' Construct and Biomes O' Plenty.
* If a copy of the original pack's parts is ever wanted, ask PoeticRainbow first.

## What it adds

| Leaf block | How |
| --- | --- |
| `dtenvironmental:` cheerful_plum, moody_plum, plum, pine, willow, wisteria (+blue/pink/purple/white) | reuses the bushy models of the matching `environmental:` leaves |
| `dttconstruct:` earth/ender/sky slime leaves | reuses `tconstruct:block/slimy_leaves_bushy` |
| `dtbop:palm_leaves` | reuses `biomesoplenty:block/palm_leaves_bushy` (replaces the frond multipart) |
| `ad_astra:glacian_leaves`, `gtceu:rubber_leaves`, `thermal:rubberwood_leaves`, `tconstruct:blood_slime_leaves`, `biomesoplenty:null_leaves` | own bushy model (`novileaves:block/bushy_leaves_notint`) on the mod's own 16x16 texture, no biome tint |

Not covered on purpose: leaf piles, leaf carpets and hanging leaves (not full cubes).

Regenerate with `python3 novileaves/generate.py`.

## Not tested in game

Needs a look in game (rubber leaves from GTCEu in particular: if they use a biome tint, switch the model to a tinted variant).
LOD leaf fuzz is handled in Noviux, not here.
