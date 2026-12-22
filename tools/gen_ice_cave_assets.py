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


def cube(name, texture, render_type=None):
    out = {"parent": "minecraft:block/cube_all", "textures": {"all": TEXTURES + texture}}
    if render_type:
        out['render_type'] = render_type
    return model(name, out)


# ---------------------------------------------------------------- full blocks

def cubes():
    """glacier ice, deep ice, rime (random pictures), ash bands, lake ice, glow ice"""
    for name, count in (('glacier_ice', 3), ('deep_ice', 2), ('rime', 2)):
        models = [cube(name if i == 0 else '%s_%d' % (name, i), '%s_%d' % (name, i)) for i in range(count)]
        states(name, {"variants": {"": [{"model": m} for m in models]}})
    model('ash_banded_ice', {"parent": "minecraft:block/cube_column",
                             "textures": {"side": TEXTURES + 'ash_banded_ice', "end": TEXTURES + 'glacier_ice_0'}})
    cube('lake_ice', 'lake_ice', 'minecraft:translucent')
    cube('glow_ice', 'glow_ice')
    for name in ('ash_banded_ice', 'lake_ice', 'glow_ice'):
        states(name, {"variants": {"": {"model": 'novigen:block/' + name}}})
    for name in ('glacier_ice', 'deep_ice', 'rime', 'ash_banded_ice', 'lake_ice', 'glow_ice'):
        item(name, {"parent": 'novigen:block/' + name})


def scalloped_ice():
    """the picture is two blocks wide and high; every face takes its quarter, so the cups run on over the block edges (ScallopedIceBlock.PART)"""
    variants = {}
    for part in range(8):
        x, y, z = part & 1, part >> 1 & 1, part >> 2 & 1
        # column and row of the quarter, in the directions a face shows its texture (rows count from the top)
        quarter = {'south': (x, 1 - y), 'north': (1 - x, 1 - y), 'west': (z, 1 - y), 'east': (1 - z, 1 - y), 'up': (x, z), 'down': (x, 1 - z)}
        faces = {side: {"uv": [c * 8, r * 8, c * 8 + 8, r * 8 + 8], "texture": "#all", "cullface": side} for side, (c, r) in quarter.items()}
        m = model('scalloped_ice_%d' % part, {"parent": "minecraft:block/block", "textures": {"all": TEXTURES + 'scalloped_ice', "particle": TEXTURES + 'scalloped_ice'},
                                             "elements": [{"from": [0, 0, 0], "to": [16, 16, 16], "faces": faces}]})
        variants['part=%d' % part] = {"model": m}
    states('scalloped_ice', {"variants": variants})
    item('scalloped_ice', {"parent": "novigen:block/scalloped_ice_0"})


def edged_ground():
    """frostrock, rimed frostrock and till, with a flat overlay for every side where ice or rime reaches over them"""
    for kind in ('glacier', 'rime'):
        # the overlays of neighbouring sides cross in the corners: a hair of height between them keeps them from flickering
        for axis, height in (('', 16.02 if kind == 'glacier' else 16.06), ('_side', 16.04 if kind == 'glacier' else 16.08)):
            model('ice_edge_%s%s' % (kind, axis), {
                "render_type": "minecraft:cutout", "ambientocclusion": False,
                "textures": {"edge": TEXTURES + 'edge_' + kind, "particle": TEXTURES + 'edge_' + kind},
                "elements": [{"from": [0, height, 0], "to": [16, height, 16], "faces": {"up": {"uv": [0, 0, 16, 16], "texture": "#edge"}}}]})
    for name, textures in (('frostrock', ('frostrock_0', 'frostrock_1', 'frostrock_2')), ('rimed_frostrock', ('rimed_frostrock',)), ('glacial_till', ('glacial_till',))):
        models = [cube(name if i == 0 else '%s_%d' % (name, i), t) for i, t in enumerate(textures)]
        parts = [{"apply": [{"model": m} for m in models] if len(models) > 1 else {"model": models[0]}}]
        for turn, side in zip(TURNS, SIDES):
            for kind in ('glacier', 'rime'):
                apply = {"model": 'novigen:block/ice_edge_%s%s' % (kind, '_side' if turn % 180 else '')}
                if turn:
                    apply['y'] = turn
                parts.append({"when": {side: kind}, "apply": apply})
        states(name, {"multipart": parts})
        item(name, {"parent": 'novigen:block/' + name})


def slab(name, texture, full_model):
    faces = {"bottom": texture, "top": texture, "side": texture}
    bottom = model(name, {"parent": "minecraft:block/slab", "textures": faces})
    top = model(name + '_top', {"parent": "minecraft:block/slab_top", "textures": faces})
    states(name, {"variants": {"type=bottom": {"model": bottom}, "type=top": {"model": top}, "type=double": {"model": full_model}}})
    item(name, {"parent": bottom})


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


def fan(texture, width, height, uv=(0, 0, 16, 16)):
    """three pictures about 60 degrees apart (the format only knows steps of 22.5)"""
    return [plane(texture, width, height, 0, uv), plane(texture, width, height, 22.5, uv, 'z'), plane(texture, width, height, -22.5, uv, 'z')]


def box(texture, size, height, base=0.0, shift=(0.0, 0.0), rotation=None, skin=0.0, shade=True):
    """an upright box; its sides show the top of the 32 x 64 skin (two blocks high), so every box has a bright top"""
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


def crystals():
    """tilted boxes around a tall one, three sizes; the growing direction is the facing of an amethyst cluster"""
    # per shape: the middle box (size, height), then the shards (side, size, height)
    shapes = {
        'glow_ice_crystal': [((7, 24), [('east', 5.5, 15), ('west', 4.5, 11.5), ('south', 5, 13), ('north', 4, 9)]),
                             ((6.5, 28), [('east', 4.5, 11), ('west', 5.5, 17), ('south', 4, 8.5), ('north', 5, 14)]),
                             ((7.5, 20), [('east', 5, 17), ('west', 5, 13), ('south', 4.5, 9)])],
        'small_glow_ice_crystal': [((4.5, 13), [('east', 3.5, 8.5), ('south', 3, 7), ('north', 3.5, 6)]),
                                   ((4, 11), [('west', 3.5, 9.5), ('north', 3, 7.5), ('east', 2.5, 5)])],
        'glow_ice_shards': [((2.5, 5.5), [('east', 2, 4), ('north', 2, 3)]), ((2, 4), [('west', 2.5, 5), ('south', 1.5, 3)])],
    }
    upright = {"facing=up": {}, "facing=down": {"x": 180}}
    walls = {"facing=north": {"x": 90}, "facing=east": {"x": 90, "y": 90}, "facing=south": {"x": 90, "y": 180}, "facing=west": {"x": 90, "y": 270}}
    for name, looks in shapes.items():
        models = []
        for i, ((size, height), shards) in enumerate(looks):
            boxes = [box('#skin', size, height, -1, (0, 0), ('y', 45 if i == 1 else 22.5), 0, False)]
            for k, (side, s, h) in enumerate(shards):
                (dx, dz), axis, angle = LEANS[side]
                reach = size * .5
                boxes.append(box('#skin', s, h, -1.5, (dx * reach, dz * reach), (axis, angle), (k * 3 + 2) % 10, False))
            models.append(growth(name if i == 0 else '%s_%d' % (name, i), {"skin": TEXTURES + 'glow_crystal'}, boxes))
        variants = {k: [dict({"model": m}, **dict(v, **({"y": turn} if turn else {}))) for m in models for turn in TURNS] for k, v in upright.items()}
        variants.update({k: [dict({"model": m}, **v) for m in models] for k, v in walls.items()})
        states(name, {"variants": variants})
        scale = {'glow_ice_crystal': .5, 'small_glow_ice_crystal': .85, 'glow_ice_shards': 1.5}[name]
        shown_item(name, 'novigen:block/' + name, scale, -4 if name != 'glow_ice_shards' else 6)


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
    spire = (3, 1, 13, 16)  # the plume on its 32 x 64 canvas
    # (shift x, shift z, height, angle) of each spire, for a tall and a low plume
    looks = {'tall': [[(0, 0, 31, 45), (5, 2, 21, 22.5), (-4, 4, 25, 0), (-2, -5, 17, 22.5)], [(1, -1, 29, 22.5), (-5, -2, 23, 45), (4, 4, 16, 0)]],
             'low': [[(0, 0, 16, 45), (5, 3, 11, 22.5), (-4, -4, 13, 0)], [(-1, 2, 15, 22.5), (4, -4, 12, 45), (-5, -3, 9, 0)]]}
    for name in ('frost_plume', 'rose_plume'):
        variants = {}
        for size, shapes in looks.items():
            models = []
            for i, spires in enumerate(shapes):
                planes = []
                for x, z, height, angle in spires:
                    planes += [plane('#plume', height * .36, height, angle, spire, along, 0, (x, z)) for along in ('x', 'z')]
                planes += fan('#feather', 20 if size == 'tall' else 16, 8.5 if size == 'tall' else 6)
                models.append(growth('%s_%s_%d' % (name, size, i), {"plume": TEXTURES + name, "feather": TEXTURES + 'frost_feather'}, planes))
            variants['tall=' + ('true' if size == 'tall' else 'false')] = turned(models)
        states(name, {"variants": variants})
        flat_item(name, name + '_icon')


def small_growths():
    m = growth('glimmerbell', {"sprout": TEXTURES + 'glow_sprout'}, [plane('#sprout', 16, 16, 45, along=a, light=9) for a in ('x', 'z')])
    m1 = growth('glimmerbell_1', {"sprout": TEXTURES + 'glow_sprout'}, [plane('#sprout', 14, 14, 22.5, along=a, light=9) for a in ('x', 'z')])
    states('glimmerbell', {"variants": {"": turned([m, m1])}})
    flat_item('glimmerbell', 'glow_sprout')

    m = growth('frost_fern', {"feather": TEXTURES + 'frost_feather'}, fan('#feather', 21, 9))
    m1 = growth('frost_fern_1', {"feather": TEXTURES + 'frost_feather'}, fan('#feather', 16, 7))
    states('frost_fern', {"variants": {"": turned([m, m1])}})
    flat_item('frost_fern', 'frost_feather')

    twigs = (2, 4, 14, 16)  # 48 x 48 on a 64 x 64 canvas
    m = growth('frozen_shrub', {"twigs": TEXTURES + 'frozen_shrub'}, fan('#twigs', 32, 28, twigs))
    m1 = growth('frozen_shrub_1', {"twigs": TEXTURES + 'frozen_shrub'}, fan('#twigs', 24, 21, twigs))
    states('frozen_shrub', {"variants": {"": turned([m, m1])}})
    flat_item('frozen_shrub', 'frozen_shrub_icon')

    models = []
    for i, layers in enumerate((((13.5, 4, None), (11, 8.5, 22.5), (9.4, 8, -22.5), (6.5, 5, 45)), ((12, 5, 22.5), (9.5, 7, -22.5), (6, 6, 0)))):
        base, boxes = 0, []
        for size, height, angle in layers:
            boxes.append(box('#skin', size, height, base, rotation=('y', angle) if angle else None, skin=min(2.5, 16 - size)))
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
            planes = [plane('#ice', 16, 16, 45, along=a) for a in ('x', 'z')]
            if name == 'icicle_curtain':
                planes += [plane('#ice', 14, 16, 0, along='x', shift=(0, 3)), plane('#ice', 14, 16, 0, (16, 0, 0, 16), 'x', shift=(0, -3))]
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
    scalloped_ice()
    edged_ground()
    for name, texture, full in (('glacier_ice_slab', 'glacier_ice_0', 'glacier_ice'), ('deep_ice_slab', 'deep_ice_0', 'deep_ice'), ('rime_slab', 'rime_0', 'rime'),
                                ('frostrock_slab', 'frostrock_0', 'frostrock')):
        slab(name, TEXTURES + texture, 'novigen:block/' + full)
    crystals()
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
