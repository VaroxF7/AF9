#!/usr/bin/env python3
"""Generates Novigen's reef assets (own textures, blockstates, models, loot tables, lang entries) for NovigenCorals.

Run from the repo root: python3 tools/gen_reef_assets.py
Textures are drawn procedurally (no copied art)."""
import json, os, random
from PIL import Image

ROOT = os.path.join("novigen", "src", "main", "resources")
TEX = os.path.join(ROOT, "assets", "novigen", "textures", "block")
BS = os.path.join(ROOT, "assets", "novigen", "blockstates")
MB = os.path.join(ROOT, "assets", "novigen", "models", "block")
MI = os.path.join(ROOT, "assets", "novigen", "models", "item")
LT = os.path.join(ROOT, "data", "novigen", "loot_tables", "blocks")
LANG = os.path.join(ROOT, "assets", "novigen", "lang", "en_us.json")
for d in (TEX, BS, MB, MI, LT):
    os.makedirs(d, exist_ok=True)

SPECIES = {  # name: (base rgb, accent rgb, display)
    "staghorn": ((226, 140, 96), (255, 205, 150), "Staghorn"),
    "pillar": ((140, 100, 196), (205, 170, 240), "Pillar"),
    "plate": ((60, 184, 186), (160, 240, 230), "Plate"),
    "rose": ((222, 62, 108), (255, 150, 180), "Rose"),
    "gold": ((236, 200, 70), (255, 240, 150), "Golden Finger"),
    "azure": ((56, 124, 220), (140, 200, 255), "Azure"),
}


def mix(a, b, t):
    return tuple(int(a[i] + (b[i] - a[i]) * t) for i in range(3))


def block_tex(name, base, acc):
    rnd = random.Random(name)
    im = Image.new("RGBA", (16, 16))
    for x in range(16):
        for y in range(16):
            im.putpixel((x, y), mix(base, (0, 0, 0), rnd.uniform(0.0, 0.18)) + (255,))
    for _ in range(26):  # pits
        x, y = rnd.randrange(16), rnd.randrange(16)
        im.putpixel((x, y), mix(base, (0, 0, 0), 0.45) + (255,))
    for _ in range(22):  # polyp highlights
        x, y = rnd.randrange(16), rnd.randrange(16)
        im.putpixel((x, y), mix(base, acc, 0.8) + (255,))
    im.save(os.path.join(TEX, f"{name}_coral_block.png"))


def stem_tex(name, base, acc):
    rnd = random.Random(name + "stem")
    im = Image.new("RGBA", (16, 16))
    for x in range(16):
        streak = rnd.uniform(-0.1, 0.1)
        for y in range(16):
            c = mix(base, acc, 0.25 + streak + (0.1 if 5 <= x <= 10 else 0.0))
            c = mix(c, (0, 0, 0), rnd.uniform(0.0, 0.14))
            im.putpixel((x, y), c + (255,))
    for _ in range(14):
        im.putpixel((rnd.randrange(16), rnd.randrange(16)), mix(base, acc, 0.9) + (255,))
    im.save(os.path.join(TEX, f"{name}_coral_stem.png"))


def line(im, x0, y0, x1, y1, c):
    n = max(abs(x1 - x0), abs(y1 - y0), 1)
    for i in range(n + 1):
        x = round(x0 + (x1 - x0) * i / n)
        y = round(y0 + (y1 - y0) * i / n)
        if 0 <= x < 16 and 0 <= y < 16:
            im.putpixel((x, y), c)


def sprout_tex(name, base, acc):
    rnd = random.Random(name + "sprout")
    im = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    col = base + (255,)
    tip = acc + (255,)
    # a short branching coral: trunk with three forks, polyp tips
    line(im, 8, 15, 8, 9, col)
    line(im, 7, 15, 7, 12, col)
    for (x1, y1) in ((4, 5), (8, 4), (12, 5)):
        line(im, 8, 9, x1, y1, col)
        im.putpixel((x1, y1), tip)
        if y1 > 0:
            im.putpixel((x1, y1 - 1), tip)
    for (x1, y1) in ((3, 8), (13, 8)):
        line(im, 8, 11, x1, y1, col)
        im.putpixel((x1, y1), tip)
    im.save(os.path.join(TEX, f"{name}_coral_sprout.png"))


def anemone_tex(name, base, acc):
    rnd = random.Random(name)
    im = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    for x in range(5, 11):  # foot
        for y in range(12, 16):
            im.putpixel((x, y), mix(base, (0, 0, 0), 0.25) + (255,))
    for i in range(11):  # tentacles
        x0 = 4 + i * 0.8
        x1 = x0 + rnd.uniform(-2.5, 2.5)
        y1 = rnd.randrange(2, 8)
        line(im, round(x0), 12, round(x1), y1, base + (255,))
        if 0 <= round(x1) < 16:
            im.putpixel((round(x1), y1), acc + (255,))
    im.save(os.path.join(TEX, f"{name}.png"))


def fern_tex():
    rnd = random.Random("fern")
    im = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    dark, light = (30, 120, 96, 255), (110, 210, 150, 255)
    for cx in (5, 11):
        line(im, cx, 15, cx + (1 if cx == 5 else -1), 1, dark)
        for y in range(3, 15, 2):
            w = 1 + (14 - y) // 4
            line(im, cx, y + 1, cx - w, y - 1, light)
            line(im, cx, y + 1, cx + w, y - 1, light)
    im.save(os.path.join(TEX, "reef_fern.png"))


def write(path, obj):
    with open(path, "w") as f:
        json.dump(obj, f, indent=2)
        f.write("\n")


def loot(name):
    write(os.path.join(LT, f"{name}.json"), {
        "type": "minecraft:block",
        "pools": [{"rolls": 1, "entries": [{"type": "minecraft:item", "name": f"novigen:{name}"}],
                   "conditions": [{"condition": "minecraft:survives_explosion"}]}],
    })


def item_block(name):
    write(os.path.join(MI, f"{name}.json"), {"parent": f"novigen:block/{name}"})


def item_flat(name, tex):
    write(os.path.join(MI, f"{name}.json"), {"parent": "minecraft:item/generated", "textures": {"layer0": f"novigen:block/{tex}"}})


def cross(name, tex):
    write(os.path.join(MB, f"{name}.json"), {"parent": "minecraft:block/cross", "render_type": "minecraft:cutout", "textures": {"cross": f"novigen:block/{tex}"}})
    write(os.path.join(BS, f"{name}.json"), {"variants": {"": {"model": f"novigen:block/{name}"}}})
    item_flat(name, tex)
    loot(name)


def sized_cross(name, tex, h):
    """Crossed planes showing only the lower h pixels of the texture (growth stages)."""
    def plane(angle):
        face = {"uv": [0, 16 - h, 16, 16], "texture": "#cross"}
        return {"from": [0.8, 0, 8], "to": [15.2, h, 8],
                "rotation": {"origin": [8, 8, 8], "axis": "y", "angle": angle, "rescale": True},
                "shade": False, "faces": {"north": face, "south": face}}
    write(os.path.join(MB, f"{name}.json"), {
        "ambientocclusion": False, "render_type": "minecraft:cutout",
        "textures": {"cross": f"novigen:block/{tex}", "particle": f"novigen:block/{tex}"},
        "elements": [plane(45), plane(-45)]})


def main():
    lang = {}
    write(os.path.join(MB, "coral_stem_template.json"), {
        "textures": {"particle": "#stem"},
        "elements": [{"from": [3, 0, 3], "to": [13, 16, 13],
                      "faces": {d: {"texture": "#stem", "uv": [3, 0, 13, 16] if d in ("north", "south", "east", "west") else [3, 3, 13, 13]}
                                for d in ("north", "south", "east", "west", "up", "down")}}]})
    for name, (base, acc, disp) in SPECIES.items():
        block_tex(name, base, acc)
        stem_tex(name, base, acc)
        sprout_tex(name, base, acc)
        b, s, p = f"{name}_coral_block", f"{name}_coral_stem", f"{name}_coral_sprout"
        # coral block
        write(os.path.join(MB, f"{b}.json"), {"parent": "minecraft:block/cube_all", "textures": {"all": f"novigen:block/{b}"}})
        write(os.path.join(BS, f"{b}.json"), {"variants": {"": {"model": f"novigen:block/{b}"}}})
        item_block(b)
        loot(b)
        # stem (axis y/x/z; waterlogged is not part of the model)
        write(os.path.join(MB, f"{s}.json"), {"parent": "novigen:block/coral_stem_template", "textures": {"stem": f"novigen:block/{s}"}})
        m = f"novigen:block/{s}"
        write(os.path.join(BS, f"{s}.json"), {"variants": {
            "axis=y": {"model": m}, "axis=z": {"model": m, "x": 90}, "axis=x": {"model": m, "x": 90, "y": 90}}})
        item_block(s)
        loot(s)
        # sprout: 4 growth stages
        for age, h in enumerate((6, 9, 12, 15)):
            sized_cross(f"{p}_age{age}", p, h)
        write(os.path.join(BS, f"{p}.json"), {"variants": {f"age={a}": {"model": f"novigen:block/{p}_age{a}"} for a in range(4)}})
        item_flat(p, p)
        loot(p)
        lang[f"block.novigen.{b}"] = f"{disp} Coral Block"
        lang[f"block.novigen.{s}"] = f"{disp} Coral Stem"
        lang[f"block.novigen.{p}"] = f"{disp} Coral Sprout"
    anemone_tex("sea_anemone_magenta", (225, 60, 190), (255, 170, 240))
    anemone_tex("sea_anemone_teal", (40, 200, 190), (170, 255, 240))
    fern_tex()
    for n, d in (("sea_anemone_magenta", "Magenta Sea Anemone"), ("sea_anemone_teal", "Teal Sea Anemone"), ("reef_fern", "Reef Fern")):
        cross(n, n)
        lang[f"block.novigen.{n}"] = d
    with open(LANG) as f:
        cur = json.load(f)
    cur.update(lang)
    write(LANG, cur)


main()
