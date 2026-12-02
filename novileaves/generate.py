#!/usr/bin/env python3
"""Generates the AF9-added parts of Novileaves (19 blockstates + bushy models).

Novileaves is AF9's fork of "rainbow's foliage: polytone edition" by PoeticRainbow
(used with the author's permission, see README.md).  The leaves below are the ones the
original does not cover; they point at its bushy models/textures where it has them.
Run:  python3 novileaves/generate.py
"""
import json, os, random

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "assets")

# blockstate id -> model that already exists in rainbow's foliage (reused by reference)
REUSE = {
    "dtenvironmental:cheerful_plum_leaves": "environmental:block/cheerful_plum_leaves_bushy",
    "dtenvironmental:moody_plum_leaves": "environmental:block/moody_plum_leaves_bushy",
    "dtenvironmental:pine_leaves": "environmental:block/pine_leaves_bushy",
    "dtenvironmental:plum_leaves": "environmental:block/plum_leaves_bushy",
    "dtenvironmental:willow_leaves": "environmental:block/willow_leaves_bushy",
    "dtenvironmental:wisteria_blue_leaves": "environmental:block/blue_wisteria_leaves_bushy",
    "dtenvironmental:wisteria_leaves": "environmental:block/wisteria_leaves_bushy",
    "dtenvironmental:wisteria_pink_leaves": "environmental:block/pink_wisteria_leaves_bushy",
    "dtenvironmental:wisteria_purple_leaves": "environmental:block/purple_wisteria_leaves_bushy",
    "dtenvironmental:wisteria_white_leaves": "environmental:block/white_wisteria_leaves_bushy",
    "dttconstruct:earth_slime_leaves": "tconstruct:block/slimy_leaves_bushy",
    "dttconstruct:ender_slime_leaves": "tconstruct:block/slimy_leaves_bushy",
    "dttconstruct:sky_slime_leaves": "tconstruct:block/slimy_leaves_bushy",
    "dtbop:palm_leaves": "biomesoplenty:block/palm_leaves_bushy",
}

# blockstate id -> (our model name, texture of the mod's own 16x16 leaf)
OWN = {
    "ad_astra:glacian_leaves": ("glacian_leaves_bushy", "ad_astra:block/glacian_leaves"),
    "gtceu:rubber_leaves": ("rubber_leaves_bushy", "gtceu:block/rubber_leaves"),
    "thermal:rubberwood_leaves": ("rubberwood_leaves_bushy", "thermal:block/rubberwood_leaves"),
    "tconstruct:blood_slime_leaves": ("blood_slime_leaves_bushy", "tconstruct:block/slime/foliage/wart"),
    "biomesoplenty:null_leaves": ("null_leaves_bushy", "biomesoplenty:block/null_overlay"),
}

def tiles(axis, fixed, cull, tinted):
    """A 32x32 plane as 2x2 tiles of 16x16, each showing the whole 16x16 texture.

    The pack's own bushy textures are 32x32 over the 32-unit plane (1 texel = 1 unit).
    A mod's 16x16 leaf texture stretched over the plane would be twice as big, so it is repeated instead.
    axis: (a, b) plane axes, fixed: the third coordinate, cull: (face, face) of the two sides.
    """
    out = []
    for a0 in (-8, 8):
        for b0 in (-8, 8):
            lo, hi = [0, 0, 0], [0, 0, 0]
            lo[axis[0]], hi[axis[0]] = a0, a0 + 16
            lo[axis[1]], hi[axis[1]] = b0, b0 + 16
            lo[3 - axis[0] - axis[1]] = hi[3 - axis[0] - axis[1]] = fixed
            faces = {}
            for direction in cull:
                d = {"uv": [0, 0, 16, 16], "texture": "#all", "cullface": direction}
                if tinted:
                    d["tintindex"] = 0
                faces[direction] = d
            out.append({"from": lo, "to": hi, "shade": False, "faces": faces})
    return out

def bushy_model(tinted):
    return {
        "parent": "block/block",
        "textures": {"particle": "#all"},
        "elements": tiles((0, 1), 8, ("north", "south"), tinted)
        + tiles((2, 1), 8, ("east", "west"), tinted)
        + tiles((0, 2), 8, ("up", "down"), tinted),
    }

def blockstate(model, seed):
    rng = random.Random(seed)
    return {"variants": {"": [
        {"model": model, "x": rng.randint(-45, 45), "y": rng.randint(-45, 45), "z": rng.randint(-45, 45)}
        for _ in range(32)]}}

def write(path, data):
    path = os.path.join(ROOT, path)
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w") as fh:
        json.dump(data, fh, indent=1 if "models" in path else None)

# Our own bushy models (texture supplied by each leaf model below).
write("novileaves/models/block/bushy_leaves_notint.json", bushy_model(False))
write("novileaves/models/block/bushy_leaves_tint.json", bushy_model(True))
# GTCEu colours its grey rubber leaf texture with the biome foliage tint (GTBlocks.leavesBlockColor).
TINTED = {"gtceu:rubber_leaves"}
for bid, (name, tex) in OWN.items():
    ns, block = bid.split(":")
    parent = "bushy_leaves_tint" if bid in TINTED else "bushy_leaves_notint"
    write(f"novileaves/models/block/{name}.json",
          {"parent": f"novileaves:block/{parent}", "textures": {"all": tex}})
    write(f"{ns}/blockstates/{block}.json", blockstate(f"novileaves:block/{name}", bid))
for bid, model in REUSE.items():
    ns, block = bid.split(":")
    write(f"{ns}/blockstates/{block}.json", blockstate(model, bid))
print("blockstates:", len(REUSE) + len(OWN))
