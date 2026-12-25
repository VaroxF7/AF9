#!/usr/bin/env python3
"""Generates the resources of the blocks of Novigen's ordinary caves (NovigenRockCaveBlocks, docs/novigen-rock-caves.md).

Run from the repo root:  python3 tools/gen_rock_cave_assets.py [TFC_ASSETS]   (needs numpy and Pillow)
Writes textures (drawn by rock_cave_textures.py), models, blockstates, item models, loot tables, recipes, English and German names and the tags. Safe to re-run.
TFC_ASSETS is the assets/tfc folder of TerraFirmaCraft (EUPL-1.2, see CREDITS-textures.md): given, its gravel, mossy cobble, fern, moss and fungus textures and its
models of loose rocks and fungus are copied again; left out, the copies in the repo stay as they are.
"""
import json
import os
import shutil
import sys

import numpy as np
from PIL import Image

import rock_cave_textures
from gen_ice_cave_assets import (ASSETS, DATA, SIDES, TURNS, add_to_tag, cross, crystals, drop_self, growth, item, model, plane, shown_item, slab_states, states, turned,
                                  write)

TEXTURES = 'novigen:block/rock_cave/'
FOLDER = os.path.join(ASSETS, 'textures', 'block', 'rock_cave')
GROUPS = {
    'igneous_intrusive': {'granite': 'Granit', 'diorite': 'Diorit', 'gabbro': 'Gabbro'},
    'igneous_extrusive': {'rhyolite': 'Rhyolith', 'basalt': 'Basalt', 'andesite': 'Andesit', 'dacite': 'Dazit'},
    'sedimentary': {'shale': 'Schieferton', 'claystone': 'Tonstein', 'limestone': 'Kalkstein', 'conglomerate': 'Konglomerat', 'dolomite': 'Dolomit', 'chert': 'Hornstein',
                    'chalk': 'Kreide'},
    'metamorphic': {'quartzite': 'Quarzit', 'slate': 'Dachschiefer', 'phyllite': 'Phyllit', 'schist': 'Glimmerschiefer', 'gneiss': 'Gneis', 'marble': 'Marmor'},
}
ROCKS = {rock: german for group in GROUPS.values() for rock, german in group.items()}
FLOWSTONES = {'flowstone': ('Flowstone', 'Sinter'), 'amber_flowstone': ('Amber Flowstone', 'Bernsteinsinter'), 'banded_flowstone': ('Banded Flowstone', 'Gebänderter Sinter')}
GROWTHS = {'glowcap': ('Glowcap', 'Leuchtkappe'), 'glowcap_buttons': ('Glowcap Buttons', 'Leuchtkappen-Knöpfe'), 'glowworm_threads': ('Glowworm Threads', 'Glühwurmfäden'),
           'cave_fern': ('Cave Fern', 'Höhlenfarn'), 'beard_moss': ('Beard Moss', 'Bartmoos'), 'shelf_fungus': ('Shelf Fungus', 'Baumpilz')}
CRYSTALS = {'citrine_crystal': ('Citrine Crystal', 'Citrinkristall'), 'small_citrine_crystal': ('Small Citrine Crystal', 'Kleiner Citrinkristall'),
            'citrine_shards': ('Citrine Shards', 'Citrinsplitter')}

# TFC draws its plants grey and tints them by season: these get one colour each, dark to light
GREENS = {'cave_fern': ('26401d', '365926', '4c7630', '6b9440'), 'beard_moss': ('3d4a2b', '56663a', '72834c', '94a468')}


def copy_from_tfc(tfc):
    textures = os.path.join(tfc, 'textures', 'block')
    for rock in ROCKS:
        for kind in ('gravel', 'mossy_cobble'):
            shutil.copyfile(os.path.join(textures, 'rock', kind, rock + '.png'), os.path.join(FOLDER, '%s_%s.png' % (rock, kind)))
    for name, source, colours in (('cave_fern', 'sword_fern/sword_fern', 'cave_fern'), ('beard_moss_body', 'spanish_moss/body', 'beard_moss'),
                                  ('beard_moss_tip', 'spanish_moss/tip', 'beard_moss')):
        picture = np.asarray(Image.open(os.path.join(textures, 'plant', source + '.png')).convert('RGBA'))
        grey, shown = picture[..., :3].mean(-1), picture[..., 3] > 127
        low, high = grey[shown].min(), grey[shown].max()
        ramp = np.array([[int(c[i:i + 2], 16) for i in (0, 2, 4)] for c in GREENS[colours]], float)
        at = np.clip((grey - low) / (high - low), 0, 1) * (len(ramp) - 1)
        out = np.zeros(picture.shape, np.uint8)
        for c in range(3):
            out[..., c] = np.interp(at, range(len(ramp)), ramp[:, c]) * shown
        out[..., 3] = shown * 255
        Image.fromarray(out).save(os.path.join(FOLDER, name + '.png'))
    for side in ('top', 'bottom'):
        shutil.copyfile(os.path.join(textures, 'plant', 'artists_conk', 'artists_conk_%s.png' % side), os.path.join(FOLDER, 'shelf_fungus_%s.png' % side))
    models = os.path.join(tfc, 'models', 'block')
    for i in range(5):
        conk = json.load(open(os.path.join(models, 'plant', 'artists_conk_%d.json' % i)))
        conk.pop('credit', None)
        conk['textures'] = {"0": TEXTURES + 'shelf_fungus_bottom', "1": TEXTURES + 'shelf_fungus_top', "particle": TEXTURES + 'shelf_fungus_top'}
        for e in conk['elements']:  # faces that TFC hides without a texture
            e['faces'] = {side: face for side, face in e['faces'].items() if face['texture'] != '#missing'}
        model('shelf_fungus_%d' % i, conk)
    # the sword fern, smaller than TFC's, in two sizes
    for end, size in (('', .62), ('_1', .8)):
        fern = json.load(open(os.path.join(models, 'plant', 'sword_fern.json')))
        for e in fern['elements']:
            for corner in (e['from'], e['to'], e['rotation']['origin']):
                corner[:] = [round(middle + (v - middle) * size, 2) for v, middle in zip(corner, (8, 0, 8))]
            for face in e['faces'].values():
                face.pop('tintindex')
        growth('cave_fern' + end, {"plant": TEXTURES + 'cave_fern'}, fern['elements'])
    for group in GROUPS:
        for count in (1, 2, 3):
            stones = json.load(open(os.path.join(models, 'rock', 'loose_%s_%d.json' % (group, count))))
            stones.pop('credit', None)
            stones['textures'] = {"particle": "#texture"}
            model('loose_template/%s_%d' % (group, count), stones)


def cube(name, texture):
    states(name, {"variants": {"": {"model": model(name, {"parent": "minecraft:block/cube_all", "textures": {"all": texture}})}}})
    item(name, {"parent": 'novigen:block/' + name})


def rocks():
    for group, names in GROUPS.items():
        for rock in names:
            cube(rock + '_mossy_cobble', TEXTURES + rock + '_mossy_cobble')
            gravel = rock + '_gravel'
            cube(gravel, TEXTURES + gravel)
            states(gravel, {"variants": {"": [dict({"model": 'novigen:block/' + gravel}, **({"y": t} if t else {})) for t in TURNS]}})
            loose(rock, group, 'novigen:block/' + rock)
    loose('stone', 'sedimentary', 'minecraft:block/stone')
    loose('deepslate', 'metamorphic', 'minecraft:block/deepslate')


def loose(rock, group, texture):
    name = rock + '_loose'
    variants = {}
    for count in (1, 2, 3):
        m = model('%s_%d' % (name, count), {"parent": 'novigen:block/loose_template/%s_%d' % (group, count), "textures": {"texture": texture}})
        variants['count=%d' % count] = turned([m])
    states(name, {"variants": variants})
    shown_item(name, 'novigen:block/%s_1' % name, 1.4, 6)


def flowstones():
    def spread(name, material, low, high):
        return model(name, {"parent": "minecraft:block/block", "loader": "novigen:spread", "blocks": 4, "from": [0, low, 0], "to": [16, high, 16],
                            "textures": {"all": TEXTURES + material, "particle": TEXTURES + material + '_particle'}})
    for name in FLOWSTONES:
        states(name, {"variants": {"": {"model": spread(name, name, 0, 16)}}})
        item(name, {"parent": 'novigen:block/' + name})
    slab_states('flowstone_slab', spread('flowstone_slab', 'flowstone', 0, 8), spread('flowstone_slab_top', 'flowstone', 8, 16), 'novigen:block/flowstone')


def flat_item(name, texture):
    item(name, {"parent": "minecraft:item/generated", "textures": {"layer0": TEXTURES + texture}})


def growths():
    states('cave_fern', {"variants": {"": turned(['novigen:block/cave_fern', 'novigen:block/cave_fern_1'])}})
    shown_item('cave_fern', 'novigen:block/cave_fern', .7, -1)

    variants = {}
    for size, texture, height in (('tall', 'glowcap_tall', 32), ('low', 'glowcap', 16)):
        looks = [growth('glowcap_%s_%d' % (size, i), {"plant": TEXTURES + texture}, cross('#plant', height, angle, 9)) for i, angle in enumerate((45, 22.5))]
        variants['tall=' + ('true' if size == 'tall' else 'false')] = turned(looks)
    states('glowcap', {"variants": variants})
    flat_item('glowcap', 'glowcap')
    states('glowcap_buttons', {"variants": {"": turned([growth('glowcap_buttons' + end, {"plant": TEXTURES + 'glowcap_buttons'}, cross('#plant', 16, angle, 9))
                                                        for end, angle in (('', 45), ('_1', 22.5))])}})
    flat_item('glowcap_buttons', 'glowcap_buttons')

    parts = {'single': (1, 0), 'top_of_two': (2, 0), 'tips_of_two': (2, 1), 'top': (3, 0), 'middle': (3, 1), 'tips': (3, 2)}
    threads, moss = {}, {}
    for part, (length, index) in parts.items():
        threads['part=' + part] = {"model": growth('glowworm_threads_' + part, {"thread": TEXTURES + 'glowworm_threads_%d_%d' % (length, index)},
                                                   cross('#thread', light=12) + [plane('#thread', 16, 16, 0, (16, 0, 0, 16), shift=(0, 3), light=12)])}
        moss['part=' + part] = {"model": growth('beard_moss_' + part, {"plant": TEXTURES + ('beard_moss_tip' if index == length - 1 else 'beard_moss_body')}, cross('#plant'))}
    states('glowworm_threads', {"variants": threads})
    flat_item('glowworm_threads', 'glowworm_threads_1_0')
    states('beard_moss', {"variants": moss})
    flat_item('beard_moss', 'beard_moss_tip')

    states('shelf_fungus', {"variants": {'facing=' + side: [dict({"model": 'novigen:block/shelf_fungus_%d' % i}, **({"y": turn} if turn else {})) for i in range(5)]
                                         for side, turn in (('south', 0), ('west', 90), ('north', 180), ('east', 270))}})
    shown_item('shelf_fungus', 'novigen:block/shelf_fungus_0', .9, 0)


def moss_fringe():
    # the overlays of neighbouring sides cross in the corners: a hair of height between them keeps them from flickering
    for axis, height in (('', .1), ('_side', .16)):
        model('moss_fringe' + axis, {
            "render_type": "minecraft:cutout", "ambientocclusion": False, "textures": {"edge": TEXTURES + 'moss_edge', "particle": TEXTURES + 'moss_edge'},
            "elements": [{"from": [0, height, 0], "to": [16, height, 16], "faces": {"up": {"uv": [0, 0, 16, 16], "texture": "#edge"}}}]})
    states('moss_fringe', {"multipart": [{"when": {side: "true"}, "apply": dict({"model": 'novigen:block/moss_fringe' + ('_side' if turn % 180 else '')},
                                                                              **({"y": turn} if turn else {}))} for turn, side in zip(TURNS, SIDES)]})


def recipes():
    folder = os.path.join(DATA, 'novigen', 'recipes')
    cobbles = dict({rock: 'novigen:%s_cobble' % rock for rock in ROCKS}, stone='minecraft:cobblestone', deepslate='minecraft:cobbled_deepslate')
    for rock, cobble in cobbles.items():
        write(os.path.join(folder, rock + '_cobble_from_loose.json'), {"type": "minecraft:crafting_shaped", "category": "building", "pattern": ["##", "##"],
                                                                       "key": {"#": {"item": 'novigen:%s_loose' % rock}}, "result": {"item": cobble}})
    for rock in ROCKS:
        for source in ('vine', 'moss_block'):
            write(os.path.join(folder, '%s_mossy_cobble_from_%s.json' % (rock, source)), {
                "type": "minecraft:crafting_shapeless", "category": "building", "ingredients": [{"item": 'novigen:%s_cobble' % rock}, {"item": 'minecraft:' + source}],
                "result": {"item": 'novigen:%s_mossy_cobble' % rock}})
    write(os.path.join(folder, 'flowstone_slab.json'), {"type": "minecraft:crafting_shaped", "category": "building", "pattern": ["###"],
                                                        "key": {"#": {"item": "novigen:flowstone"}}, "result": {"item": "novigen:flowstone_slab", "count": 6}})


def loose_loot(name):
    by_count = [{"function": "minecraft:set_count", "count": n, "add": False, "conditions": [
        {"condition": "minecraft:block_state_property", "block": 'novigen:' + name, "properties": {"count": str(n)}}]} for n in (2, 3)]
    write(os.path.join(DATA, 'novigen', 'loot_tables', 'blocks', name + '.json'), {"type": "minecraft:block", "pools": [{"rolls": 1, "entries": [
        {"type": "minecraft:item", "name": 'novigen:' + name, "functions": by_count + [{"function": "minecraft:explosion_decay"}]}]}]})


def main():
    os.makedirs(FOLDER, exist_ok=True)
    for name, picture in rock_cave_textures.draw_all().items():
        picture.save(os.path.join(FOLDER, name + '.png'))
    if len(sys.argv) > 1:
        copy_from_tfc(sys.argv[1])
    rocks()
    flowstones()
    crystals('citrine_crystal', 'small_citrine_crystal', 'citrine_shards', TEXTURES + 'citrine', 'point')
    growths()
    moss_fringe()
    recipes()

    english, german = {'moss_fringe': 'Moss Fringe'}, {'moss_fringe': 'Moossaum'}
    for names in (FLOWSTONES, GROWTHS, CRYSTALS, {'flowstone_slab': ('Flowstone Slab', 'Sinterstufe')}):
        for name, (en, de) in names.items():
            english[name], german[name] = en, de
            drop_self(name, name.endswith('_slab'))
    for rock, de in dict(ROCKS, stone='Stein', deepslate='Tiefenschiefer').items():
        title, name = rock.title(), rock + '_loose'
        english[name], german[name] = 'Loose %s Rocks' % title if rock != 'stone' else 'Loose Stones', 'Lose Steine (%s)' % de if rock != 'stone' else 'Lose Steine'
        loose_loot(name)
        if rock in ROCKS:
            english[rock + '_gravel'], german[rock + '_gravel'] = title + ' Gravel', de + '-Kies'
            english[rock + '_mossy_cobble'], german[rock + '_mossy_cobble'] = 'Mossy %s Cobble' % title, 'Bemooster Bruchstein (%s)' % de
            drop_self(rock + '_gravel')
            drop_self(rock + '_mossy_cobble')
    english['biome'], german['biome'] = 'Vibrant Caverns', 'Vibrant Caverns'
    for code, names in (('en_us', english), ('de_de', german)):
        p = os.path.join(ASSETS, 'lang', code + '.json')
        lang = json.load(open(p))
        lang.update({'biome.novigen.vibrant_caverns' if k == 'biome' else 'block.novigen.' + k: v for k, v in names.items()})
        with open(p, 'w') as f:
            json.dump(lang, f, indent=2, ensure_ascii=False)
            f.write('\n')

    gravels, mossy = (['novigen:%s_%s' % (rock, kind) for rock in ROCKS] for kind in ('gravel', 'mossy_cobble'))
    add_to_tag('blocks/mineable/pickaxe', mossy + ['novigen:' + n for n in list(FLOWSTONES) + ['flowstone_slab'] + list(CRYSTALS)])
    add_to_tag('blocks/mineable/shovel', gravels)
    for kind in ('blocks', 'items'):
        add_to_tag(kind + '/slabs', ['novigen:flowstone_slab'])
        write(os.path.join(DATA, 'forge', 'tags', kind, 'gravel.json'), {"replace": False, "values": gravels})
        write(os.path.join(DATA, 'forge', 'tags', kind, 'cobblestone', 'mossy.json'), {"replace": False, "values": mossy})


if __name__ == '__main__':
    main()
