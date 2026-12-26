#!/usr/bin/env python3
"""Generates the Novigen dune sand assets: the rippled texture, and every asset of the dune sand block and its layer block
(blockstate, models, loot, recipes, lang, tags) cloned from the sand layer files. Run from the repo root: python3 tools/gen_dune_sand_assets.py"""
import json, math, os, random
from PIL import Image

RES = "novigen/src/main/resources"
ASSETS = f"{RES}/assets/novigen"
DATA = f"{RES}/data/novigen"


def texture():
    """Soft, slightly wavy diagonal stripes (2 per tile, so it continues across blocks) with fine grain. The stripes use vanilla sand's own light and
    dark colours, so the average colour equals vanilla sand (219, 207, 163) and dune sand does not stand out next to it."""
    rnd = random.Random(516)
    img = Image.new("RGB", (16, 16))
    light, tan = (227, 219, 176), (213, 196, 150)
    for y in range(16):
        for x in range(16):
            w = math.sin(2 * math.pi * (2 * (x + y) / 16.0 + 0.11 * math.sin(2 * math.pi * x / 16.0) + 0.08 * math.sin(2 * math.pi * 2 * y / 16.0)))
            t = 0.5 + 0.5 * w
            t = t * t * (3 - 2 * t)  # a soft edge between the two stripes
            n = rnd.randint(-3, 3)
            img.putpixel((x, y), tuple(max(0, min(255, int(light[i] * t + tan[i] * (1 - t) + n))) for i in range(3)))
    os.makedirs(f"{ASSETS}/textures/block", exist_ok=True)
    img.save(f"{ASSETS}/textures/block/dune_sand.png")


def sub(text):
    return text.replace("novigen:sand_layer", "novigen:dune_sand_layer").replace("novigen:block/sand_layer", "novigen:block/dune_sand_layer") \
        .replace("minecraft:block/sand", "novigen:block/dune_sand")


def clone(src, dst):
    with open(src) as f:
        t = f.read()
    os.makedirs(os.path.dirname(dst), exist_ok=True)
    with open(dst, "w") as f:
        f.write(sub(t))


def write(path, obj):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w") as f:
        json.dump(obj, f, indent=2)
        f.write("\n")


def main():
    texture()
    clone(f"{ASSETS}/blockstates/sand_layer.json", f"{ASSETS}/blockstates/dune_sand_layer.json")
    for i in range(1, 9):
        clone(f"{ASSETS}/models/block/sand_layer_{i}.json", f"{ASSETS}/models/block/dune_sand_layer_{i}.json")
    clone(f"{ASSETS}/models/item/sand_layer.json", f"{ASSETS}/models/item/dune_sand_layer.json")
    clone(f"{DATA}/loot_tables/blocks/sand_layer.json", f"{DATA}/loot_tables/blocks/dune_sand_layer.json")
    # the full block
    write(f"{ASSETS}/blockstates/dune_sand.json", {"variants": {"": {"model": "novigen:block/dune_sand"}}})
    write(f"{ASSETS}/models/block/dune_sand.json", {"parent": "minecraft:block/cube_all", "textures": {"all": "novigen:block/dune_sand"}})
    write(f"{ASSETS}/models/item/dune_sand.json", {"parent": "novigen:block/dune_sand"})
    write(f"{DATA}/loot_tables/blocks/dune_sand.json", {"type": "minecraft:block", "pools": [{"rolls": 1, "bonus_rolls": 0, "entries": [{"type": "minecraft:item", "name": "novigen:dune_sand"}], "conditions": [{"condition": "minecraft:survives_explosion"}]}]})
    # eight layers <-> one block
    write(f"{DATA}/recipes/dune_sand_layer_to_block.json", {"type": "minecraft:crafting_shapeless", "ingredients": [{"item": "novigen:dune_sand_layer"}] * 8, "result": {"item": "novigen:dune_sand"}})
    write(f"{DATA}/recipes/dune_sand_layer_from_block.json", {"type": "minecraft:crafting_shapeless", "ingredients": [{"item": "novigen:dune_sand"}], "result": {"item": "novigen:dune_sand_layer", "count": 8}})
    # lang
    lp = f"{ASSETS}/lang/en_us.json"
    with open(lp) as f:
        lang = json.load(f)
    lang["block.novigen.dune_sand"] = "Dune Sand"
    lang["block.novigen.dune_sand_layer"] = "Dune Sand Layer"
    write(lp, lang)
    # tags
    def add(path, values):
        try:
            with open(path) as f:
                t = json.load(f)
        except FileNotFoundError:
            t = {"replace": False, "values": []}
        for v in values:
            if v not in t["values"]:
                t["values"].append(v)
        write(path, t)
    add(f"{RES}/data/minecraft/tags/blocks/replaceable.json", ["novigen:dune_sand_layer"])
    add(f"{RES}/data/minecraft/tags/blocks/mineable/shovel.json", ["novigen:dune_sand", "novigen:dune_sand_layer"])
    add(f"{RES}/data/minecraft/tags/blocks/sand.json", ["novigen:dune_sand"])
    add(f"{RES}/data/minecraft/tags/items/sand.json", ["novigen:dune_sand"])


if __name__ == "__main__":
    main()
