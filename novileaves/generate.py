#!/usr/bin/env python3
"""Generates the AF9-added parts of Novileaves (23 blockstates + bushy models).

Novileaves is AF9's fork of "rainbow's foliage: polytone edition" by PoeticRainbow
(used with the author's permission, see README.md).  The leaves below are the ones the
original does not cover; they point at its bushy models/textures where it has them.
The leaves of our own Novigen trees get clumps drawn here, in the colours of their block texture.
Run:  python3 novileaves/generate.py && python3 novileaves/generate_snowy.py   (needs Pillow)
"""
import json, math, os, random
from PIL import Image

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

# leaf of a Novigen tree -> (blocks that show it, leaf shape, seed): the block itself and the leaves of the Dynamic Tree
DRAWN = {
    "ribben_leaves": (("ribben_leaves", "ribbenwood_leaves"), "pointed", 11),
    "ember_leaves": (("ember_leaves", "emberwood_leaves"), "round", 23),
}
NOVIGEN = os.path.join(os.path.dirname(os.path.dirname(ROOT)), "novigen/src/main/resources/assets/novigen/textures/block/ribben")
# texels of one leaf from its stalk outwards (along, across) and how light each is (0 dark, 1 light)
SHAPES = {
    "pointed": [(0, 0, .2), (1, 0, .45), (1, 1, .3), (1, -1, .75), (2, 0, .6), (2, 1, .4), (2, -1, .9), (3, 0, .8)],
    "round": [(0, 0, .25), (0, 1, .3), (1, 0, .6), (1, 1, .45), (1, -1, .7), (2, 0, .95), (2, 1, .7)],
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

def clump(name, shape, seed):
    """A round, ragged 32x32 clump of single leaves on twigs, about half of it see-through, like the other bushy textures."""
    leaf = Image.open(os.path.join(NOVIGEN, name + ".png")).convert("RGBA")
    colours = sorted({c[:3] for _, c in leaf.getcolors(256) if c[3]}, key=sum)
    # brighter than on the block, in the same hue: the planes get the dim light from inside the crown, a block's faces that from outside
    colours = [tuple(min(255, round(v * 1.3)) for v in c) for c in colours]
    rng = random.Random(seed)
    out = Image.new("RGBA", (32, 32), (0, 0, 0, 0))
    px = out.load()
    spots = []
    for ring, (radius, count) in enumerate(((12.6, 21), (9.2, 16), (5.8, 11), (2.2, 5))):  # outer leaves first, inner ones over them
        turn = rng.random() * 6.283
        for k in range(count):
            a = turn + 6.283 * (k + rng.uniform(-.3, .3)) / count
            r = radius + rng.uniform(-1.6, 1.0)
            spots.append((15.5 + math.cos(a) * r, 15.5 + math.sin(a) * r, a, ring))
    for x, y, a, ring in spots:
        for t in range(3):  # the twig back towards the middle
            tx, ty = round(x - math.cos(a) * t), round(y - math.sin(a) * t)
            if px[tx, ty][3] == 0:
                px[tx, ty] = (*colours[0], 255)
        way = a + rng.uniform(-.9, .9)
        shade = rng.uniform(-.22, .12) + (15.5 - y) * .012  # the upper leaves are a little lighter
        for along, across, light in SHAPES[shape]:
            lx = round(x + math.cos(way) * along - math.sin(way) * across)
            ly = round(y + math.sin(way) * along + math.cos(way) * across)
            if 0 <= lx < 32 and 0 <= ly < 32:
                k = min(len(colours) - 1, max(0, round((light + shade) * (len(colours) - 1))))
                px[lx, ly] = (*colours[k], 255)
    return out

def drawn_leaves(name, shape, seed):
    folder = os.path.join(ROOT, "novigen/textures/block")
    os.makedirs(folder, exist_ok=True)
    clump(name, shape, seed).save(os.path.join(folder, name + "_bushy.png"))
    write(f"novigen/textures/block/{name}_bushy.png.mcmeta", {"texture": {"mipmap_strategy": "dark_cutout"}})
    # for shader packs (labPBR): the clump is lit like a ball, and light shines through its leaves
    normal = Image.new("RGBA", (32, 32))
    normal.putdata([(x * 255 // 31, y * 255 // 31, 255, 255) for y in range(32) for x in range(32)])
    normal.save(os.path.join(folder, name + "_bushy_n.png"))
    Image.new("RGBA", (32, 32), (39, 0, 236, 255)).save(os.path.join(folder, name + "_bushy_s.png"))
    write(f"novigen/models/block/{name}_bushy.json", {"parent": "block/template_leaves_no_tint", "render_type": "minecraft:cutout_mipped",
          "textures": {"all": f"novigen:block/ribben/{name}", "bushy": f"novigen:block/{name}_bushy"}})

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
for name, (blocks, shape, seed) in DRAWN.items():
    drawn_leaves(name, shape, seed)
    for block in blocks:
        write(f"novigen/blockstates/{block}.json", blockstate(f"novigen:block/{name}_bushy", "novigen:" + block))
print("blockstates:", len(REUSE) + len(OWN) + sum(len(d[0]) for d in DRAWN.values()))
