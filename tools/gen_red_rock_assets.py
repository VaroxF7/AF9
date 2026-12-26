#!/usr/bin/env python3
"""Draws the rock of the Sand Swept Savanna's mesas and desert rocks and its dry tufts, and writes every asset of them (states, models, loot, recipes, tags, names).

Six stones, each with stairs, slab and wall: the prefabs of tools/sand_swept_prefabs are carved from them. The textures follow the game's own (see ice_cave_textures.py, whose
brushes are used here): 16 pixels, about five close colours, small soft patches. Everything is drawn here. Run from the repo root: python3 tools/gen_red_rock_assets.py
"""
import json
import os
import sys

import numpy as np

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import ice_cave_textures as brush
from ice_cave_textures import _hex, lumps, picture, tones

RES = "novigen/src/main/resources"
ASSETS, DATA = f"{RES}/assets/novigen", f"{RES}/data/novigen"

# dark to light
brush.PALETTES.update({
    'red': _hex('7b3520', '8a3f24', '98492a', 'a45331', 'b3613d'),
    'speck_ground': _hex('6f3a2b', '844633', '95523d', 'a35f49'),
    'layered': _hex('7a3d22', '95512e', 'a56038', 'b36e43', 'c28157'),
    'dark': _hex('4b2519', '572c1d', '633323', '703c2a', '7f4733'),
    'dusky': _hex('6d4a42', '7b564d', '876158', '936d63', 'a37d71'),
    'pale': _hex('b3a273', 'c5b584', 'd3c595', 'ded2a6', 'eae0ba'),
})

STONES = {'red_rock': 'Red Rock', 'speckled_red_rock': 'Speckled Red Rock', 'layered_red_rock': 'Layered Red Rock', 'dark_red_rock': 'Dark Red Rock',
          'dusky_rock': 'Dusky Rock', 'pale_rock': 'Pale Rock'}
# stones of the game that have no slab: ours has the look of the full block
SLABS = {'terracotta': 'Terracotta', 'light_gray_terracotta': 'Light Gray Terracotta', 'white_terracotta': 'White Terracotta', 'brown_terracotta': 'Brown Terracotta', 'packed_mud': 'Packed Mud',
         'dead_tube_coral_block': 'Dead Tube Coral', 'dead_brain_coral_block': 'Dead Brain Coral', 'dead_bubble_coral_block': 'Dead Bubble Coral'}
TUFTS = {'dry_tuft': 'Dry Tuft', 'thorn_tuft': 'Thorn Tuft'}


def plain(palette, seed):
    return tones(lumps(16, 3.6, 2.6, seed, grain=.4), palette, (12, 25, 31, 22, 10))


def speckled():
    """red rock with grains of pale and dark stone in it"""
    out = tones(lumps(16, 2.6, 2.2, 31, grain=.6), 'speck_ground', (17, 32, 32, 19))
    grains = lumps(16, 1.9, 1.6, 32, own=1., dome=.6, light=.2, grain=.3)
    order = np.argsort(grains.ravel())[::-1]
    flat = out.reshape(-1, 3)
    flat[order[:18]] = (201, 141, 119)
    flat[order[18:40]] = (182, 115, 92)
    flat[order[-14:]] = (92, 47, 36)
    return out


def bedded(palette, seed, beds):
    """thin flat beds one on the other: a light upper edge, a dark seam under it, the seams broken here and there"""
    r = np.random.default_rng(seed)
    value = lumps(16, 6.5, 1.7, seed, own=.35, light=.1, dome=.2, grain=.3)
    value = (value - value.mean()) / value.std() * .55
    for top, bottom in beds:
        value[top:bottom + 1] += r.uniform(-.25, .45)
        value[top] += .7
        gap = r.integers(0, 16)
        seam = np.ones(16, bool)
        seam[[(gap + i) % 16 for i in range(r.integers(2, 5))]] = False
        value[bottom, seam] -= 1.7
    return tones(value, palette, (13, 22, 30, 24, 11))


TUFT_ROWS = {
    'dry_tuft': """
................
................
................
................
................
.....l..........
.....l....l.....
..l..m...lm..l..
..m..m...m...m..
...m.lm.lm..m...
.l.m..m.m..lm.l.
.m..m.mlm..m..m.
..m.dm.m.lm..m..
..dm.dmm.md.md..
...dm.dmmd.md...
....ddmddmdd....""",
    'thorn_tuft': """
................
................
................
................
................
................
....l......l....
.l..m.l...lm..l.
..m.mm...m.m.m..
..lm.m.l.m.ml...
.l..mm.m.mm..l..
..m..dmm.d.mm...
...mm.dmdm.m..l.
.lm..d.mm.dm.m..
...mmd.dd.dmm...
.....dddddd.....""",
}
TUFT_COLOURS = {'dry_tuft': {'l': (232, 205, 118), 'm': (209, 172, 84), 'd': (160, 122, 58)},
                'thorn_tuft': {'l': (243, 208, 164), 'm': (222, 172, 122), 'd': (176, 120, 80)}}


def tuft(name):
    rows = TUFT_ROWS[name].split()
    rgb, seen = np.zeros((16, 16, 3), np.uint8), np.zeros((16, 16), bool)
    for y, row in enumerate(rows):
        for x, c in enumerate(row):
            if c != '.':
                rgb[y, x], seen[y, x] = TUFT_COLOURS[name][c], True
    return picture(rgb, seen)


def write(path, obj):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w") as f:
        json.dump(obj, f, indent=2)
        f.write("\n")


def clone(path, name, old='claystone_smooth'):
    """the file of another stone's stairs, slab or wall, for this stone"""
    with open(path) as f:
        text = f.read()
    with open(path.replace(old, name), "w") as f:
        f.write(text.replace(old, name))


def add(path, values):
    """at the front of the list: other branches add at its end"""
    with open(path) as f:
        tag = json.load(f)
    tag["values"] = values + [v for v in tag["values"] if v not in values]
    write(path, tag)


def main():
    textures = f"{ASSETS}/textures/block"
    drawn = {
        'red_rock': plain('red', 41), 'speckled_red_rock': speckled(), 'layered_red_rock': bedded('layered', 43, ((0, 2), (3, 5), (6, 9), (10, 12), (13, 15))),
        'dark_red_rock': plain('dark', 44), 'dusky_rock': plain('dusky', 45), 'pale_rock': bedded('pale', 46, ((0, 3), (4, 6), (7, 11), (12, 15))),
    }
    lang_path = f"{ASSETS}/lang/en_us.json"
    with open(lang_path) as f:
        lang = json.load(f)
    for name, label in STONES.items():
        picture(drawn[name]).save(f"{textures}/{name}.png")
        write(f"{ASSETS}/blockstates/{name}.json", {"variants": {"": {"model": f"novigen:block/{name}"}}})
        write(f"{ASSETS}/models/block/{name}.json", {"parent": "minecraft:block/cube_all", "textures": {"all": f"novigen:block/{name}"}})
        write(f"{ASSETS}/models/item/{name}.json", {"parent": f"novigen:block/{name}"})
        write(f"{DATA}/loot_tables/blocks/{name}.json", {"type": "minecraft:block", "pools": [{"rolls": 1, "bonus_rolls": 0, "entries": [
            {"type": "minecraft:item", "name": f"novigen:{name}"}], "conditions": [{"condition": "minecraft:survives_explosion"}]}]})
        lang[f"block.novigen.{name}"] = label
        for part in ('stairs', 'slab', 'wall'):
            lang[f"block.novigen.{name}_{part}"] = f"{label} {part.capitalize()}"
            for folder in (f"{ASSETS}/blockstates", f"{ASSETS}/models/item", f"{DATA}/loot_tables/blocks", f"{DATA}/recipes"):
                clone(f"{folder}/claystone_smooth_{part}.json", name)
        for model in sorted(os.listdir(f"{ASSETS}/models/block")):
            if model.startswith('claystone_smooth_'):
                clone(f"{ASSETS}/models/block/{model}", name)
    for name, label in SLABS.items():
        lang[f"block.novigen.{name}_slab"] = f"{label} Slab"
        for folder in (f"{ASSETS}/blockstates", f"{ASSETS}/models/item", f"{DATA}/loot_tables/blocks", f"{DATA}/recipes", f"{ASSETS}/models/block"):
            for end in ('_slab', '_slab_top') if folder.endswith('models/block') else ('_slab',):
                with open(f"{folder}/claystone_smooth{end}.json") as f:
                    text = f.read()
                for whole in (f"novigen:block/claystone_smooth\"", "novigen:claystone_smooth\""):  # the full block is the game's
                    text = text.replace(whole, whole.replace('novigen', 'minecraft').replace('claystone_smooth', name))
                with open(f"{folder}/{name}{end}.json", "w") as f:
                    f.write(text.replace('claystone_smooth', name))
    for name, label in TUFTS.items():
        tuft(name).save(f"{textures}/{name}.png")
        write(f"{ASSETS}/blockstates/{name}.json", {"variants": {"": {"model": f"novigen:block/{name}"}}})
        write(f"{ASSETS}/models/block/{name}.json", {"parent": "minecraft:block/cross", "render_type": "minecraft:cutout", "textures": {"cross": f"novigen:block/{name}"}})
        write(f"{ASSETS}/models/item/{name}.json", {"parent": "minecraft:item/generated", "textures": {"layer0": f"novigen:block/{name}"}})
        write(f"{DATA}/loot_tables/blocks/{name}.json", {"type": "minecraft:block", "pools": [{"rolls": 1, "bonus_rolls": 0, "entries": [
            {"type": "minecraft:item", "name": f"novigen:{name}"}], "conditions": [{"condition": "minecraft:match_tool", "predicate": {"tag": "forge:shears"}}]}]})
        lang[f"block.novigen.{name}"] = label
    own = [f"block.novigen.{n}{p}" for n in (*STONES, *TUFTS) for p in ('', '_stairs', '_slab', '_wall')] + [f"block.novigen.{n}_slab" for n in SLABS]
    write(lang_path, {k: lang[k] for k in own if k in lang} | {k: v for k, v in lang.items() if k not in own})
    tags = f"{RES}/data/minecraft/tags"
    add(f"{tags}/blocks/mineable/pickaxe.json", [f"novigen:{n}{p}" for n in STONES for p in ('', '_stairs', '_slab', '_wall')] + [f"novigen:{n}_slab" for n in SLABS])
    add(f"{tags}/blocks/replaceable.json", [f"novigen:{n}" for n in TUFTS])
    for kind, part in (('stairs', 'stairs'), ('slabs', 'slab'), ('walls', 'wall')):
        for of in ('blocks', 'items'):
            add(f"{tags}/{of}/{kind}.json", [f"novigen:{n}_{part}" for n in (*STONES, *(SLABS if part == 'slab' else ()))])


if __name__ == "__main__":
    main()
