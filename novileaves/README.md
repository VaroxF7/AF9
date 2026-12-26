# Novileaves

Bushy leaves for **every** leaf block in the pack: vanilla, Dynamic Trees and the mods' own leaves.

Novileaves is AF9's **fork of "rainbow's foliage: polytone edition" v2.1 (1.20.1)** by **PoeticRainbow**
(<https://modrinth.com/resourcepack/rainbows-foliage>, source <https://github.com/PoeticRainbow/rainbows-foliage>).
All foliage art, models, blockstates and Polytone data in `assets/` come from that pack; the leaves added by AF9 are listed below.
Requires the Polytone mod (free-angle rotations). Snowy leaves (below) also need the **Fusion** mod (Forge 1.20.1, 1.3.x).

## Licence, permission and credits

* Rainbow's Foliage is **All Rights Reserved** by PoeticRainbow (Modrinth). The original author gave Janne (VaroxF7)
  **permission (relayed by Janne, 2026-11-26)** to fork and modify the pack for AF9 as "Novileaves".
  Credit for the original work stays with **PoeticRainbow**; do not remove the credits and links in `pack.mcmeta` and this file.
* Because the licence is All Rights Reserved, the permission covers AF9 only. Do not reuse or re-publish the original parts
  beyond AF9 without asking PoeticRainbow again. Get written confirmation from the author before any public release
  (e.g. a message or issue reply) and keep it with this file.
* Files added by AF9 (the generator, `assets/novileaves/`, the blockstates listed below and `assets/novigen/`) are original AF9 work and
  reference textures of Ad Astra, GTCEu, Thermal, Tinkers' Construct and Biomes O' Plenty without containing them.

## What AF9 added on top of the original

The original already covers vanilla, Dynamic Trees, BOP, Twilight Forest and ~50 other namespaces. Novileaves adds the 23 full-block
leaf blocks in the AF9 mod list that it missed:

| Leaf block | How |
| --- | --- |
| `dtenvironmental:` cheerful_plum, moody_plum, plum, pine, willow, wisteria (+blue/pink/purple/white) | reuses the bushy models of the matching `environmental:` leaves |
| `dttconstruct:` earth/ender/sky slime leaves | reuses `tconstruct:block/slimy_leaves_bushy` |
| `dtbop:palm_leaves` | reuses `biomesoplenty:block/palm_leaves_bushy` (replaces the frond multipart) |
| `ad_astra:glacian_leaves`, `gtceu:rubber_leaves`, `thermal:rubberwood_leaves`, `tconstruct:blood_slime_leaves`, `biomesoplenty:null_leaves` | own bushy model on the mod's own 16x16 texture, repeated 2x2 over the plane so texels are the same size as the other leaves (`bushy_leaves_notint`; `gtceu:rubber_leaves` uses `bushy_leaves_tint` because GTCEu colours its grey texture with the foliage tint) |
| `novigen:` ribben, ember, ribbenwood, emberwood leaves (Acidic Plain island, blocks and Dynamic Trees) | own 32x32 clumps drawn by `generate.py` in the colours of the block textures, pointed leaves for the red one and round ones for the ember one; 1.3 times brighter than the block, because the planes take the dim light inside the crown; normal and specular maps for shader packs |

Not covered on purpose: leaf piles, leaf carpets and hanging leaves (not full cubes).

Regenerate with `python3 novileaves/generate.py && python3 novileaves/generate_snowy.py` (needs Pillow; the second one adds the snowy version again).

## Not tested in game

Needs a look in game (rubber leaves from GTCEu: tinted with the foliage colour, GT's own texture is grey; `tconstruct:blood_slime_leaves` and `ad_astra:glacian_leaves` also have grey textures and may need a tint too).
LOD leaf fuzz is handled in Noviux, not here.

## TFC and AFC leaves removed (2026-12-24)

The original pack also has bushy models for TerraFirmaCraft (`assets/tfc`) and its Arborfirmacraft add-on (`assets/afc`): 93 models that use the
`tfc:leaves` model loader. Neither mod is in the AF9 pack, so the loader never exists and every one of those models logged
`Model loader 'tfc:leaves' not found` / `Failed to load model` at each resource reload. Both folders are removed; take them again from the
original pack if TFC or AFC ever joins.

## `biomesoplenty:block/null_leaves` texture (2026-12-24)

BOP's `null_leaves` use the texture `null_overlay`, but Immersive Weathering's BOP leaf piles open `biomesoplenty:block/null_leaves`, which
BOP does not have: IW logged "Could not generate heavy leaf pile texture for type biomesoplenty:null" and ten missing-texture warnings per
reload. `assets/biomesoplenty/textures/block/null_leaves.png` is a plain grey leaf texture drawn for AF9 (tinted by the foliage colour).

## Snowy leaves (leaves with a snow layer on top)

When the block above a bushy leaf is `minecraft:snow` (any layer count) or `minecraft:snow_block`, the leaf switches to a snowy
model: the upper part of the three crossed planes turns white and ragged and fades into the green leaf lower down, and the flat
plane is covered completely. Without snow above, nothing changes.

* How: `generate_snowy.py` turns every plain bushy leaf model (`parent` = `template_leaves` / `template_leaves_no_tint`, 481 models)
  into a [Fusion](https://modrinth.com/mod/fusion) composite: `X_bushy.json` = "snow model if `match_block` offset `[0,1,0]` is snow,
  else `X_bushy_base.json`" (the original model, unchanged). `X_bushy_snow.json` is the original planes plus untinted snow planes
  0.1 unit in front of them (`novileaves:block/template_leaves_snowy`), with its own texture `<bushy texture>_snow.png`
  (32x64: vertical planes on top, flat plane below), generated from the opaque texels of that leaf's bushy texture so the snow
  follows each leaf shape. The leaf tint stays on the leaf planes, the snow is never tinted.
* Thin snow layers (1-3) on top of a snowy leaf are hidden (`minecraft:blockstates/snow.json` + `snow_height*_on_leaves` Fusion models, 709 leaf blocks): the leaf already shows the snow and the flat slab looked like a floating plate sticking out of the canopy. Layers 4+ stay visible. Only the look changes, the block is still there.
* Not covered: leaf models with extra textures or overlays (flowering/fruit stages with `overlay`, Wisteria `top` variants, etc.).
* Look is inspired by "Immersive Snowy Leaves" by Typpy San (MIT, <https://modrinth.com/resourcepack/immersive-snowy-leaves>);
  the Fusion `match_block` idea is the same, but no file or texture of that pack is used. All snow art here is generated by our script.
* Noviux LODs bake leaves without world context, so LOD leaves stay green; the snow layer itself is still in the LOD.
* `tools/merge-and-sync.ps1` installs the pinned Fusion jar (Modrinth, hash checked) into the instance mods folder when it is missing.
* Regenerate with `python3 novileaves/generate_snowy.py` (idempotent, needs Pillow). Not tested in game yet.
