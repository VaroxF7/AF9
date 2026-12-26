#!/usr/bin/env python3
"""Generates the assets of Novigen's hot springs: own 16x16 textures of the thermal mats, the geyserite and the geyser vent, their blockstates, models, loot,
tool tags and names, and the steam particle. Run from the repo root: python3 tools/gen_hot_spring_assets.py"""
import json, math, os, random
from PIL import Image

RES = "novigen/src/main/resources"
ASSETS = f"{RES}/assets/novigen"
DATA = f"{RES}/data"

# name: (deep colour, main colour, light colour of the crests, seed), English and German name
MATS = {
    "yellow_thermal_mat": ((205, 160, 42), (232, 192, 62), (246, 218, 104), 1, "Yellow Thermal Mat", "Gelbe Thermalmatte"),
    "amber_thermal_mat": ((198, 122, 34), (224, 152, 46), (240, 184, 78), 2, "Amber Thermal Mat", "Bernsteinfarbene Thermalmatte"),
    "orange_thermal_mat": ((184, 84, 32), (212, 110, 42), (232, 146, 70), 3, "Orange Thermal Mat", "Orange Thermalmatte"),
    "rust_thermal_mat": ((138, 54, 34), (168, 72, 42), (194, 98, 60), 4, "Rust Thermal Mat", "Rostrote Thermalmatte"),
    "ochre_thermal_mat": ((158, 116, 82), (186, 142, 104), (210, 170, 132), 5, "Ochre Thermal Mat", "Ockerfarbene Thermalmatte"),
}
STONES = {"geyserite": ("Geyserite", "Geyserit"), "geyser_vent": ("Geyser Vent", "Geysirschlot")}


def dump(path, value):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", newline="\n") as f:
        json.dump(value, f, indent=2, ensure_ascii=False)
        f.write("\n")


def tiled_noise(seed, cells):
    """Smooth value noise on 16x16 that continues across the edges."""
    rnd = random.Random(seed)
    grid = [[rnd.random() for _ in range(cells)] for _ in range(cells)]
    out = []
    for y in range(16):
        row = []
        for x in range(16):
            fx, fy = x * cells / 16.0, y * cells / 16.0
            ix, iy = int(fx), int(fy)
            tx, ty = fx - ix, fy - iy
            tx, ty = tx * tx * (3 - 2 * tx), ty * ty * (3 - 2 * ty)
            a = grid[iy][ix] * (1 - tx) + grid[iy][(ix + 1) % cells] * tx
            b = grid[(iy + 1) % cells][ix] * (1 - tx) + grid[(iy + 1) % cells][(ix + 1) % cells] * tx
            row.append(a * (1 - ty) + b * ty)
        out.append(row)
    return out


def save(name, pixel):
    img = Image.new("RGB", (16, 16))
    for y in range(16):
        for x in range(16):
            img.putpixel((x, y), tuple(max(0, min(255, int(round(c)))) for c in pixel(x, y)))
    os.makedirs(f"{ASSETS}/textures/block", exist_ok=True)
    img.save(f"{ASSETS}/textures/block/{name}.png")


def mix(a, b, t):
    return [a[i] * (1 - t) + b[i] * t for i in range(3)]


def mat_texture(name, deep, main, light, seed):
    """Slimy mat: soft folds that wander over the block, lit on their crests, with a fine grain."""
    rnd = random.Random(900 + seed)
    warp, patch = tiled_noise(seed, 4), tiled_noise(50 + seed, 4)

    def pixel(x, y):
        fold = math.sin(2 * math.pi * ((x + 2 * y) / 16.0 + 0.55 * warp[y][x]))
        t = 0.5 + 0.32 * fold + 0.45 * (patch[y][x] - 0.5)
        c = mix(deep, main, min(1, max(0, t * 1.9))) if t < 0.53 else mix(main, light, min(1, (t - 0.53) * 2.0))
        n = rnd.randint(-4, 4)
        return [v + n for v in c]

    save(name, pixel)


def geyserite_colour(seed):
    rnd = random.Random(seed)
    soft, fine = tiled_noise(seed, 4), tiled_noise(seed + 1, 8)

    def pixel(x, y):
        t = 0.55 * soft[y][x] + 0.45 * fine[y][x]
        c = mix((198, 193, 183), (240, 238, 231), t)
        n = rnd.randint(-3, 3)
        return [v + n for v in c]

    return pixel


def textures():
    for name, (deep, main, light, seed, _, _) in MATS.items():
        mat_texture(name, deep, main, light, seed)
    stone = geyserite_colour(31)
    save("geyserite", stone)
    edge = tiled_noise(77, 8)

    def vent(x, y):
        d = math.hypot(x - 7.5, y - 7.5) + 1.6 * (edge[y][x] - 0.5)
        if d < 3.0:
            return mix((14, 20, 24), (30, 52, 58), max(0, d) / 3.0)
        if d < 4.6:
            return mix((92, 74, 52), (196, 140, 64), (d - 3.0) / 1.6)
        if d < 5.8:
            return mix((206, 160, 84), stone(x, y), (d - 4.6) / 1.2)
        return stone(x, y)

    save("geyser_vent_top", vent)


def add_to_tag(path, ids):
    with open(path) as f:
        tag = json.load(f)
    tag["values"] += [i for i in ids if i not in tag["values"]]
    dump(path, tag)


def add_names(path, names):
    """Appends to the file as text, so the lines that are there stay as they are."""
    with open(path, encoding="utf-8") as f:
        text = f.read()
    have = json.loads(text)
    new = [f'  {json.dumps(k)}: {json.dumps(v, ensure_ascii=False)}' for k, v in names.items() if k not in have]
    if new:
        body = text.rstrip()
        assert body.endswith("}")
        body = body[:-1].rstrip() + ",\n" + ",\n".join(new) + "\n}\n"
        json.loads(body)
        with open(path, "w", encoding="utf-8", newline="\n") as f:
            f.write(body)


def main():
    textures()
    for name in list(MATS) + list(STONES):
        model = {"model": f"novigen:block/{name}"}
        turned = name == "geyserite"  # the folds of the mats run on from block to block
        dump(f"{ASSETS}/blockstates/{name}.json", {"variants": {"": [dict(model, **({"y": a} if a else {})) for a in (0, 90, 180, 270)] if turned else model}})
        if name == "geyser_vent":
            block = {"parent": "minecraft:block/cube_bottom_top",
                     "textures": {"top": "novigen:block/geyser_vent_top", "side": "novigen:block/geyserite", "bottom": "novigen:block/geyserite"}}
        else:
            block = {"parent": "minecraft:block/cube_all", "textures": {"all": f"novigen:block/{name}"}}
        dump(f"{ASSETS}/models/block/{name}.json", block)
        dump(f"{ASSETS}/models/item/{name}.json", {"parent": f"novigen:block/{name}"})
        dump(f"{DATA}/novigen/loot_tables/blocks/{name}.json", {"type": "minecraft:block", "pools": [{
            "rolls": 1, "bonus_rolls": 0, "entries": [{"type": "minecraft:item", "name": f"novigen:{name}"}],
            "conditions": [{"condition": "minecraft:survives_explosion"}]}]})
    dump(f"{ASSETS}/particles/steam.json", {"textures": [f"minecraft:big_smoke_{i}" for i in range(12)]})
    add_to_tag(f"{DATA}/minecraft/tags/blocks/mineable/shovel.json", [f"novigen:{n}" for n in MATS])
    add_to_tag(f"{DATA}/minecraft/tags/blocks/mineable/pickaxe.json", [f"novigen:{n}" for n in STONES])
    for lang, biome, column in (("en_us", "Hot Springs", 0), ("de_de", "Heiße Quellen", 1)):
        names = {f"block.novigen.{n}": m[4 + column] for n, m in MATS.items()}
        names.update({f"block.novigen.{n}": s[column] for n, s in STONES.items()})
        names["biome.novigen.hot_springs"] = biome
        add_names(f"{ASSETS}/lang/{lang}.json", names)


if __name__ == "__main__":
    main()
