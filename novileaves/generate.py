#!/usr/bin/env python3
"""Generates the Novileaves add-on pack (blockstates + two bushy models).

Novileaves is an OVERLAY on top of "rainbow's foliage: polytone edition" (PoeticRainbow).
It contains none of that pack's files: it only adds bushy leaf blockstates for leaf
blocks that pack does not cover, and (where possible) points at the bushy models and
textures that pack already ships.  Run:  python3 novileaves/generate.py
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

def plane(axis_from, axis_to, faces):
    return {"from": axis_from, "to": axis_to, "shade": False, "faces": faces}

def bushy_model(tinted):
    def f(direction):
        d = {"uv": [0, 0, 16, 16], "texture": "#all", "cullface": direction}
        if tinted:
            d["tintindex"] = 0
        return d
    return {
        "parent": "block/block",
        "textures": {"particle": "#all"},
        "elements": [
            plane([-8, -8, 8], [24, 24, 8], {"north": f("north"), "south": f("south")}),
            plane([8, -8, -8], [8, 24, 24], {"east": f("east"), "west": f("west")}),
            plane([-8, 8, -8], [24, 8, 24], {"up": f("up"), "down": f("down")}),
        ],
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

# Our own bushy model (untinted, texture supplied by each leaf model below).
write("novileaves/models/block/bushy_leaves_notint.json", bushy_model(False))
for bid, (name, tex) in OWN.items():
    ns, block = bid.split(":")
    write(f"novileaves/models/block/{name}.json",
          {"parent": "novileaves:block/bushy_leaves_notint", "textures": {"all": tex}})
    write(f"{ns}/blockstates/{block}.json", blockstate(f"novileaves:block/{name}", bid))
for bid, model in REUSE.items():
    ns, block = bid.split(":")
    write(f"{ns}/blockstates/{block}.json", blockstate(model, bid))
print("blockstates:", len(REUSE) + len(OWN))
