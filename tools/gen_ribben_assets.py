#!/usr/bin/env python3
"""Generates the resources of the Ribben caves and the Acidic Plain (NovigenRibbenBlocks, docs/novigen-ribben.md).

Run from the repo root:  python3 tools/gen_ribben_assets.py   (needs numpy and Pillow)
Writes textures (drawn by ribben_textures.py), models, blockstates, item models, loot tables, recipes, English and German names and the tags. Safe to re-run.
"""
import json
import os

import ribben_textures
import ribben_trees
from gen_ice_cave_assets import (ASSETS, DATA, SIDES, TURNS, add_to_tag, cross, crystals, drop_self, growth, item, model, plane, shown_item, slab_states, states, turned,
                                 write)

TEXTURES = 'novigen:block/ribben/'
FOLDER = os.path.join(ASSETS, 'textures', 'block', 'ribben')

# blocks across the pictures that are laid over the walls (SpreadModel)
SPREADS = {'corroded_rock': 8, 'soaked_rock': 8, 'ribben_crust': 4, 'palestone': 8, 'palestone_rubble': 4, 'ribben_moss_block': 4, 'ribben_crystal': 4, 'solid_ribben': 2}
# name: (English, German)
FULL = {'corroded_rock': ('Corroded Rock', 'Zersetzter Fels'), 'soaked_rock': ('Ribben-Soaked Rock', 'Ribbengetränkter Fels'),
        'ribben_crust': ('Ribben Crust', 'Ribbenkruste'), 'palestone': ('Palestone', 'Blassstein'), 'palestone_rubble': ('Palestone Rubble', 'Blassstein-Geröll'),
        'ribben_moss_block': ('Ribben Moss Block', 'Ribbenmoosblock'), 'ribben_crystal': ('Ribben Crystal', 'Ribbenkristall'),
        'solid_ribben': ('Solid Ribben', 'Fester Ribben'), 'ribben_turf': ('Ribben Turf', 'Ribbenrasen'), 'acidic_soil': ('Acidic Soil', 'Saure Erde'),
        'ribbenwood_log': ('Ribbenwood Log', 'Ribbenholzstamm'), 'ribben_leaves': ('Ribben Leaves', 'Ribbenlaub'), 'ember_leaves': ('Ember Leaves', 'Glutlaub')}
SLABS = {'corroded_rock_slab': ('Corroded Rock Slab', 'Zersetzte Felsstufe'), 'palestone_slab': ('Palestone Slab', 'Blasssteinstufe')}
CRYSTALS = {'ribben_shard_cluster': ('Ribben Shard Cluster', 'Ribbensplitter-Haufen'), 'small_ribben_shards': ('Small Ribben Shards', 'Kleine Ribbensplitter'),
            'ribben_splinters': ('Ribben Splinters', 'Ribbennadeln')}
SMALL = {'ribben_grass': ('Ribben Grass', 'Ribbengras'), 'ember_fern': ('Ember Fern', 'Glutfarn'), 'trumpet_cups': ('Trumpet Cups', 'Trompetenkelche'),
         'finger_bush': ('Finger Bush', 'Fingerbusch'), 'ribben_moss_carpet': ('Ribben Moss Carpet', 'Ribbenmoosteppich'),
         'ribben_tendrils': ('Ribben Tendrils', 'Ribbenranken')}
WIDE = {'giant_trumpets': ('Giant Trumpets', 'Riesentrompeten'), 'giant_finger_bush': ('Giant Finger Bush', 'Riesenfingerbusch'),
        'parasol_bush': ('Parasol Bush', 'Schirmbusch'), 'ribbon_fan': ('Ribbon Fan', 'Bandfächer')}
# light of the pictures themselves, so the glowing plants do not go dark in their own shade
GLOW = {'trumpet_cups': 8, 'giant_trumpets': 9}
OTHER = {'block.novigen.ribben_lites': ('Ribben Lites', 'Ribben Lites'), 'fluid_type.novigen.ribben_lites': ('Ribben Lites', 'Ribben Lites'),
         'item.novigen.ribben_lites_bucket': ('Bucket of Ribben Lites', 'Eimer Ribben Lites'), 'block.novigen.ribben_moss_fringe': ('Ribben Moss Fringe', 'Ribbenmoossaum'),
         'biome.novigen.ribben_caves': ('Ribben Caves', 'Ribbenhöhlen'), 'biome.novigen.acidic_plain': ('Acidic Plain', 'Saure Ebene'),
         'biome.novigen.acidic_shallows_ocean': ('Acidic Shallows', 'Saure Untiefen'), 'biome.novigen.acidic_drift_ocean': ('Acidic Drift', 'Saure Drift')}


def spread(name, texture, low=0, high=16):
    out = {"parent": "minecraft:block/block", "loader": "novigen:spread", "blocks": SPREADS[texture], "from": [0, low, 0], "to": [16, high, 16],
           "textures": {"all": TEXTURES + texture, "particle": TEXTURES + texture + '_particle'}}
    if texture == 'ribben_crystal':
        out['render_type'] = 'minecraft:translucent'
    return model(name, out)


def cubes():
    for name in SPREADS:
        states(name, {"variants": {"": {"model": spread(name, name)}}})
        item(name, {"parent": 'novigen:block/' + name})
    for material in ('corroded_rock', 'palestone'):
        name = material + '_slab'
        slab_states(name, spread(name, material, 0, 8), spread(name + '_top', material, 8, 16), 'novigen:block/' + material)

    def plain(name, parent, faces, turns, **more):
        m = model(name, dict({"parent": "minecraft:block/" + parent, "textures": {k: TEXTURES + v for k, v in faces.items()}}, **more))
        states(name, {"variants": {"": turned([m]) if turns else {"model": m}}})
        item(name, {"parent": m})
    plain('ribben_turf', 'cube_bottom_top', {'top': 'ribben_turf_top', 'bottom': 'acidic_soil', 'side': 'ribben_turf_side'}, True)
    plain('acidic_soil', 'cube_all', {'all': 'acidic_soil'}, True)
    plain('ribben_leaves', 'leaves', {'all': 'ribben_leaves'}, False, render_type="minecraft:cutout_mipped")
    plain('ember_leaves', 'leaves', {'all': 'ember_leaves'}, False, render_type="minecraft:cutout_mipped")
    log = model('ribbenwood_log', {"parent": "minecraft:block/cube_column", "textures": {"end": TEXTURES + 'ribbenwood_log_top', "side": TEXTURES + 'ribbenwood_log'}})
    states('ribbenwood_log', {"variants": {"axis=y": {"model": log}, "axis=z": {"model": log, "x": 90}, "axis=x": {"model": log, "x": 90, "y": 90}}})
    item('ribbenwood_log', {"parent": log})
    states('ribben_moss_carpet', {"variants": {"": {"model": spread('ribben_moss_carpet', 'ribben_moss_block', 0, 1)}}})
    item('ribben_moss_carpet', {"parent": 'novigen:block/ribben_moss_carpet'})


def liquid():
    states('ribben_lites', {"variants": {"": {"model": model('ribben_lites', {"textures": {"particle": TEXTURES + 'ribben_lites_still'}})}}})
    item('ribben_lites_bucket', {"parent": "forge:item/bucket", "loader": "forge:fluid_container", "fluid": "novigen:ribben_lites"})
    for name, ticks in (('ribben_lites_still', 4), ('ribben_lites_flow', 3), ('solid_ribben', 6)):
        write(os.path.join(FOLDER, name + '.png.mcmeta'), {"animation": {"frametime": ticks, "interpolate": True}})


def fringe():
    # the overlays of neighbouring sides cross in the corners: a hair of height between them keeps them from flickering
    for axis, height in (('', .1), ('_side', .16)):
        model('ribben_moss_fringe' + axis, {
            "render_type": "minecraft:cutout", "ambientocclusion": False, "textures": {"edge": TEXTURES + 'edge_moss', "particle": TEXTURES + 'edge_moss'},
            "elements": [{"from": [0, height, 0], "to": [16, height, 16], "faces": {"up": {"uv": [0, 0, 16, 16], "texture": "#edge"}}}]})
    states('ribben_moss_fringe', {"multipart": [{"when": {side: "true"}, "apply": dict({"model": 'novigen:block/ribben_moss_fringe' + ('_side' if turn % 180 else '')},
                                                                                     **({"y": turn} if turn else {}))} for turn, side in zip(TURNS, SIDES)]})


def flat_item(name, texture=None):
    item(name, {"parent": "minecraft:item/generated", "textures": {"layer0": TEXTURES + (texture or name)}})


def growths():
    for name, low, tall in (('ribben_grass', ('ribben_grass', 'ribben_grass_1'), 'tall_ribben_grass'), ('ember_fern', ('ember_fern',), 'large_ember_fern')):
        looks = {'false': [growth('%s_low_%d' % (name, i), {"plant": TEXTURES + low[i % len(low)]}, cross('#plant', 16, angle)) for i, angle in enumerate((45, 22.5))],
                 'true': [growth('%s_tall_%d' % (name, i), {"plant": TEXTURES + tall}, cross('#plant', 32, angle)) for i, angle in enumerate((45, 22.5))]}
        states(name, {"variants": {'tall=' + k: turned(v) for k, v in looks.items()}})
        flat_item(name)
    for name in ('trumpet_cups', 'finger_bush'):
        looks = [growth(name + end, {"plant": TEXTURES + name}, cross('#plant', 16, angle, GLOW.get(name))) for end, angle in (('', 45), ('_1', 22.5))]
        states(name, {"variants": {"": turned(looks)}})
        flat_item(name)
    parts = {'single': (1, 0), 'top_of_two': (2, 0), 'tips_of_two': (2, 1), 'top': (3, 0), 'middle': (3, 1), 'tips': (3, 2)}
    states('ribben_tendrils', {"variants": {'part=' + part: {"model": growth('ribben_tendrils_' + part, {"thread": TEXTURES + 'ribben_tendrils_%d_%d' % (length, index)},
                                                                            cross('#thread', light=9))} for part, (length, index) in parts.items()}})
    flat_item('ribben_tendrils', 'ribben_tendrils_1_0')

    # the 2x2 plants: the block in the north-west corner of the lower layer draws the whole plant around the corner the four blocks share, the others draw nothing
    for name in WIDE:
        tall = 16 if name == 'ribbon_fan' else 32
        looks = []
        for i, (first, second) in enumerate((('#a', '#b'), ('#b', '#a'))):
            planes = [plane(texture, 32, tall, turn, along=along, shift=(8, 8), light=GLOW.get(name))
                      for texture, turn in ((first, 45), (second, 0 if i else 22.5)) for along in ('x', 'z')]
            if i:
                planes[0]['rotation']['angle'] = planes[1]['rotation']['angle'] = -45
            looks.append(growth('%s_%d' % (name, i), {"a": TEXTURES + name, "b": TEXTURES + name + '_1'}, planes))
        states(name, {"multipart": [{"when": {"east": "false", "south": "false", "half": "lower"}, "apply": [{"model": m} for m in looks]}]})
        flat_item(name)


def loot(name, pools):
    write(os.path.join(DATA, 'novigen', 'loot_tables', 'blocks', name + '.json'), {"type": "minecraft:block", "pools": pools})


def thing(name, *conditions):
    return dict({"type": "minecraft:item", "name": name}, **({"conditions": list(conditions)} if conditions else {}))


def loot_tables():
    for name in list(FULL) + list(CRYSTALS) + list(SMALL):
        drop_self(name)
    for name in SLABS:
        drop_self(name, True)
    safe = {"condition": "minecraft:survives_explosion"}
    silk = {"condition": "minecraft:match_tool", "predicate": {"enchantments": [{"enchantment": "minecraft:silk_touch", "levels": {"min": 1}}]}}
    shears = {"condition": "minecraft:match_tool", "predicate": {"items": ["minecraft:shears"]}}
    for name in ('ribben_leaves', 'ember_leaves'):
        loot(name, [{"rolls": 1, "entries": [{"type": "minecraft:alternatives", "children": [
            thing('novigen:' + name, {"condition": "minecraft:any_of", "terms": [shears, silk]}),
            thing('minecraft:stick', safe, {"condition": "minecraft:random_chance", "chance": .06})]}]}])
    loot('ribben_turf', [{"rolls": 1, "entries": [{"type": "minecraft:alternatives", "children": [thing('novigen:ribben_turf', silk), thing('novigen:acidic_soil', safe)]}]}])
    for name in WIDE:  # only the corner that draws the plant drops it: one plant, one item
        loot(name, [{"rolls": 1, "entries": [thing('novigen:' + name)], "conditions": [safe, {
            "condition": "minecraft:block_state_property", "block": 'novigen:' + name, "properties": {"east": "false", "south": "false", "half": "lower"}}]}])


def recipes():
    folder = os.path.join(DATA, 'novigen', 'recipes')
    for slab in SLABS:
        write(os.path.join(folder, slab + '.json'), {"type": "minecraft:crafting_shaped", "category": "building", "pattern": ["###"],
                                                     "key": {"#": {"item": 'novigen:' + slab[:-5]}}, "result": {"item": 'novigen:' + slab, "count": 6}})
    write(os.path.join(folder, 'ribben_moss_carpet.json'), {"type": "minecraft:crafting_shaped", "category": "misc", "pattern": ["##"],
                                                            "key": {"#": {"item": "novigen:ribben_moss_block"}}, "result": {"item": "novigen:ribben_moss_carpet", "count": 3}})


def main():
    os.makedirs(FOLDER, exist_ok=True)
    pictures = ribben_textures.draw_all()
    for name, picture in pictures.items():
        picture.save(os.path.join(FOLDER, name + '.png'))
        if name in SPREADS:
            picture.crop((0, 0, 16, 16)).save(os.path.join(FOLDER, name + '_particle.png'))
    cubes()
    liquid()
    crystals('ribben_shard_cluster', 'small_ribben_shards', 'ribben_splinters', TEXTURES + 'shard', 'blade')
    fringe()
    growths()
    loot_tables()
    recipes()

    trees = ribben_trees.write_all()
    names = {'block.novigen.' + k: v for group in (FULL, SLABS, CRYSTALS, SMALL, WIDE) for k, v in group.items()}
    names.update(OTHER)
    names.update(trees)
    for code, which in (('en_us', 0), ('de_de', 1)):
        p = os.path.join(ASSETS, 'lang', code + '.json')
        lang = json.load(open(p))
        lang.update({k: v[which] for k, v in names.items()})
        with open(p, 'w') as f:
            json.dump(lang, f, indent=2, ensure_ascii=False)
            f.write('\n')

    def ids(*blocks):
        return ['novigen:' + b for b in blocks]
    add_to_tag('blocks/mineable/pickaxe', ids('corroded_rock', 'soaked_rock', 'ribben_crust', 'palestone', 'ribben_crystal', 'solid_ribben', *SLABS, *CRYSTALS))
    add_to_tag('blocks/mineable/shovel', ids('palestone_rubble', 'ribben_turf', 'acidic_soil'))
    add_to_tag('blocks/mineable/axe', ids('ribbenwood_log'))
    for kind in ('blocks', 'items'):
        add_to_tag(kind + '/slabs', ids(*SLABS))
        for tag, values in (('leaves', ids('ribben_leaves', 'ember_leaves')), ('logs_that_burn', ids('ribbenwood_log')), ('dirt', ids('ribben_turf', 'acidic_soil', 'ribben_moss_block'))):
            p = os.path.join(DATA, 'minecraft', 'tags', kind, tag + '.json')
            if not os.path.exists(p):
                write(p, {"replace": False, "values": []})
            add_to_tag(kind + '/' + tag, values)
    add_to_tag('blocks/mineable/hoe', ids('ribben_moss_block', 'ribben_moss_carpet', 'ribben_leaves', 'ember_leaves'))
    # GregTech asks for the fluids of its recipes by the tag forge:<name>: without it the recipe is there but takes nothing
    write(os.path.join(DATA, 'forge', 'tags', 'fluids', 'ribben_lites.json'), {"replace": False, "values": ["novigen:ribben_lites"]})


if __name__ == '__main__':
    main()
