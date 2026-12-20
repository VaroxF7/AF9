#!/usr/bin/env python3
"""Generates the resources of Novigen's Ice Cavern blocks (glow crystals, frost fern, glimmerbell) and the ice cave slabs.

Run from the repo root:  python3 tools/gen_ice_cave_assets.py
Writes textures (drawn here), models, blockstates, item models, loot tables, language entries and pickaxe tag entries. Safe to re-run.
"""
import json, os, random
from PIL import Image

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'novigen', 'src', 'main', 'resources')
ASSETS = os.path.join(ROOT, 'assets', 'novigen')
DATA = os.path.join(ROOT, 'data')


def write(path, obj):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, 'w') as f:
        json.dump(obj, f, indent=2)
        f.write('\n')


def shard(img, x, base, h, w, rnd, dark, mid, light):
    """a crystal shard: a column that narrows to a point at the top"""
    for dy in range(h):
        y = base - dy
        half = max(0, int(round(w * (1.0 - dy / float(h)) ** 0.8)))
        for dx in range(-half, half + 1):
            px = x + dx
            if 0 <= px < 16 and 0 <= y < 16:
                c = light if dx <= -half + 0 and half > 0 else (dark if dx >= half and half > 0 else mid)
                if dy < 2 and dx == 0:
                    c = (235, 252, 255, 255)
                img.putpixel((px, y), c)


def crystal(name, big, seed):
    rnd = random.Random(seed)
    img = Image.new('RGBA', (16, 16), (0, 0, 0, 0))
    dark, mid, light = (20, 110, 190, 255), (60, 170, 235, 255), (150, 225, 255, 255)
    shards = [(4, 15, 8 if big else 5, 1), (8, 15, 14 if big else 8, 2), (12, 15, 9 if big else 5, 1), (6, 15, 6 if big else 3, 1)] if big else \
             [(5, 15, 5, 1), (9, 15, 8, 1), (12, 15, 4, 1)]
    for x, base, h, w in sorted(shards, key=lambda s: s[2]):
        shard(img, x, base, h, w, rnd, dark, mid, light)
    img.save(os.path.join(ASSETS, 'textures', 'block', name + '.png'))


def fern():
    img = Image.new('RGBA', (16, 16), (0, 0, 0, 0))
    rnd = random.Random(5)
    for x0 in (4, 8, 11):
        for i in range(12):
            y = 15 - i
            x = x0 + int(round((i / 12.0) ** 2 * (1 if x0 < 8 else -1) * 3)) if x0 != 8 else x0
            for dx in (-1, 0, 1):
                if i > 2 and (dx != 0) and i % 2 == 0 and 0 <= x + dx < 16:
                    img.putpixel((x + dx, y), (200, 240, 255, 255))
            if 0 <= x < 16:
                img.putpixel((x, y), (120, 190, 220, 255) if i < 7 else (225, 250, 255, 255))
    img.save(os.path.join(ASSETS, 'textures', 'block', 'frost_fern.png'))


def bells():
    img = Image.new('RGBA', (16, 16), (0, 0, 0, 0))
    for x, top in ((4, 5), (8, 2), (12, 6)):
        for y in range(top + 2, 16):
            img.putpixel((x, y), (110, 170, 200, 255))
        for dx, dy, c in ((-1, 0, (90, 215, 245, 255)), (0, 0, (190, 250, 255, 255)), (1, 0, (90, 215, 245, 255)),
                          (-1, 1, (60, 170, 235, 255)), (0, 1, (120, 225, 255, 255)), (1, 1, (60, 170, 235, 255)),
                          (-2, 2, (40, 140, 215, 255)), (2, 2, (40, 140, 215, 255)), (-1, 2, (60, 170, 235, 255)), (0, 2, (60, 170, 235, 255)), (1, 2, (60, 170, 235, 255))):
            px, py = x + dx, top + dy
            if 0 <= px < 16:
                img.putpixel((px, py), c)
    img.save(os.path.join(ASSETS, 'textures', 'block', 'glimmerbell.png'))


CLUSTER_STATES = {
    "facing=down": {"x": 180}, "facing=east": {"x": 90, "y": 90}, "facing=north": {"x": 90},
    "facing=south": {"x": 90, "y": 180}, "facing=up": {}, "facing=west": {"x": 90, "y": 270},
}


def lang_and_tag(entries, tag_ids):
    p = os.path.join(ASSETS, 'lang', 'en_us.json')
    d = json.load(open(p))
    d.update(entries)
    write(p, d)
    p = os.path.join(DATA, 'minecraft', 'tags', 'blocks', 'mineable', 'pickaxe.json')
    t = json.load(open(p))
    for i in tag_ids:
        if i not in t['values']:
            t['values'].append(i)
    write(p, t)


def drop_self(name):
    return {"type": "minecraft:block", "pools": [{"rolls": 1, "entries": [{"type": "minecraft:item", "name": "novigen:" + name}],
                                                  "conditions": [{"condition": "minecraft:survives_explosion"}]}]}


def main():
    os.makedirs(os.path.join(ASSETS, 'textures', 'block'), exist_ok=True)
    crystal('glow_ice_crystal', True, 1)
    crystal('small_glow_ice_crystal', False, 2)
    fern()
    bells()
    lang = {}
    tags = []
    for name, title in (('glow_ice_crystal', 'Glowing Ice Crystal'), ('small_glow_ice_crystal', 'Small Glowing Ice Crystal')):
        write(os.path.join(ASSETS, 'models', 'block', name + '.json'),
              {"parent": "minecraft:block/cross", "render_type": "minecraft:cutout", "textures": {"cross": "novigen:block/" + name}})
        write(os.path.join(ASSETS, 'blockstates', name + '.json'),
              {"variants": {k: dict({"model": "novigen:block/" + name}, **v) for k, v in CLUSTER_STATES.items()}})
        write(os.path.join(ASSETS, 'models', 'item', name + '.json'), {"parent": "minecraft:item/generated", "textures": {"layer0": "novigen:block/" + name}})
        write(os.path.join(DATA, 'novigen', 'loot_tables', 'blocks', name + '.json'), drop_self(name))
        lang['block.novigen.' + name] = title
        tags.append('novigen:' + name)
    for name, title in (('frost_fern', 'Frost Fern'), ('glimmerbell', 'Glimmerbell')):
        write(os.path.join(ASSETS, 'models', 'block', name + '.json'),
              {"parent": "minecraft:block/cross", "render_type": "minecraft:cutout", "textures": {"cross": "novigen:block/" + name}})
        write(os.path.join(ASSETS, 'blockstates', name + '.json'), {"variants": {"": {"model": "novigen:block/" + name}}})
        write(os.path.join(ASSETS, 'models', 'item', name + '.json'), {"parent": "minecraft:item/generated", "textures": {"layer0": "novigen:block/" + name}})
        write(os.path.join(DATA, 'novigen', 'loot_tables', 'blocks', name + '.json'), drop_self(name))
        lang['block.novigen.' + name] = title
    # slabs of the ice cave materials (same layout as the other cave slabs; a double slab is the full block; a slab drops itself, ice needs no silk touch)
    for mat, tex, title in (('packed_ice', 'packed_ice', 'Packed Ice'), ('blue_ice', 'blue_ice', 'Blue Ice'), ('snow_block', 'snow', 'Snow')):
        name = 'cave_%s_slab' % mat
        t = 'minecraft:block/' + tex
        write(os.path.join(ASSETS, 'models', 'block', name + '.json'),
              {"parent": "minecraft:block/slab", "textures": {"bottom": t, "top": t, "side": t}})
        write(os.path.join(ASSETS, 'models', 'block', name + '_top.json'),
              {"parent": "minecraft:block/slab_top", "textures": {"bottom": t, "top": t, "side": t}})
        write(os.path.join(ASSETS, 'blockstates', name + '.json'), {"variants": {
            "type=bottom": {"model": "novigen:block/" + name}, "type=top": {"model": "novigen:block/" + name + "_top"},
            "type=double": {"model": "minecraft:block/" + mat}}})
        write(os.path.join(ASSETS, 'models', 'item', name + '.json'), {"parent": "novigen:block/" + name})
        write(os.path.join(DATA, 'novigen', 'loot_tables', 'blocks', name + '.json'),
              {"type": "minecraft:block", "pools": [{"rolls": 1, "entries": [{"type": "minecraft:item", "name": "novigen:" + name, "functions": [
                  {"function": "minecraft:set_count", "conditions": [{"condition": "minecraft:block_state_property", "block": "novigen:" + name,
                                                                      "properties": {"type": "double"}}], "count": 2, "add": False},
                  {"function": "minecraft:explosion_decay"}]}], "conditions": [{"condition": "minecraft:survives_explosion"}]}]})
        lang['block.novigen.' + name] = title + ' Cave Slab'
        tags.append('novigen:' + name)
    lang_and_tag(lang, tags)


if __name__ == '__main__':
    main()
