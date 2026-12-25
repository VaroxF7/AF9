#!/usr/bin/env python3
"""Generates the resources of Novigen's sulfur caves (NovigenSulfurBlocks, docs/novigen-sulfur-caves.md).

Run from the repo root:  python3 tools/gen_sulfur_cave_assets.py   (needs numpy and Pillow; the two spikes come from tools/gen_formation_assets.py)
Writes textures (drawn by sulfur_cave_textures.py), models, blockstates, item models, loot tables, recipes, English and German names and the tags. Safe to re-run.
"""
import json
import os

import sulfur_cave_textures
from gen_ice_cave_assets import ASSETS, DATA, SIDES, add_to_tag, cross, crystals, drop_self, growth, item, model, plane, slab_states, states, turned, write

TEXTURES = 'novigen:block/sulfur_cave/'
FOLDER = os.path.join(ASSETS, 'textures', 'block', 'sulfur_cave')
RECIPES = os.path.join(DATA, 'novigen', 'recipes')
KINDS = {'sulfur': ('Sulfur', 'Schwefel'), 'cinnabar': ('Cinnabar', 'Zinnober')}
NAMES = {
    'potent_sulfur': ('Potent Sulfur', 'Kräftiger Schwefel'), 'sulfur_crystal': ('Sulfur Crystal', 'Schwefelkristall'),
    'small_sulfur_crystal': ('Small Sulfur Crystal', 'Kleiner Schwefelkristall'), 'sulfur_shards': ('Sulfur Shards', 'Schwefelsplitter'),
    'blue_flame': ('Blue Sulfur Flame', 'Blaue Schwefelflamme'), 'formation_sulfur': ('Sulfur Spike', 'Schwefelzapfen'),
    'formation_cinnabar': ('Cinnabar Spike', 'Zinnoberzapfen'),
}
OTHER_NAMES = {
    'biome.novigen.sulfur_caves': ('Sulfur Caves', 'Schwefelhöhlen'), 'entity.novigen.sulfur_cube': ('Sulfur Cube', 'Schwefelwürfel'),
    'item.novigen.sulfur_cube_spawn_egg': ('Sulfur Cube Spawn Egg', 'Schwefelwürfel-Spawn-Ei'),
    'item.novigen.sulfur_cube_bucket': ('Bucket of Sulfur Cube', 'Schwefelwürfeleimer'),
    'item.novigen.sulfur_cube_bucket.holds': ('Holds: %s', 'Trägt: %s'),
}


def spread(name, material, low=0, high=16):
    return model(name, {"parent": "minecraft:block/block", "loader": "novigen:spread", "blocks": 4, "from": [0, low, 0], "to": [16, high, 16],
                        "textures": {"all": TEXTURES + material, "particle": TEXTURES + material + '_particle'}})


def cube(name, texture=None):
    states(name, {"variants": {"": {"model": model(name, {"parent": "minecraft:block/cube_all", "textures": {"all": texture or TEXTURES + name}})}}})
    item(name, {"parent": 'novigen:block/' + name})


def stairs(name, texture):
    faces = {"bottom": texture, "top": texture, "side": texture}
    models = {'straight': model(name, {"parent": "minecraft:block/stairs", "textures": faces}),
              'inner': model(name + '_inner', {"parent": "minecraft:block/inner_stairs", "textures": faces}),
              'outer': model(name + '_outer', {"parent": "minecraft:block/outer_stairs", "textures": faces})}
    variants = {}
    for i, facing in enumerate(('east', 'south', 'west', 'north')):
        for half in ('bottom', 'top'):
            for shape in ('straight', 'inner_left', 'inner_right', 'outer_left', 'outer_right'):
                # the corner models show the right hand corner; upside down the hands swap
                turn = i * 90
                if shape != 'straight' and (shape.endswith('left') if half == 'bottom' else shape.endswith('right')):
                    turn += -90 if half == 'bottom' else 90
                look = {"model": models[shape.split('_')[0]]}
                if half == 'top':
                    look['x'] = 180
                if turn % 360:
                    look['y'] = turn % 360
                if len(look) > 1:
                    look['uvlock'] = True
                variants['facing=%s,half=%s,shape=%s' % (facing, half, shape)] = look
    states(name, {"variants": variants})
    item(name, {"parent": models['straight']})


def wall(name, texture):
    parts = {part: model('%s_%s' % (name, part), {"parent": 'minecraft:block/template_wall_' + part, "textures": {"wall": texture}}) for part in ('post', 'side', 'side_tall')}
    multipart = [{"when": {"up": "true"}, "apply": {"model": parts['post']}}]
    for height, part in (('low', 'side'), ('tall', 'side_tall')):
        for i, side in enumerate(SIDES):
            multipart.append({"when": {side: height}, "apply": dict({"model": parts[part], "uvlock": True}, **({"y": i * 90} if i else {}))})
    states(name, {"multipart": multipart})
    item(name, {"parent": "minecraft:block/wall_inventory", "textures": {"wall": texture}})


def shaped(name, pattern, source, count, category="building"):
    write(os.path.join(RECIPES, name + '.json'), {"type": "minecraft:crafting_shaped", "category": category, "pattern": pattern, "key": {"#": {"item": 'novigen:' + source}},
                                                  "result": {"item": 'novigen:' + name, "count": count}})


def cut(name, source, count=1):
    write(os.path.join(RECIPES, '%s_from_%s_stonecutting.json' % (name, source)), {"type": "minecraft:stonecutting", "ingredient": {"item": 'novigen:' + source},
                                                                                 "result": 'novigen:' + name, "count": count})


def families():
    """the raw block, polished and as bricks, each with slab, stairs and wall, and the chiseled block; returns the names"""
    names, slabs, stair_names, walls = {}, [], [], []
    for kind, (en, de) in KINDS.items():
        states(kind, {"variants": {"": {"model": spread(kind, kind)}}})
        item(kind, {"parent": 'novigen:block/' + kind})
        cube('polished_' + kind)
        cube(kind + '_bricks')
        cube('chiseled_' + kind)
        names[kind] = (en, de)
        names['polished_' + kind] = ('Polished ' + en, 'Polierter ' + de)
        names[kind + '_bricks'] = (en + ' Bricks', de + 'ziegel')
        names['chiseled_' + kind] = ('Chiseled ' + en, 'Gemeißelter ' + de)
        family = ((kind, kind, en, de + '%s'), ('polished_' + kind, 'polished_' + kind, 'Polished ' + en, 'Polierte %s aus ' + de),
                  (kind + '_bricks', kind + '_brick', en + ' Brick', de + 'ziegel%s'))
        for i, (full, stem, title, german) in enumerate(family):
            texture = TEXTURES + (full + '_particle' if full == kind else full)
            slab = stem + '_slab'
            if full == kind:
                bottom, top = spread(slab, kind, 0, 8), spread(slab + '_top', kind, 8, 16)
            else:
                faces = {"bottom": texture, "top": texture, "side": texture}
                bottom, top = model(slab, {"parent": "minecraft:block/slab", "textures": faces}), model(slab + '_top', {"parent": "minecraft:block/slab_top", "textures": faces})
            slab_states(slab, bottom, top, 'novigen:block/' + full)
            stairs(stem + '_stairs', texture)
            wall(stem + '_wall', texture)
            slabs.append(slab)
            stair_names.append(stem + '_stairs')
            walls.append(stem + '_wall')
            words = (('Slab', 'stufe'), ('Stairs', 'treppe'), ('Wall', 'mauer'))
            for part, (word, wort) in zip(('_slab', '_stairs', '_wall'), words):
                names[stem + part] = ('%s %s' % (title, word), german % (wort.title() if 'aus' in german else wort))
            shaped(slab, ["###"], full, 6)
            shaped(stem + '_stairs', ["#  ", "## ", "###"], full, 4)
            shaped(stem + '_wall', ["###", "###"], full, 6, "misc")
            for source in [f[0] for f in family[:i + 1]]:
                cut(slab, source, 2)
                cut(stem + '_stairs', source)
                cut(stem + '_wall', source)
        shaped('polished_' + kind, ["##", "##"], kind, 4)
        shaped(kind + '_bricks', ["##", "##"], 'polished_' + kind, 4)
        shaped('chiseled_' + kind, ["#", "#"], kind + '_slab', 1)
        cut('polished_' + kind, kind)
        cut(kind + '_bricks', kind)
        cut(kind + '_bricks', 'polished_' + kind)
        cut('chiseled_' + kind, kind)
    return names, slabs, stair_names, walls


def flame():
    path = os.path.join(FOLDER, 'blue_flame.png.mcmeta')
    write(path, {"animation": {"frametime": 2, "interpolate": True}})
    looks = [growth('blue_flame' + end, {"flame": TEXTURES + 'blue_flame'}, cross('#flame', 16, angle, 15) + [plane('#flame', 16, 16, 0, along=a, light=15) for a in 'xz' if angle == 45])
             for end, angle in (('', 45), ('_1', 22.5))]
    states('blue_flame', {"variants": {"": turned(looks)}})
    item('blue_flame', {"parent": "minecraft:item/generated", "textures": {"layer0": TEXTURES + 'blue_flame'}})


def main():
    os.makedirs(FOLDER, exist_ok=True)
    for name, picture in sulfur_cave_textures.draw_all().items():
        picture.save(os.path.join(FOLDER, name + '.png'))
    entities = os.path.join(ASSETS, 'textures', 'entity')
    sulfur_cave_textures.cube().save(os.path.join(entities, 'sulfur_cube.png'))
    sulfur_cave_textures.bucket().save(os.path.join(ASSETS, 'textures', 'item', 'sulfur_cube_bucket.png'))

    names, slabs, stair_names, walls = families()
    cube('potent_sulfur')
    crystals('sulfur_crystal', 'small_sulfur_crystal', 'sulfur_shards', TEXTURES + 'sulfur_crystal', 'pyramid')
    flame()
    item('sulfur_cube_bucket', {"parent": "minecraft:item/generated", "textures": {"layer0": "novigen:item/sulfur_cube_bucket"}})
    item('sulfur_cube_spawn_egg', {"parent": "minecraft:item/template_spawn_egg"})
    write(os.path.join(RECIPES, 'potent_sulfur.json'), {"type": "minecraft:crafting_shapeless", "category": "building", "ingredients": [{"item": "novigen:sulfur"}] * 9,
                                                        "result": {"item": "novigen:potent_sulfur"}})
    for kind in KINDS:
        write(os.path.join(RECIPES, kind + '_from_spikes.json'), {"type": "minecraft:crafting_shaped", "category": "building", "pattern": ["##", "##"],
                                                                 "key": {"#": {"item": 'novigen:formation_' + kind}}, "result": {"item": 'novigen:' + kind}})

    names.update(NAMES)
    for name in names:
        if name == 'blue_flame':
            write(os.path.join(DATA, 'novigen', 'loot_tables', 'blocks', name + '.json'), {"type": "minecraft:block", "pools": []})
        elif not name.startswith('formation_'):
            drop_self(name, name in slabs)
    write(os.path.join(DATA, 'novigen', 'loot_tables', 'entities', 'sulfur_cube.json'), {"type": "minecraft:entity", "pools": []})
    for i, code in enumerate(('en_us', 'de_de')):
        p = os.path.join(ASSETS, 'lang', code + '.json')
        lang = json.load(open(p))
        lang.update({'block.novigen.' + k: v[i] for k, v in names.items()})
        lang.update({k: v[i] for k, v in OTHER_NAMES.items()})
        with open(p, 'w') as f:
            json.dump(lang, f, indent=2, ensure_ascii=False)
            f.write('\n')

    add_to_tag('blocks/mineable/pickaxe', ['novigen:' + n for n in names if n != 'blue_flame' and not n.startswith('formation_')])
    for kind in ('blocks', 'items'):
        add_to_tag(kind + '/slabs', ['novigen:' + n for n in slabs])
        for tag, values in (('stairs', stair_names), ('walls', walls)):
            add_to_tag('%s/%s' % (kind, tag), ['novigen:' + n for n in values])


if __name__ == '__main__':
    main()
