#!/usr/bin/env python3
"""Builds Novileaves for Minecraft 26.4 (Ashfall) out of the 1.20.1 pack in this folder.

Run:    python3 novileaves/build_26_4.py OUT.zip [--check MOD.jar ...]
Needs Pillow. --check also compares the result with the jars of the game and its mods.

What 26.4 needs (see README.md):
* Polytone has no version for 26.4. It turned the models by free angles in the blockstates. The game itself can now
  turn model elements by free angles, so each leaf gets one small model per turn. The turns are the same as on 1.20.1.
* "shade": false is now "shade_direction_override": "up". "render_type" is gone, the game looks at the texture.
* Only the mods of the Ashfall pack are built (NAMESPACES). Add a namespace there when its mod joins.
"""
import argparse, io, json, math, os, re, sys, zipfile
from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
ASSETS = os.path.join(HERE, "assets")
FORMAT = 104  # resource pack format of 26.4 and 26.4.1

# namespace in this folder -> namespace on 26.4
NAMESPACES = {"minecraft": "minecraft", "dynamictrees": "dynamictrees", "biomesoplenty": "biomesoplenty", "dtbop": "dtbop",
              "croptopia": "croptopia", "gtceu": "gtceu", "novigen": "ashfall_terrain"}

# blocks that the mods no longer have on 26.4
GONE = {"biomesoplenty:" + b for b in ("orange_maple_leaves", "red_maple_leaves", "yellow_maple_leaves", "rainbow_birch_leaves", "origin_leaves")}
GONE |= {"dtbop:" + b for b in ("dying", "sparse_poplar_leaves", "sparse_undergrowth_leaves")}

# blocks that are new, have a new name, or show other leaves on 26.4 -> bushy model(s)
CHANGED = {
    "biomesoplenty:origin_oak_leaves": ["biomesoplenty:block/origin_leaves_bushy"],
    "biomesoplenty:magenta_maple_leaves": ["biomesoplenty:block/magenta_maple_leaves_bushy"],
    "biomesoplenty:pink_maple_leaves": ["biomesoplenty:block/pink_maple_leaves_bushy"],
    "biomesoplenty:purple_maple_leaves": ["biomesoplenty:block/purple_maple_leaves_bushy"],
    "biomesoplenty:null_leaves": ["novileaves:block/null_leaves_bushy", "novileaves:block/null_leaves_alt_bushy"],
    "dtbop:aspen_leaves": ["minecraft:block/yellow_poplar_leaves_bushy"],
    "dtbop:yellow_maple_leaves": ["minecraft:block/yellow_poplar_leaves_bushy"],
    "dtbop:orange_maple_leaves": ["minecraft:block/orange_poplar_leaves_bushy"],
    "dtbop:red_maple_leaves": ["minecraft:block/red_poplar_leaves_bushy"],
    "dtbop:maple_twiglet_leaves": ["minecraft:block/red_poplar_leaves_bushy"],
    "dtbop:rainbow_birch_leaves": ["minecraft:block/birch_leaves_bushy"],
}

# the new maples of Biomes O' Plenty are its red maple in other colours (dark to light), so the bushy ones are too
MAPLES = {"magenta": ("3d1633", "4b2140", "652e55", "7f3a66"), "pink": ("4f1e2f", "5e2638", "7a3146", "963b4f"),
          "purple": ("28122f", "341d3b", "4c2b54", "65396c")}

MODELS = {f"biomesoplenty:block/{c}_maple_leaves_bushy": {"parent": "block/template_leaves", "textures": {
    "all": f"biomesoplenty:block/{c}_maple_leaves", "bushy": f"biomesoplenty:block/{c}_maple_leaves_bushy"}} for c in MAPLES}
MODELS |= {f"novileaves:block/{n}_bushy": {"parent": "novileaves:block/bushy_leaves_tint", "textures": {"all": f"biomesoplenty:block/{n}"}}
           for n in ("null_leaves", "null_leaves_alt")}
MODELS["biomesoplenty:block/origin_leaves_bushy"] = {"parent": "block/template_leaves", "textures": {
    "all": "biomesoplenty:block/origin_oak_leaves", "bushy": "biomesoplenty:block/origin_leaves_bushy"}}


def full(name):
    return name if ":" in name else "minecraft:" + name

def renamed(name):
    ns, path = full(name).split(":")
    return f"{NAMESPACES.get(ns, ns)}:{path}"

def source_path(name, kind, ending):
    ns, path = full(name).split(":")
    return os.path.join(ASSETS, ns, kind, path + ending)

def load(name):
    if full(name) in MODELS:
        return MODELS[full(name)]
    with open(source_path(name, "models", ".json")) as fh:
        return json.load(fh)

def euler(x, y, z):
    """Turn of a blockstate (Polytone: Y, then X, then Z, all negative) -> the x, y, z of a model element (Z, then Y, then X)."""
    (sx, cx), (sy, cy), (sz, cz) = ((math.sin(math.radians(-a)), math.cos(math.radians(-a))) for a in (x, y, z))
    m00, m10, m20 = cy * cz + sy * sx * sz, cx * sz, -sy * cz + cy * sx * sz
    m21, m22 = sy * sz + cy * sx * cz, cy * cx
    return [round(math.degrees(a), 3) + 0.0 for a in (math.atan2(m21, m22), math.asin(-m20), math.atan2(m10, m00))]

def turned(template, turn):
    """The template with all its planes turned around the middle of the block."""
    model = json.loads(json.dumps(load(template)))
    model["textures"] = {k: v if v.startswith("#") else full(v) for k, v in model.get("textures", {}).items()}
    x, y, z = euler(*turn)
    for element in model["elements"]:
        if element.get("rotation", {}).get("angle"):
            raise SystemExit(f"{template}: an element that is already turned is not supported")
        element["rotation"] = {"origin": [8, 8, 8], "x": x, "y": y, "z": z}
        if element.pop("shade", True) is False:
            element["shade_direction_override"] = "up"
    return model

def build():
    out, sprites = {}, set()

    def put(path, data):
        out[path] = data if isinstance(data, bytes) else json.dumps(data, separators=(",", ":")).encode()

    with open(os.path.join(ASSETS, "minecraft/blockstates/oak_leaves.json")) as fh:
        turns = [(v["x"], v["y"], v["z"]) for v in json.load(fh)["variants"][""]]

    def variants(models):
        """Every turn of every model; writes the models that are not there yet."""
        entries = []
        for name in models:
            leaf = load(name)
            template = full(leaf["parent"])
            ns, path = renamed(name).split(":")
            textures = {k: renamed(v) for k, v in leaf["textures"].items()}
            sprites.update(full(v) for v in leaf["textures"].values())
            for i, turn in enumerate(turns):
                shared = f"{template.split('/')[-1]}/{i}"
                if f"assets/novileaves/models/block/{shared}.json" not in out:
                    put(f"assets/novileaves/models/block/{shared}.json", turned(template, turn))
                put(f"assets/{ns}/models/{path}/{i}.json", {"parent": f"novileaves:block/{shared}", "textures": textures})
                entries.append({"model": f"{ns}:{path}/{i}"})
        return entries

    states = {}
    for ns in NAMESPACES:
        folder = os.path.join(ASSETS, ns, "blockstates")
        for file in sorted(os.listdir(folder)):
            block = f"{ns}:{file[:-5]}"
            if block in GONE or block in CHANGED:
                continue
            with open(os.path.join(folder, file)) as fh:
                states[block] = {key: list(dict.fromkeys(v["model"] for v in (value if isinstance(value, list) else [value])))
                                 for key, value in json.load(fh)["variants"].items()}
    states |= {block: {"": models} for block, models in CHANGED.items()}
    for block, keys in states.items():
        ns, name = renamed(block).split(":")
        put(f"assets/{ns}/blockstates/{name}.json", {"variants": {key: variants(models) for key, models in keys.items()}})

    for colour, palette in MAPLES.items():
        base = "biomesoplenty/textures/block/red_maple_leaves_bushy"
        image = Image.open(os.path.join(ASSETS, base + ".png")).convert("RGBA")
        old = sorted({c for _, c in image.getcolors() if c[3]}, key=lambda c: sum(c[:3]))
        new = dict(zip(old, (tuple(bytes.fromhex(c)) + (255,) for c in palette), strict=True))
        image.putdata([new.get(p, p) for p in image.get_flattened_data()] if hasattr(image, "get_flattened_data") else [new.get(p, p) for p in image.getdata()])
        buffer = io.BytesIO()
        image.save(buffer, "PNG")
        target = f"assets/biomesoplenty/textures/block/{colour}_maple_leaves_bushy"
        put(target + ".png", buffer.getvalue())
        for ending in (".png.mcmeta", "_n.png", "_s.png"):
            with open(os.path.join(ASSETS, base + ending), "rb") as fh:
                put(target + ending, fh.read())

    for sprite in sorted(sprites):  # the pack's own textures that are in use, with their maps for shader packs
        for ending in (".png", ".png.mcmeta", "_n.png", "_s.png"):
            file = source_path(sprite, "textures", ending)
            # null_leaves.png only stood in for a texture that Biomes O' Plenty did not have on 1.20.1
            if os.path.exists(file) and sprite != "biomesoplenty:block/null_leaves":
                ns, path = renamed(sprite).split(":")
                with open(file, "rb") as fh:
                    put(f"assets/{ns}/textures/{path}{ending}", fh.read())

    put("pack.mcmeta", {"pack": {"description": "§2🍁 Novileaves\n§7fork of rainbow's foliage by PoeticRainbow",
                                 "min_format": FORMAT, "max_format": FORMAT}})
    for file in ("pack.png", "README.md"):
        with open(os.path.join(HERE, file), "rb") as fh:
            put(file, fh.read())
    return out

def check(out, jars):
    """Every model and texture must exist, and every leaf block of the game and the mods must be covered."""
    there, problems = set(out), []
    blocks = {}
    for jar in jars:
        with zipfile.ZipFile(jar) as z:
            names = z.namelist()
            there.update(names)
            blocks |= {m[0]: z.read(m[0]) for m in (re.fullmatch(r"assets/[^/]+/blockstates/[^/]+\.json", n) for n in names) if m}
    def has(name, kind, ending):
        ns, path = full(name).split(":")
        return f"assets/{ns}/{kind}/{path}{ending}" in there
    for path, data in out.items():
        if "/models/" in path or "/blockstates/" in path:
            data = json.loads(data)
            if "/blockstates/" in path:
                if path not in blocks:
                    problems.append(f"no such block: {path}")
                used = [e["model"] for v in data["variants"].values() for e in v]
            else:
                used = [data["parent"]]
                problems += [f"{path}: no texture {t}" for t in data.get("textures", {}).values() if t[0] != "#" and not has(t, "textures", ".png")]
            problems += [f"{path}: no model {m}" for m in used if not has(m, "models", ".json")]
        elif path.endswith("_bushy.png"):
            alpha = {c[3] for _, c in Image.open(io.BytesIO(data)).convert("RGBA").getcolors(4096)}
            if alpha - {0, 255}:
                problems.append(f"{path}: half see-through texels, the game would draw it as glass")
    for path, data in blocks.items():
        if path not in out and re.search(r"leaves", path):
            problems.append(f"not covered: {path}")
        elif path in out and "variants" in (old := json.loads(data)) and set(json.loads(out[path])["variants"]) not in ({""}, set(old["variants"])):
            problems.append(f"{path}: the mod has other block states")
    return problems

if __name__ == "__main__":
    args = argparse.ArgumentParser(description="Builds Novileaves for Minecraft 26.4")
    args.add_argument("out")
    args.add_argument("--check", nargs="+", default=[], metavar="JAR")
    args = args.parse_args()
    files = build()
    with zipfile.ZipFile(args.out, "w", zipfile.ZIP_DEFLATED) as z:
        for name in sorted(files):
            z.writestr(zipfile.ZipInfo(name, (2027, 1, 1, 0, 0, 0)), files[name], zipfile.ZIP_DEFLATED)
    print(f"{args.out}: {len(files)} files, {sum('/blockstates/' in n for n in files)} leaf blocks")
    if args.check:
        found = check(files, args.check)
        print("\n".join(found) or "check: nothing wrong")
        sys.exit(bool(found))
