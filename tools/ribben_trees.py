#!/usr/bin/env python3
"""The trees of the Acidic Plain as Dynamic Trees: two species of one wood, Ribbenwood (red, flat crowns) and Emberwood (orange, round and lower). Used by tools/gen_ribben_assets.py.

Writes the tree data (trees/novigen: family, leaves, species, soils and the shapes the world grows), blockstates, models, seed pictures, loot tables and tags. Nothing of it is read
without Dynamic Trees; the tags name the blocks as optional.

A shape ("JoCode") is the way through a tree, two steps of three bits in one letter: 0 down, 1 up, 2 north, 3 south, 4 west, 5 east, 6 begins a side branch, 7 ends it. The file has one
shape per line behind the reach it is made for; which one stands where, and turned to which side, is rolled from the seed of the world.
"""
import json
import os
import random

import numpy as np

from gen_ice_cave_assets import ASSETS, DATA, item, model, states, write
from ribben_textures import base, picture

TREES = os.path.join(DATA, '..', 'trees', 'novigen')
TEXTURES = 'novigen:block/ribben/'
LETTERS = 'ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/'
UP, SIDES = 1, (2, 3, 4, 5)
STEP = {1: (0, 1, 0), 2: (0, 0, -1), 3: (0, 0, 1), 4: (-1, 0, 0), 5: (1, 0, 0)}
BACK = {2: 3, 3: 2, 4: 5, 5: 4}
FORK, END = 6, 7

SPECIES = {
    # reaches: blocks a branch may go sideways; trunk: blocks to the first branch; limbs: main branches; gap: blocks between the ends of two branches of the same height
    'ribbenwood': dict(leaves='ribben_leaves', seeds='leaf', names=('Ribbenwood', 'Ribbenholz'), reaches=(3, 4, 5), trunk=(2, 4), limbs=(2, 4), climb=(1, 2), gap=3,
                       kit={"cell_kit": "dynamictrees:acacia", "smother": 2}, growth=dict(tapering=.2, signal_energy=8., up_probability=0, lowest_branch_height=3, growth_rate=.7)),
    'emberwood': dict(leaves='ember_leaves', seeds='ember', names=('Emberwood', 'Glutholz'), reaches=(2, 3), trunk=(2, 3), limbs=(1, 3), climb=(1, 2), gap=2,
                      kit={"smother": 3}, growth=dict(tapering=.25, signal_energy=6., up_probability=1, lowest_branch_height=2, growth_rate=.8)),
}
SHAPES = 16
SOILS = {'ribben_turf': ('Rooty Ribben Turf', 'Durchwurzelter Ribbenrasen'), 'acidic_soil': ('Rooty Acidic Soil', 'Durchwurzelte Saure Erde'),
         'ribben_moss_block': ('Rooty Ribben Moss', 'Durchwurzeltes Ribbenmoos')}


# ---------------------------------------------------------------- shapes

class Shape:
    """branches on a grid: every block hangs on one other, and touches no further one (Dynamic Trees gives up on a tree whose branches meet again)"""

    def __init__(self):
        self.next = {(0, 0, 0): []}

    def grow(self, at, way):
        to = tuple(a + b for a, b in zip(at, STEP[way]))
        touching = [p for p in self.next if sum(abs(a - b) for a, b in zip(p, to)) == 1]
        if to in self.next or touching != [at] or to[1] < 1:
            return None
        self.next[to] = []
        self.next[at].append((way, to))
        return to

    def ends(self):
        return [p for p, further in self.next.items() if not further]

    def steps(self, at=(0, 0, 0)):
        out, further = [], self.next[at]
        for i, (way, to) in enumerate(further):
            inner = [way] + self.steps(to)
            out += inner if i == len(further) - 1 else [FORK] + inner + [END]
        return out

    def code(self):
        steps = self.steps()
        if len(steps) % 2:
            steps.append(END)
        return ''.join(LETTERS[a * 8 + b] for a, b in zip(steps[::2], steps[1::2]))


def shape(r, reach, trunk, limbs, climb, gap, **_):
    """A trunk that bends once, and branches that leave it to different sides, climb a little and end with a crown of their own. None when the branches got into each other's way."""
    s, at, stem = Shape(), (0, 0, 0), []

    def go(at, *ways):
        for way in ways:
            at = at and s.grow(at, way)
        return at
    height, bend = r.randint(*trunk) + (reach > 3), r.choice(SIDES)
    knee = r.randint(2, height)  # above the ground, so the root stays under the trunk
    for k in range(1, height + 1):
        at = go(at, UP)
        if k == knee:
            at = go(at, bend, UP)
        if not at:
            return None
        stem.append(at)
    ways = r.sample(SIDES, len(SIDES))
    for i in range(r.randint(*limbs)):
        way, start = ways[i], stem[-1 - (i > 1 and len(stem) > 2)]
        if i == 0:
            way = BACK[bend]  # one always leans against the bend, so the crown stays over the root
        elif way == BACK[bend]:
            way = ways[0]
        out = r.randint(1, max(1, reach - 1))
        limb = go(start, way)
        for k in range(1, out):
            limb = go(limb, *([UP] if k == 1 else []), way)
        if not go(limb, *[UP] * r.randint(*climb)):
            return None
    if r.random() < .7 and not go(stem[-1], UP, UP):  # the trunk goes on above its last branch
        return None
    ends = s.ends()
    if any(max(abs(x), abs(z)) > reach for x, _, z in s.next) or len(ends) < min(2, reach - 1) or max(max(abs(x), abs(z)) for x, _, z in s.next) < reach - 1:
        return None
    for i, a in enumerate(ends):
        for b in ends[:i]:
            if abs(a[1] - b[1]) < 2 and max(abs(a[0] - b[0]), abs(a[2] - b[2])) < gap:
                return None
    return s


def shapes(name):
    """'reach:code' lines, the same ones every time"""
    r, out = random.Random('novigen ' + name), []
    for reach in SPECIES[name]['reaches']:
        found = {}
        for _ in range(100000):
            if len(found) == SHAPES:
                break
            s = shape(r, reach, **SPECIES[name])
            if s:
                found.setdefault(s.code(), s)
        assert len(found) == SHAPES, 'only %d shapes of reach %d for %s' % (len(found), reach, name)
        out += ['%d:%s' % (reach, code) for code in found]
    return out


# ---------------------------------------------------------------- pictures

def seed(palette):
    """a flat seed with one papery wing, as maples have"""
    shades, wood = base.PALETTES[palette], base.PALETTES['bark']
    rows = ('................', '................', '..........343...', '........3432332.', '.......343232321', '......343232321.', '.....3432332321.', '.....343232321..', '....343232321...',
            '...3432332321...', '..cc343232321...', '.cbbc3232.21....', '.cbabc21........', '.cbbac..........', '..ccc...........', '................')
    rgb, alpha = np.zeros((16, 16, 3), np.uint8), np.zeros((16, 16), bool)
    for y, row in enumerate(rows):
        for x, c in enumerate(row):
            if c != '.':
                rgb[y, x], alpha[y, x] = shades[int(c)] if c.isdigit() else wood['cba'.index(c)], True
    return picture(rgb, alpha)


# ---------------------------------------------------------------- files

def optional(path, ids):
    """adds blocks or items that only exist with Dynamic Trees to a tag"""
    path = os.path.join(DATA, *path.split('/')) + '.json'
    tag = json.load(open(path)) if os.path.exists(path) else {"replace": False, "values": []}
    tag['values'] += [v for v in ({"id": 'novigen:' + i, "required": False} for i in ids) if v not in tag['values']]
    write(path, tag)


def table(path, *pools):
    write(os.path.join(DATA, 'novigen', 'loot_tables', path + '.json'), {"type": "minecraft:block", "pools": [
        dict({"rolls": 1, "entries": entries}, **({"conditions": conditions} if conditions else {})) for entries, *conditions in pools]})


def loot(name, leaves):
    rot = {"function": "minecraft:explosion_decay"}
    whole = {"condition": "minecraft:any_of", "terms": [{"condition": "forge:can_tool_perform_action", "action": "shears_dig"}, {
        "condition": "minecraft:match_tool", "predicate": {"enchantments": [{"enchantment": "minecraft:silk_touch", "levels": {"min": 1}}]}}]}

    def lucky(*chances):
        return {"condition": "minecraft:table_bonus", "enchantment": "minecraft:fortune", "chances": list(chances)}
    seeds = {"type": "dynamictrees:seed_item", "conditions": [{"condition": "minecraft:survives_explosion"}, lucky(.03, .05, .07, .09), {"condition": "dynamictrees:seasonal_seed_drop_chance"}]}
    sticks = {"type": "minecraft:item", "name": "minecraft:stick", "conditions": [lucky(.02, .0222, .025, .0333, .1)], "functions": [rot]}
    table('blocks/%s_leaves' % name, ([{"type": "minecraft:alternatives", "children": [{"type": "minecraft:item", "name": 'novigen:' + leaves, "conditions": [whole]}, seeds]}],),
          ([sticks], {"condition": "minecraft:inverted", "term": whole}))
    table('trees/leaves/' + name, ([seeds],), ([sticks],))
    table('trees/voluntary/' + name, ([{"type": "minecraft:item", "name": 'novigen:%s_seed' % name, "conditions": [{"condition": "dynamictrees:voluntary_seed_drop_chance", "rarity": 1.}]}],))


def write_all():
    """Writes everything and returns the names: language key to (English, German)."""
    names = {}
    log = {"bark": TEXTURES + 'ribbenwood_log', "rings": TEXTURES + 'ribbenwood_log_top'}
    write(os.path.join(TREES, 'families', 'ribbenwood.json'), {
        "common_leaves": "novigen:ribbenwood", "common_species": "novigen:ribbenwood", "primitive_log": "novigen:ribbenwood_log", "generate_stripped_branch": False,
        "max_branch_radius": 8})
    states('ribbenwood_branch', {"variants": {"": {"model": model('ribbenwood_branch', {"loader": "dynamictrees:branch", "textures": log})}}})
    item('ribbenwood_branch', {"parent": "dynamictrees:item/branch", "textures": log})
    names['block.novigen.ribbenwood_branch'] = ('Ribbenwood Tree', 'Ribbenholzbaum')
    decay = {"function": "minecraft:explosion_decay"}
    table('trees/branches/ribbenwood', *[([{"type": "minecraft:item", "name": what, "functions": [{"function": 'dynamictrees:multiply_%s_count' % kind}, decay]}],)
                                         for what, kind in (('novigen:ribbenwood_log', 'logs'), ('minecraft:stick', 'sticks'))])
    folder = os.path.join(ASSETS, 'textures', 'item')
    os.makedirs(os.path.join(TREES, 'jo_codes'), exist_ok=True)
    for name, s in SPECIES.items():
        write(os.path.join(TREES, 'leaves_properties', name + '.json'), dict({"primitive_leaves": 'novigen:' + s['leaves']}, **s['kit']))
        write(os.path.join(TREES, 'species', name + '.json'), dict({"family": "novigen:ribbenwood", "leaves_properties": 'novigen:' + name, "generate_seed": True, "generate_sapling": True},
                                                                  **s['growth'], perfect_biomes={"name": "novigen:acidic_plain"}))
        with open(os.path.join(TREES, 'jo_codes', name + '.txt'), 'w') as f:
            f.write('\n'.join(shapes(name)) + '\n')
        states(name + '_leaves', {"variants": {"": {"model": 'novigen:block/' + s['leaves']}}})
        states(name + '_sapling', {"variants": {"": {"model": model('saplings/' + name, {
            "parent": "dynamictrees:block/smartmodel/sapling", "render_type": "minecraft:cutout_mipped", "textures": {"leaves": TEXTURES + s['leaves'], "log": log['bark']}})}}})
        item(name + '_seed', {"parent": "dynamictrees:item/standard_seed", "textures": {"layer0": 'novigen:item/%s_seed' % name}})
        seed(s['seeds']).save(os.path.join(folder, name + '_seed.png'))
        loot(name, s['leaves'])
        english, german = s['names']
        names['species.novigen.' + name] = (english, german)
        names['item.novigen.%s_seed' % name] = (english + ' Seed', german + 'samen')
        names['block.novigen.%s_leaves' % name] = (english + ' Leaves', german + 'laub')
        names['block.novigen.%s_sapling' % name] = (english + ' Sapling', german + 'setzling')
    for soil, called in SOILS.items():
        write(os.path.join(TREES, 'soil_properties', soil + '.json'), {"primitive_soil": 'novigen:' + soil, "acceptable_soils": ["dirt_like"]})
        states('rooty_' + soil, {"multipart": [{"apply": {"model": 'novigen:block/' + soil}}, {"apply": {"model": "dynamictrees:block/roots"}}]})
        names['block.novigen.rooty_' + soil] = called

    optional('dynamictrees/tags/blocks/branches_that_burn', ['ribbenwood_branch'])
    optional('dynamictrees/tags/items/branches_that_burn', ['ribbenwood_branch'])
    optional('dynamictrees/tags/blocks/leaves', [n + '_leaves' for n in SPECIES])
    optional('dynamictrees/tags/blocks/saplings', [n + '_sapling' for n in SPECIES])
    optional('dynamictrees/tags/items/seeds', [n + '_seed' for n in SPECIES])
    optional('dynamictrees/tags/blocks/rooty_soil', ['rooty_' + s for s in SOILS])
    optional('minecraft/tags/blocks/mineable/axe', ['ribbenwood_branch'])
    optional('minecraft/tags/blocks/mineable/hoe', [n + '_leaves' for n in SPECIES])
    optional('minecraft/tags/blocks/mineable/shovel', ['rooty_' + s for s in SOILS])
    return names


if __name__ == '__main__':
    for name in SPECIES:
        for line in shapes(name):
            print(name, line)
