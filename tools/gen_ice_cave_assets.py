#!/usr/bin/env python3
"""Generates the resources of Novigen's ice cave blocks (docs/novigen-ice-caverns.md) and the slabs of the older ice cave materials.

Run from the repo root:  python3 tools/gen_ice_cave_assets.py   (needs numpy and Pillow)
Writes textures (drawn by ice_cave_textures.py), models, blockstates, item models, loot tables, English names and the tool and slab tags. Safe to re-run.
Lengths in the models are pixels of a 16 pixel block, as in every Minecraft model.
"""
import json
import os

import ice_cave_textures

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'novigen', 'src', 'main', 'resources')
ASSETS = os.path.join(ROOT, 'assets', 'novigen')
DATA = os.path.join(ROOT, 'data')
TEXTURES = 'novigen:block/ice_cave/'
SIDES = ('north', 'east', 'south', 'west')
TURNS = (0, 90, 180, 270)


def write(path, obj):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, 'w') as f:
        json.dump(obj, f, indent=2)
        f.write('\n')


def model(name, obj):
    write(os.path.join(ASSETS, 'models', 'block', name + '.json'), obj)
    return 'novigen:block/' + name


def item(name, obj):
    write(os.path.join(ASSETS, 'models', 'item', name + '.json'), obj)


def states(name, obj):
    write(os.path.join(ASSETS, 'blockstates', name + '.json'), obj)


# blocks across the pictures that are laid over the walls (SpreadModel)
SPREADS = {'frostrock': 8, 'rimed_frostrock': 8, 'glacial_till': 4, 'glacier_ice': 4, 'deep_ice': 4, 'scalloped_ice': 4, 'ash_banded_ice': 4, 'lake_ice': 4, 'rime': 4,
           'glow_ice': 2}


def spread(name, texture, low=0, high=16):
    """a block (or slab, from low to high) that shows its part of a picture several blocks wide and high"""
    out = {"parent": "minecraft:block/block", "loader": "novigen:spread", "blocks": SPREADS[texture], "from": [0, low, 0], "to": [16, high, 16],
           "textures": {"all": TEXTURES + texture, "particle": TEXTURES + texture + '_particle'}}
    if texture == 'lake_ice':
        out['render_type'] = 'minecraft:translucent'
    return model(name, out)


# ---------------------------------------------------------------- full blocks

def cubes():
    for name in SPREADS:
        states(name, {"variants": {"": {"model": spread(name, name)}}})
        item(name, {"parent": 'novigen:block/' + name})


def edged_ground():
    """frostrock, rimed frostrock and till, with a flat overlay for every side where ice or rime reaches over them"""
    for kind in ('glacier', 'rime'):
        # the overlays of neighbouring sides cross in the corners: a hair of height between them keeps them from flickering
        for axis, height in (('', 16.02 if kind == 'glacier' else 16.06), ('_side', 16.04 if kind == 'glacier' else 16.08)):
            model('ice_edge_%s%s' % (kind, axis), {
                "render_type": "minecraft:cutout", "ambientocclusion": False,
                "textures": {"edge": TEXTURES + 'edge_' + kind, "particle": TEXTURES + 'edge_' + kind},
                "elements": [{"from": [0, height, 0], "to": [16, height, 16], "faces": {"up": {"uv": [0, 0, 16, 16], "texture": "#edge"}}}]})
    for name in ('frostrock', 'rimed_frostrock', 'glacial_till'):
        parts = [{"apply": {"model": 'novigen:block/' + name}}]
        for turn, side in zip(TURNS, SIDES):
            for kind in ('glacier', 'rime'):
                apply = {"model": 'novigen:block/ice_edge_%s%s' % (kind, '_side' if turn % 180 else '')}
                if turn:
                    apply['y'] = turn
                parts.append({"when": {side: kind}, "apply": apply})
        states(name, {"multipart": parts})


def slab_states(name, bottom, top, full_model):
    states(name, {"variants": {"type=bottom": {"model": bottom}, "type=top": {"model": top}, "type=double": {"model": full_model}}})
    item(name, {"parent": bottom})


def spread_slab(material):
    name = material + '_slab'
    slab_states(name, spread(name, material, 0, 8), spread(name + '_top', material, 8, 16), 'novigen:block/' + material)


def slab(name, texture, full_model):
    faces = {"bottom": texture, "top": texture, "side": texture}
    bottom = model(name, {"parent": "minecraft:block/slab", "textures": faces})
    top = model(name + '_top', {"parent": "minecraft:block/slab_top", "textures": faces})
    slab_states(name, bottom, top, full_model)


# ---------------------------------------------------------------- growths

def round1(values):
    return [round(v, 2) for v in values]


def plane(texture, width, height, angle, uv=(0, 0, 16, 16), along='x', base=0.0, shift=(0.0, 0.0), light=None):
    """an upright picture through the middle of the block (moved by shift), turned by angle; along z it starts a quarter turn further"""
    cx, cz = 8 + shift[0], 8 + shift[1]
    if along == 'x':
        lo, hi, sides = [cx - width / 2, base, cz], [cx + width / 2, base + height, cz], ('north', 'south')
    else:
        lo, hi, sides = [cx, base, cz - width / 2], [cx, base + height, cz + width / 2], ('west', 'east')
    out = {"from": round1(lo), "to": round1(hi), "shade": False, "faces": {s: {"uv": list(uv), "texture": texture} for s in sides}}
    if angle:
        out['rotation'] = {"origin": round1([cx, base, cz]), "axis": "y", "angle": angle}
    if light:
        out['forge_data'] = {"block_light": light}
    return out


def cross(texture, height=16, angle=45, light=None):
    """two upright pictures that cross, like the game's flowers; a pixel of the picture is a pixel of the block"""
    return [plane(texture, 16, height, angle, along=a, light=light) for a in ('x', 'z')]


def box(texture, size, height, base=0.0, shift=(0.0, 0.0), rotation=None, skin=0.0, shade=True):
    """an upright box; its sides show the top of the 16 x 32 skin (two blocks high), so every box has a bright top"""
    cx, cz = 8 + shift[0], 8 + shift[1]
    side = {"uv": round1([skin, 0, min(16, skin + size), min(16, height / 2)]), "texture": texture}
    out = {"from": round1([cx - size / 2, base, cz - size / 2]), "to": round1([cx + size / 2, base + height, cz + size / 2]), "shade": shade,
           "faces": dict({s: dict(side) for s in SIDES}, up={"uv": round1([skin, 0, min(16, skin + size), 1]), "texture": texture})}
    if rotation:
        axis, angle = rotation
        out['rotation'] = {"origin": round1([cx, base, cz]), "axis": axis, "angle": angle}
    return out


def growth(name, textures, elements, **more):
    return model(name, dict({"render_type": "minecraft:cutout", "ambientocclusion": False,
                             "textures": dict(textures, particle=next(iter(textures.values()))), "elements": elements}, **more))


# where the shards of a crystal lean: away from the middle, as (shift, axis, angle)
LEANS = {'east': ((1, 0), 'z', -22.5), 'west': ((-1, 0), 'z', 22.5), 'south': ((0, 1), 'x', 22.5), 'north': ((0, -1), 'x', -22.5)}


# Four habits of crystals, so that no two caves have the same ones. Every look is a list of crystals: where the foot stands (blocks / 16 from the middle), how it stands (a side it leans to, two
# letters for a lean of 45 degrees, or an angle it is turned by when it stands upright), width, depth, height, and the height of its point
# (which narrows in steps to this share of the width, the tip).
E, W, S, N = 'east', 'west', 'south', 'north'
HABITS = {
    # ice: blunt columns with flat ends, a tall one in the middle
    'ice': {
        'steps': 0, 'tip': 1,
        'large': [[(0, 0, 22.5, 7, 7, 24, 0), (3.5, 0, E, 5, 5, 15, 0), (-3.5, 0, W, 4, 4, 11, 0), (0, 3.5, S, 5, 5, 13, 0), (0, -3.5, N, 4, 4, 9, 0)],
                  [(0, 0, 45, 6, 6, 28, 0), (3, 0, E, 4, 4, 11, 0), (-3, 0, W, 5, 5, 17, 0), (0, 3, S, 4, 4, 8, 0), (0, -3, N, 5, 5, 14, 0)],
                  [(0, 0, 22.5, 8, 8, 20, 0), (4, 0, E, 5, 5, 17, 0), (-4, 0, W, 5, 5, 13, 0), (0, 4, S, 4, 4, 9, 0)],
                  [(-2, -1, W, 6, 6, 25, 0), (3, 1, E, 6, 6, 21, 0), (0, 3, S, 4, 4, 12, 0), (1, -4, 22.5, 4, 4, 8, 0)],
                  [(-3, -2, 0, 5, 5, 27, 0), (2, -2, 22.5, 5, 5, 21, 0), (-1, 3, 45, 5, 5, 15, 0), (4, 3, -22.5, 4, 4, 9, 0), (-5, 3, 22.5, 3, 3, 6, 0)]],
        'small': [[(0, 0, 22.5, 5, 5, 13, 0), (2.5, 0, E, 4, 4, 9, 0), (0, 2.5, S, 3, 3, 7, 0), (0, -2.5, N, 3, 3, 6, 0)],
                  [(0, 0, 45, 4, 4, 11, 0), (-2, 0, W, 4, 4, 9, 0), (0, -2, N, 3, 3, 7, 0), (2, 0, E, 2, 2, 5, 0)],
                  [(-2, 0, W, 4, 4, 12, 0), (2, 1, E, 4, 4, 10, 0), (0, -3, 22.5, 3, 3, 5, 0)]],
        'shards': [[(0, 0, 22.5, 3, 3, 6, 0), (1.5, 0, E, 2, 2, 4, 0), (0, -1.5, N, 2, 2, 3, 0)], [(0, 0, 45, 2, 2, 4, 0), (-1, 0, W, 3, 3, 5, 0), (0, 1, S, 2, 2, 3, 0)],
                   [(-3, 2, 22.5, 3, 3, 4, 0), (3, -1, E, 2, 2, 5, 0), (0, -4, 45, 2, 2, 2, 0)]]},
    # Ribben: flat blades with long points that burst out of one spot to all sides, thin ones between broad ones
    'blade': {
        'steps': 3, 'tip': .19,
        'large': [[(0, 0, 22.5, 8, 4, 29, 13), (2, 0, E, 4, 7, 24, 11), (-2, 1, W, 3, 6, 19, 9), (0, 3, S, 6, 3, 15, 8), (1, -3, 'NN', 5, 3, 13, 7)],
                  [(-1, 0, W, 4, 8, 28, 13), (2, 1, E, 3, 5, 21, 10), (3, -1, 'EE', 3, 5, 15, 8), (0, -2, N, 6, 3, 18, 9), (-3, 2, 'WW', 3, 4, 12, 7)],
                  [(0, 1, S, 9, 4, 25, 12), (0, -1, N, 7, 3, 28, 13), (3, 0, 'EE', 2, 4, 16, 8), (-3, 0, 22.5, 4, 2, 14, 7)],
                  [(-4, 0, W, 3, 6, 17, 9), (-1, 0, -22.5, 6, 3, 30, 14), (2, 0, E, 3, 6, 25, 11), (4, 1, 'EE', 3, 5, 17, 9), (0, 4, 'SS', 4, 2, 11, 6), (0, -3, N, 4, 2, 16, 8)],
                  [(0, 0, E, 5, 8, 27, 14), (-2, -2, N, 5, 3, 20, 10), (-3, 2, 'WW', 3, 6, 17, 9), (1, 3, S, 5, 3, 13, 7)],
                  [(1, 0, 45, 7, 3, 26, 12), (-3, 0, 'WW', 3, 7, 20, 10), (3, -2, 'EE', 3, 4, 13, 7), (0, 3, 'SS', 5, 3, 16, 8), (0, -3, 'NN', 6, 3, 18, 9)]],
        'small': [[(0, 0, 22.5, 5, 2.5, 16, 8), (1, 0, E, 2.5, 4, 13, 6), (-1, 1, 'WW', 2, 4, 10, 5), (0, -2, N, 4, 2, 8, 4)],
                  [(0, 0, W, 3, 5, 15, 7), (2, 0, 'EE', 2, 4, 11, 6), (0, 2, S, 4, 2, 9, 5)],
                  [(0, 1, S, 5, 2.5, 14, 7), (0, -1, 'NN', 5, 2, 11, 6), (2, 0, E, 2, 3, 12, 6), (-3, 0, 'WW', 2, 3, 7, 4)],
                  [(-2, 0, 45, 4, 2, 12, 6), (1, 1, E, 2.5, 5, 16, 8), (0, -2, 'NN', 3, 2, 8, 4)]],
        'shards': [[(0, 0, E, 1.5, 3, 7, 4), (-1, 1, 'WW', 1.5, 2, 5, 3), (0, -1, N, 2, 1.5, 6, 3)], [(-3, 2, 22.5, 2.5, 1.5, 6, 4), (2, 0, 'EE', 1.5, 2.5, 7, 4), (0, -3, N, 2, 1.5, 4, 2)],
                   [(0, 0, 'SS', 3, 1.5, 7, 4), (2, -2, E, 1.5, 2, 5, 3), (-3, -1, W, 1.5, 2.5, 6, 3)], [(1, 3, S, 2, 1.5, 5, 3), (-2, -2, 45, 2.5, 1.5, 7, 4), (3, -2, 'EE', 1.5, 2, 4, 2)]]},
    # citrine: eight-sided columns with a short point, side by side and nearly upright like organ pipes
    'point': {
        'steps': 2, 'tip': .42, 'round': True,
        'large': [[(-1, 0, 0, 7, 7, 25, 5), (5, 1, 22.5, 5, 5, 17, 4), (0, 6, 0, 4, 4, 11, 3), (-5, -4, 22.5, 4, 4, 9, 3), (3, -5, 0, 3, 3, 6, 2)],
                  [(2, 1, 0, 6, 6, 20, 5), (-4, 1, 22.5, 6, 6, 27, 5), (0, -5, 0, 4, 4, 13, 3), (-1, 6, 22.5, 3, 3, 7, 2)],
                  [(0, 0, W, 6, 6, 22, 5), (4, 1, 0, 5, 5, 14, 4), (-3, 5, 22.5, 4, 4, 9, 3), (0, -5, 0, 4, 4, 12, 3)],
                  [(0, 0, 0, 9, 9, 19, 6), (6, 4, 22.5, 3, 3, 8, 2), (-6, 2, 0, 4, 4, 11, 3), (-2, -6, 22.5, 3, 3, 7, 2), (5, -4, 0, 4, 4, 13, 3)]],
        'small': [[(0, 0, 0, 5, 5, 13, 4), (4, 1, 22.5, 3, 3, 8, 2), (-2, 4, 0, 3, 3, 5, 2)], [(-2, 0, 22.5, 4, 4, 9, 3), (2, 1, 0, 4, 4, 12, 3), (0, -4, 0, 3, 3, 6, 2)],
                  [(0, 0, E, 4, 4, 12, 3), (-3, 1, 0, 4, 4, 8, 3), (1, -4, 22.5, 3, 3, 5, 2)]],
        'shards': [[(0, 0, 0, 3, 3, 6, 2), (3, 2, 22.5, 2, 2, 4, 1), (-3, 1, 0, 2, 2, 3, 1)], [(-2, -2, 22.5, 3, 3, 4, 1), (2, 0, 0, 2, 2, 5, 1), (0, 4, 0, 2, 2, 3, 1)],
                   [(1, 1, 0, 3, 3, 5, 2), (-4, 0, 22.5, 2, 2, 4, 1), (2, -4, 0, 2, 2, 2, 1)]]},
    # sulfur: squat double pyramids, wide in the middle and grown into each other
    'pyramid': {
        'steps': 2, 'tip': .5, 'waist': True,
        'large': [[(0, 0, 0, 11, 11, 17, 7), (6, 2, 45, 6, 6, 9, 4), (-4, 5, 22.5, 6, 6, 8, 3), (-3, -5, 0, 5, 5, 7, 3)],
                  [(-3, 0, 22.5, 9, 9, 20, 8), (4, 1, 45, 8, 8, 12, 5), (1, -5, 0, 5, 5, 8, 3), (-2, 6, 45, 4, 4, 5, 2)],
                  [(0, 0, E, 9, 9, 16, 7), (-4, -2, 45, 8, 8, 11, 5), (1, 5, 0, 6, 6, 7, 3)],
                  [(-4, -3, 0, 8, 8, 13, 5), (4, -2, 22.5, 8, 8, 15, 6), (0, 4, 45, 9, 9, 10, 4)]],
        'small': [[(0, 0, 45, 7, 7, 9, 4), (4, 2, 0, 4, 4, 5, 2), (-3, -3, 22.5, 4, 4, 4, 2)], [(-2, 1, 0, 6, 6, 8, 3), (3, -1, 45, 6, 6, 9, 4)],
                  [(0, 0, W, 6, 6, 10, 4), (3, 2, 22.5, 5, 5, 6, 2), (-1, -4, 0, 4, 4, 4, 2)]],
        'shards': [[(0, 0, 45, 4, 4, 4, 2), (4, 1, 0, 3, 3, 3, 1)], [(-3, 1, 0, 3, 3, 3, 1), (2, -1, 22.5, 4, 4, 3, 1), (1, 4, 45, 2, 2, 3, 1)],
                   [(0, -2, 0, 4, 4, 3, 1), (-2, 3, 45, 3, 3, 4, 2)]]},
}


def crystal(place, steps, tip, skin, texture='#skin', waist=False, **_):
    """The boxes of one crystal: a shaft and a point in steps, all turned about the foot. The skin (16 x 32) hangs from the tip, so every crystal is brightest there."""
    x, z, stand, wide, deep, high, point = place
    if isinstance(stand, str):
        side = {'E': E, 'W': W, 'S': S, 'N': N}.get(stand[0], stand)
        _, axis, angle = LEANS[side]
        rotation = (axis, angle * (2 if len(stand) == 2 else 1))
    else:
        rotation = ('y', stand)
    base = -1.5 if isinstance(stand, str) else -1
    parts = [(0, high - point, 1.0)] if high > point else []
    parts += [(high - point + point * i / steps, high - point + point * (i + 1) / steps, 1 - (1 - tip) * (i + 1) / steps) for i in range(steps)]
    if waist:  # narrower at the foot as well
        middle = parts[0][1]
        parts[:1] = [(0, middle * .45, .72), (middle * .45, middle, 1.0)]
    out = []
    for low, top, share in parts:
        w, d = max(1, wide * share), max(1, deep * share)
        element = {"from": round1([8 + x - w / 2, base + low, 8 + z - d / 2]), "to": round1([8 + x + w / 2, base + top, 8 + z + d / 2]), "shade": True, "faces": {}}
        for side in SIDES:
            width = w if side in ('north', 'south') else d
            left = min(skin, 16 - width)
            element['faces'][side] = {"uv": round1([left, min(15.5, (high - top) / 2), left + width, min(16, max((high - low) / 2, (high - top) / 2 + .5))]), "texture": texture}
        top_v = min(15, (high - top) / 2)
        element['faces']['up'] = {"uv": round1([min(skin, 16 - w), top_v, min(skin, 16 - w) + w, top_v + 1]), "texture": texture}
        if rotation[1]:
            element['rotation'] = {"origin": round1([8 + x, base, 8 + z]), "axis": rotation[0], "angle": rotation[1]}
        out.append(element)
    return out


def crystals(large, small, shards, skin, habit='ice'):
    """three sizes (block names) of one habit in one skin, each in several looks; the growing direction is the facing of an amethyst cluster"""
    upright = {"facing=up": {}, "facing=down": {"x": 180}}
    walls = {"facing=north": {"x": 90}, "facing=east": {"x": 90, "y": 90}, "facing=south": {"x": 90, "y": 180}, "facing=west": {"x": 90, "y": 270}}
    kind = HABITS[habit]
    for name, size in ((large, 'large'), (small, 'small'), (shards, 'shards')):
        models = []
        for i, look in enumerate(kind[size]):
            boxes = []
            for k, place in enumerate(look):
                boxes += crystal(place, skin=(k * 3 + 2) % 10 if k else 0, **kind)
                if kind.get('round') and not isinstance(place[2], str):  # a second one across the first makes eight sides
                    x, z, turn, wide, deep, high, point = place
                    boxes += crystal((x, z, turn - 45, wide * .98, deep * .98, high - .1, point), skin=(k * 3 + 5) % 10, **kind)
            models.append(growth(name if i == 0 else '%s_%d' % (name, i), {"skin": skin}, boxes))
        variants = {k: [dict({"model": m}, **dict(v, **({"y": turn} if turn else {}))) for m in models for turn in TURNS] for k, v in upright.items()}
        variants.update({k: [dict({"model": m}, **v) for m in models] for k, v in walls.items()})
        states(name, {"variants": variants})
        shown_item(name, 'novigen:block/' + name, {large: .5, small: .85, shards: 1.5}[name], -4 if name != shards else 6)


def shown_item(name, parent, scale, down):
    """an item that shows the block's model; tall growths are drawn smaller so they fit the slot"""
    item(name, {"parent": parent, "gui_light": "side", "display": {
        "gui": {"rotation": [20, 225, 0], "translation": [0, down, 0], "scale": [scale] * 3},
        "ground": {"translation": [0, 2, 0], "scale": [scale * .5] * 3},
        "fixed": {"translation": [0, -4, 0], "scale": [scale] * 3},
        "thirdperson_righthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [scale * .6] * 3},
        "firstperson_righthand": {"rotation": [0, 45, 0], "scale": [scale * .65] * 3}}})


def flat_item(name, texture):
    item(name, {"parent": "minecraft:item/generated", "textures": {"layer0": TEXTURES + texture}})


def turned(models):
    return [dict({"model": m}, **({"y": turn} if turn else {})) for m in models for turn in TURNS]


def plumes():
    for name in ('frost_plume', 'rose_plume'):
        variants = {}
        for size, texture, height in (('tall', name + '_tall', 32), ('low', name, 16)):
            foot = name == 'frost_plume' and size == 'tall'  # small leaves around the stem
            textures = dict({"plume": TEXTURES + texture}, **({"feather": TEXTURES + 'frost_feather'} if foot else {}))
            models = [growth('%s_%s_%d' % (name, size, i), textures, cross('#plume', height, angle) + (cross('#feather', 16, turned_by) if foot else []))
                      for i, (angle, turned_by) in enumerate(((45, 0), (22.5, -22.5)))]
            variants['tall=' + ('true' if size == 'tall' else 'false')] = turned(models)
        states(name, {"variants": variants})
        flat_item(name, name)


def small_growths():
    for name, texture, light in (('glimmerbell', 'glow_sprout', 9), ('frost_fern', 'frost_feather', None), ('frozen_shrub', 'frozen_shrub', None)):
        models = [growth(name + end, {"plant": TEXTURES + texture}, cross('#plant', 16, angle, light)) for end, angle in (('', 45), ('_1', 22.5))]
        states(name, {"variants": {"": turned(models)}})
        flat_item(name, texture)

    models = []
    for i, layers in enumerate((((14, 4, None), (11, 8, 22.5), (9, 8, -22.5), (6, 5, 45)), ((12, 5, 22.5), (9, 7, -22.5), (6, 6, 0)))):
        base, boxes = 0, []
        for size, height, angle in layers:
            boxes.append(box('#skin', size, height, base, rotation=('y', angle) if angle else None, skin=min(2, 16 - size)))
            base += height
        models.append(growth('ice_stump' if i == 0 else 'ice_stump_%d' % i, {"skin": TEXTURES + 'ice_stump'}, boxes))
    states('ice_stump', {"variants": {"": turned(models)}})
    shown_item('ice_stump', models[0], .55, -5)


def hanging():
    parts = {'single': (1, 0), 'top_of_two': (2, 0), 'tips_of_two': (2, 1), 'top': (3, 0), 'middle': (3, 1), 'tips': (3, 2)}
    for name in ('icicle_curtain', 'frostbeard'):
        variants = {}
        for part, (length, index) in parts.items():
            texture = '%s_%d_%d' % (name, length, index)
            planes = cross('#ice')
            if name == 'icicle_curtain':
                planes += [plane('#ice', 16, 16, 0, shift=(0, 3)), plane('#ice', 16, 16, 0, (16, 0, 0, 16), shift=(0, -3))]
            variants['part=' + part] = {"model": growth('%s_%s' % (name, part), {"ice": TEXTURES + texture}, planes)}
        states(name, {"variants": variants})
        flat_item(name, name + '_1_0')


# ---------------------------------------------------------------- data

def drop_self(name, slab=False):
    entry = {"type": "minecraft:item", "name": "novigen:" + name}
    if slab:
        entry['functions'] = [
            {"function": "minecraft:set_count", "conditions": [{"condition": "minecraft:block_state_property", "block": "novigen:" + name,
                                                                "properties": {"type": "double"}}], "count": 2, "add": False},
            {"function": "minecraft:explosion_decay"}]
    write(os.path.join(DATA, 'novigen', 'loot_tables', 'blocks', name + '.json'),
          {"type": "minecraft:block", "pools": [{"rolls": 1, "entries": [entry], "conditions": [{"condition": "minecraft:survives_explosion"}]}]})


def add_to_tag(path, ids):
    p = os.path.join(DATA, 'minecraft', 'tags', *path.split('/')) + '.json'
    tag = json.load(open(p))
    tag['values'] += [i for i in ids if i not in tag['values']]
    write(p, tag)


NAMES = {
    'glacier_ice': 'Glacier Ice', 'deep_ice': 'Deep Ice', 'scalloped_ice': 'Scalloped Ice', 'ash_banded_ice': 'Ash-Banded Ice', 'lake_ice': 'Lake Ice', 'rime': 'Rime',
    'frostrock': 'Frostrock', 'rimed_frostrock': 'Rimed Frostrock', 'glacial_till': 'Glacial Till', 'glow_ice': 'Glow Ice', 'glacier_ice_slab': 'Glacier Ice Slab',
    'deep_ice_slab': 'Deep Ice Slab', 'rime_slab': 'Rime Slab', 'frostrock_slab': 'Frostrock Slab', 'glow_ice_crystal': 'Glow Crystal',
    'small_glow_ice_crystal': 'Small Glow Crystal', 'glow_ice_shards': 'Glow Crystal Shards', 'glimmerbell': 'Glow Sprout', 'frost_plume': 'Frost Plume',
    'rose_plume': 'Rose Plume', 'frost_fern': 'Frost Feather', 'frozen_shrub': 'Frozen Shrub', 'ice_stump': 'Ice Stump', 'icicle_curtain': 'Icicle Curtain',
    'frostbeard': 'Frostbeard',
}
SHOVEL = ('rime', 'rime_slab', 'glacial_till')
BY_HAND = ('glimmerbell', 'frost_plume', 'rose_plume', 'frost_fern', 'frozen_shrub', 'icicle_curtain', 'frostbeard')


def main():
    folder = os.path.join(ASSETS, 'textures', 'block', 'ice_cave')
    os.makedirs(folder, exist_ok=True)
    for name, picture in ice_cave_textures.draw_all().items():
        picture.save(os.path.join(folder, name + '.png'))
    cubes()
    edged_ground()
    for material in ('glacier_ice', 'deep_ice', 'rime', 'frostrock'):
        spread_slab(material)
    crystals('glow_ice_crystal', 'small_glow_ice_crystal', 'glow_ice_shards', TEXTURES + 'glow_crystal')
    plumes()
    small_growths()
    hanging()

    names = dict(NAMES)
    slabs = [n for n in NAMES if n.endswith('_slab')]
    for name in NAMES:
        drop_self(name, name in slabs)
    # slabs of the older ice cave materials (same layout as the other cave slabs; a double slab is the full block; ice needs no silk touch)
    old = []
    for material, texture, title in (('packed_ice', 'packed_ice', 'Packed Ice'), ('blue_ice', 'blue_ice', 'Blue Ice'), ('snow_block', 'snow', 'Snow')):
        name = 'cave_%s_slab' % material
        slab(name, 'minecraft:block/' + texture, 'minecraft:block/' + material)
        drop_self(name, True)
        names[name] = title + ' Cave Slab'
        old.append(name)

    p = os.path.join(ASSETS, 'lang', 'en_us.json')
    lang = json.load(open(p))
    lang.update({'block.novigen.' + k: v for k, v in names.items()})
    write(p, lang)
    add_to_tag('blocks/mineable/pickaxe', ['novigen:' + n for n in list(NAMES) + old if n not in SHOVEL + BY_HAND])
    add_to_tag('blocks/mineable/shovel', ['novigen:' + n for n in SHOVEL])
    for kind in ('blocks', 'items'):
        add_to_tag(kind + '/slabs', ['novigen:' + n for n in slabs])


if __name__ == '__main__':
    main()
