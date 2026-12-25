#!/usr/bin/env python3
"""Snowy bushy leaves for Novileaves: leaves with a snow layer on top look snowy and fluffy.

Own work (idea of "block above is snow" via Fusion's `match_block` predicate as in the MIT-licensed
"Immersive Snowy Leaves" by Typpy San; no files or textures of that pack are used).
For every plain bushy leaf model (parent template_leaves / template_leaves_no_tint, textures all+bushy[+particle]):
  1. X_bushy.json is renamed to X_bushy_base.json (content untouched),
  2. X_bushy_snow.json = the same three crossed planes + untinted snow planes (0.1 unit in front of every face),
  3. X_bushy.json becomes a Fusion composite: snow model when minecraft:snow / snow_block is above, else the base model,
  4. textures/block/<bushy>_snow.png (32x64): top half = snow on the vertical planes, bottom half = snow on the flat plane.
Run:  python3 novileaves/generate_snowy.py   (idempotent; needs Pillow)
"""
import glob, hashlib, json, os, random
from PIL import Image

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "assets")
PARENTS = {"block/template_leaves": "tint", "minecraft:block/template_leaves": "tint",
           "block/template_leaves_no_tint": "notint", "minecraft:block/template_leaves_no_tint": "notint"}
OFF = 0.1  # snow planes this far (1/16 block) in front of the leaf planes: no z-fighting, no visible gap

def make_snow_texture(src, dst, key):
    """32x64 RGBA. Snow sits on the upper part of the vertical planes (dense at the top, ragged lower down,
    like the reference look) and covers the flat plane completely, only on texels where the leaf is opaque."""
    im = Image.open(src).convert("RGBA")
    w, h = im.size
    rnd = random.Random(int(hashlib.md5(key.encode()).hexdigest()[:8], 16))
    out = Image.new("RGBA", (w, h * 2), (0, 0, 0, 0))
    px, po = im.load(), out.load()
    def colour(x, y, depth):
        r, g, b, _ = px[x, y]
        lum = (r + g + b) / 765.0
        k = 0.80 + 0.20 * min(1.0, lum * 1.4)          # keeps some of the leaf's own light/dark pattern
        k *= 1.0 - 0.10 * depth                        # a bit greyer-blue towards the lower, thinner snow
        return (int(238 * k + 4), int(246 * k + 2), int(255 * k), 255)
    for y in range(h):
        t = y / (h - 1)
        # coverage: full on the top 28 %, ragged until ~75 %, nothing below
        cov = 1.0 if t < 0.28 else max(0.0, 1.0 - (t - 0.28) / 0.47)
        for x in range(w):
            if px[x, y][3] < 128:
                continue
            if rnd.random() < cov ** 0.8 + (0.12 if cov > 0 else 0):
                po[x, y] = colour(x, y, t)
            po[x, y + h] = colour(x, y, 0.15 * rnd.random())   # flat plane: all snow
    out.save(dst)

def snow_elements(template):
    """Snow planes for the leaf elements of a template: vertical planes use the upper texture half, flat plane the lower."""
    els = []
    for e in template["elements"]:
        for face, f in e["faces"].items():
            frm, to = list(map(float, e["from"])), list(map(float, e["to"]))
            if face == "down":
                continue
            ax = {"north": 2, "south": 2, "east": 0, "west": 0, "up": 1}[face]
            sign = 1 if face in ("south", "east", "up") else -1
            frm[ax] += sign * OFF; to[ax] += sign * OFF
            v = [0, 0, 16, 8] if face != "up" else [0, 8, 16, 16]
            nf = {"uv": v, "texture": "#snow"}
            if face == "up":
                nf["rotation"] = f.get("rotation", 0)
            els.append({"from": frm, "to": to, "shade": False, "faces": {face: nf}})
    return els

def hide_slabs_on_snowy_leaves():
    """A thin snow layer (1-3) on a snowy leaf is hidden: the leaf already shows the snow, and the flat slab
    stuck out of the fluffy canopy like a floating plate. Only leaf blocks whose model was converted above."""
    import re
    def converted(ns, ref):
        n, _, p = ref.rpartition(":")
        f = os.path.join(ROOT, n or ns, "models", p + ".json")
        return os.path.exists(f) and "loader" in json.load(open(f))
    blocks = set()
    for f in glob.glob(os.path.join(ROOT, "*/blockstates/*.json")):
        ns = os.path.relpath(f, ROOT).split(os.sep)[0]
        text = open(f).read()
        if any(converted(ns, m) for m in set(re.findall(r'"model"\s*:\s*"([^"]+)"', text))):
            blocks.add(ns + ":" + os.path.basename(f)[:-5])
    blocks = sorted(blocks)
    mdir = os.path.join(ROOT, "minecraft/models/block")
    json.dump({"textures": {"particle": "minecraft:block/snow"}, "elements": []},
              open(os.path.join(mdir, "snow_hidden.json"), "w"), indent=1)
    variants = {}
    for layers, vanilla in ((1, "snow_height2"), (2, "snow_height4"), (3, "snow_height6")):
        name = vanilla + "_on_leaves"
        json.dump({"loader": "fusion:model", "type": "composite", "models": [[
            {"model": "minecraft:block/snow_hidden",
             "condition": {"type": "match_block", "offset": [0, -1, 0], "ignore_missing": True, "blocks": blocks}},
            "minecraft:block/" + vanilla]]}, open(os.path.join(mdir, name + ".json"), "w"))
        variants[f"layers={layers}"] = {"model": "minecraft:block/" + name}
    for layers, vanilla in ((4, "snow_height8"), (5, "snow_height10"), (6, "snow_height12"), (7, "snow_height14"), (8, "snow_block")):
        variants[f"layers={layers}"] = {"model": "minecraft:block/" + vanilla}
    json.dump({"variants": variants}, open(os.path.join(ROOT, "minecraft/blockstates/snow.json"), "w"), indent=1)
    print("snow layer hidden on", len(blocks), "leaf blocks")

def main():
    made_tex = {}
    n = 0
    for path in sorted(glob.glob(os.path.join(ROOT, "*/models/block/*_bushy.json"))):
        d = json.load(open(path))
        if "loader" in d:
            continue
        kind = PARENTS.get(d.get("parent"))
        tex = d.get("textures", {})
        if kind is None or "bushy" not in tex or "all" not in tex or set(tex) - {"all", "bushy", "particle"}:
            continue
        bushy = tex["bushy"]
        ns, _, p = bushy.rpartition(":")
        src = os.path.join(ROOT, ns or "minecraft", "textures", p + ".png")
        if not os.path.exists(src):
            continue
        dst = os.path.join(ROOT, ns or "minecraft", "textures", p + "_snow.png")
        if dst not in made_tex:
            make_snow_texture(src, dst, bushy); made_tex[dst] = True
        mdir, name = os.path.dirname(path), os.path.basename(path)[:-5]
        modns = path[len(ROOT) + 1:].split(os.sep)[0]
        base_path = os.path.join(mdir, name + "_base.json")
        if not os.path.exists(base_path):
            os.rename(path, base_path)
        snow = {"parent": "novileaves:block/template_leaves_snowy" + ("" if kind == "tint" else "_no_tint"),
                "textures": {"all": tex["all"], "bushy": bushy, "snow": (ns + ":" if ns else "") + p + "_snow"}}
        json.dump(snow, open(os.path.join(mdir, name + "_snow.json"), "w"), indent=1)
        comp = {"loader": "fusion:model", "type": "composite",
                "models": [[
                    {"model": f"{modns}:block/{name}_snow",
                     "condition": {"type": "match_block", "offset": [0, 1, 0],
                                   "blocks": ["minecraft:snow", "minecraft:snow_block"]}},
                    f"{modns}:block/{name}_base"]]}
        json.dump(comp, open(path, "w"), indent=1)
        n += 1
    # templates
    for kind, srcname in (("", "template_leaves"), ("_no_tint", "template_leaves_no_tint")):
        t = json.load(open(os.path.join(ROOT, "minecraft/models/block", srcname + ".json")))
        tmpl = {"parent": "block/block", "textures": {"side": "#bushy", "particle": "#all"},
                "elements": t["elements"] + snow_elements(t)}
        os.makedirs(os.path.join(ROOT, "novileaves/models/block"), exist_ok=True)
        json.dump(tmpl, open(os.path.join(ROOT, "novileaves/models/block", f"template_leaves_snowy{kind}.json"), "w"), indent=1)
    print("models converted:", n, "snow textures:", len(made_tex))
    hide_slabs_on_snowy_leaves()

main()
