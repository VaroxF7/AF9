#!/usr/bin/env python3
"""Generates the resources of Novigen's cave formations (stalactites / stalagmites of every cave stone).

Run from the repo root after changing the material list of NovigenFormations.java:  python3 tools/gen_formation_assets.py
Writes block models (boxes that reuse the rock's own texture), blockstates, item models, loot tables, language entries and the pickaxe tag entries.
"""
import json, os

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'novigen', 'src', 'main', 'resources')
ASSETS = os.path.join(ROOT, 'assets', 'novigen')
DATA = os.path.join(ROOT, 'data')

VANILLA = ["stone", "deepslate", "tuff", "andesite", "diorite", "granite", "calcite"]
TFC = {
    "granite": 1, "diorite": 1, "gabbro": 1, "rhyolite": 1, "basalt": 1, "andesite": 1, "dacite": 1,
    "shale": 1, "claystone": 1, "limestone": 1, "conglomerate": 1, "dolomite": 1, "chert": 1, "chalk": 1,
    "quartzite": 1, "slate": 1, "phyllite": 1, "schist": 1, "gneiss": 1, "marble": 1,
}
THICK = ["tip", "frustum", "middle", "base", "tip_merge"]

# Smooth profile of a stalactite (tip pointing down): per cell a stack of thin slices, the width (in 1/16 blocks) falling linearly from the
# top of the cell to its bottom, so neighbouring cells join without a step and a long spike reads as one tapering cone.
# (width at the top of the cell, width at the bottom); the cells above/below share their edge width.
PROFILE = {
    "base": (13.0, 9.0),
    "middle": (9.0, 9.0),
    "frustum": (9.0, 5.5),
    "tip": (5.5, 0.8),
    "tip_merge": (5.5, 5.5),
}
SLICES = 8


def width(t, top, bottom, i):
    f = (i + 0.5) / SLICES  # 0 at the top of the cell, 1 at the bottom
    if t == "tip":
        f = f ** 0.7  # the point is sharper than a straight cone
    return top + (bottom - top) * f


DOWN = {}
for _t, (_top, _bottom) in PROFILE.items():
    boxes = []
    for _i in range(SLICES):
        w = width(_t, _top, _bottom, _i)
        y2 = 16 - _i * (16 // SLICES)
        y1 = y2 - 16 // SLICES
        boxes.append((round(8 - w / 2, 3), y1, round(8 - w / 2, 3), round(8 + w / 2, 3), y2, round(8 + w / 2, 3)))
    DOWN[_t] = boxes


def write(path, obj):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, 'w') as f:
        json.dump(obj, f, indent=2)
        f.write('\n')


def element(b, up):
    x1, y1, z1, x2, y2, z2 = b
    if up:
        y1, y2 = 16 - y2, 16 - y1
    face = {"texture": "#all"}
    return {"from": [x1, y1, z1], "to": [x2, y2, z2], "faces": {d: dict(face) for d in ("north", "south", "east", "west", "up", "down")}}


def main():
    # shared templates: formation_template/<down|up>_<thickness>
    for up in (False, True):
        for t in THICK:
            write(os.path.join(ASSETS, 'models', 'block', 'formation_template', ('up_' if up else 'down_') + t + '.json'),
                  {"parent": "minecraft:block/block", "textures": {"particle": "#all"}, "elements": [element(b, up) for b in DOWN[t]]})

    materials = [(m, "minecraft:block/" + m, m.replace('_', ' ').title()) for m in VANILLA]
    materials += [("tfc_" + r, "novigen:block/" + r, r.title()) for r in TFC]

    lang_path = os.path.join(ASSETS, 'lang', 'en_us.json')
    lang = json.load(open(lang_path))
    tag_path = os.path.join(DATA, 'minecraft', 'tags', 'blocks', 'mineable', 'pickaxe.json')
    tag = json.load(open(tag_path))

    for mat, tex, title in materials:
        bid = "formation_" + mat
        variants = {}
        for up in (False, True):
            for t in THICK:
                name = bid + '_' + ('up_' if up else 'down_') + t
                write(os.path.join(ASSETS, 'models', 'block', name + '.json'),
                      {"parent": "novigen:block/formation_template/" + ('up_' if up else 'down_') + t, "textures": {"all": tex}})
                variants["vertical_direction=%s,thickness=%s" % ('up' if up else 'down', t)] = {"model": "novigen:block/" + name}
        write(os.path.join(ASSETS, 'blockstates', bid + '.json'), {"variants": variants})
        write(os.path.join(ASSETS, 'models', 'item', bid + '.json'), {"parent": "novigen:block/" + bid + "_down_middle"})
        write(os.path.join(DATA, 'novigen', 'loot_tables', 'blocks', bid + '.json'), {
            "type": "minecraft:block",
            "pools": [{"rolls": 1, "entries": [{"type": "minecraft:item", "name": "novigen:" + bid}],
                       "conditions": [{"condition": "minecraft:survives_explosion"}]}]})
        lang["block.novigen." + bid] = title + " Formation"
        if "novigen:" + bid not in tag["values"]:
            tag["values"].append("novigen:" + bid)

    with open(lang_path, 'w') as f:
        json.dump(lang, f, indent=2, ensure_ascii=False)
        f.write('\n')
    with open(tag_path, 'w') as f:
        json.dump(tag, f, indent=2)
        f.write('\n')
    print("wrote %d materials" % len(materials))


if __name__ == '__main__':
    main()
