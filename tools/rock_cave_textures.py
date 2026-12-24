#!/usr/bin/env python3
"""Draws the textures of Novigen's ordinary (rock) caves: flowstone, moss edges, glowcaps, glowworm threads, citrine. Used by tools/gen_rock_cave_assets.py.

Same rules as the ice caves (ice_cave_textures.py, whose brushes are used here): the full blocks look like the game's own, the growths are drawn like TerraFirmaCraft's plants.
The gravels, mossy cobbles, loose stones, fern, beard moss and shelf fungus are TerraFirmaCraft's own pictures; the generator copies those.
"""
import numpy as np

import ice_cave_textures as brush
from ice_cave_textures import _hex, _plant, drawn, lumps, noise, picture, tones

# dark to light
brush.PALETTES.update({
    'flowstone': _hex('a8987c', 'b8a88b', 'c7b89a', 'd4c7aa', 'e6dcc4'),
    'amber': _hex('a07a52', 'ad875d', 'b99469', 'c5a277', 'd8ba93'),
    'moss': _hex('4a5a24', '556729', '617530', '6f8438', '84994a'),
    'citrine': _hex('a8671a', 'c98422', 'e2a437', 'f2c45a', 'fbe08c', 'fff6cf'),
    'thread': _hex('3f7f84', '5fa9a6', '8fd3c6', 'c9f5e4', 'f2fff8'),
})

DRAPED = 64


def draped(palette, seed):
    """stone laid down by running water: soft upright runs, four blocks wide and high"""
    return tones(lumps(DRAPED, 4.2, 5.4, seed, light=.35, own=.45, grain=.25) + .35 * noise(DRAPED, 14, 4, seed + 1), palette, (14, 28, 32, 19, 7))


def banded():
    """flowstone cut across: wavy layers of light and amber stone"""
    out = draped('flowstone', 21)
    dark = draped('amber', 24)
    y = np.mgrid[0:DRAPED, 0:DRAPED][0]
    layer = np.full((DRAPED, DRAPED), -9.)
    for middle, thick in ((4, 1.6), (13, 2.6), (25, 1.2), (33, 3.0), (45, 1.5), (55, 2.4)):
        layer = np.maximum(layer, thick - np.abs((y - middle - 4 * (noise(DRAPED, 5, 2, middle + 3) - .5) + 32) % 64 - 32))
    rough = lumps(DRAPED, 4, 2, 27, own=.8, light=.1, grain=.3)
    inside = layer + .7 * (rough - rough.mean()) / rough.std() > .3
    out[inside] = dark[inside]
    return out


BUTTONS = """
................
................
................
................
................
................
................
................
........GGG.....
.......GHHhG....
.......GGGGG....
..GGG....s......
.GHhG....t......
.GGGG...s..GG...
...s....t.GHHG..
...t....t..s....
""".split()

LOW_CAPS = """
................
................
................
.....GGGG.......
...GGHHHHGG.....
..GHHhHHHHGG....
..GGGGGGGGGG....
...bbbssbbb.....
......st........
......st....GG..
......st..GGHHG.
.GG...st..GHhHGG
GHHG...st.bbbbbb
GGGG...st...st..
.bs....stt.st...
..st..sstt.st...
""".split()

TALL_CAPS = """
................
.......GGG......
.....GGHHHGG....
....GHHhhHHHG...
...GHHhHHHHHHG..
...GGGGGGGGGGG..
....bbbbbsbbbb..
........stb.....
........st......
........st......
.......sst......
.......st.......
.......st.......
.......st...GG..
.......st..GHHG.
.......sst.GGGGG
........st..bst.
..GGG...st...st.
.GHHHG..st..st..
GGHhHGG.st..st..
GGGGGGG.st..st..
.bbstbb.st.st...
...st...stst....
...st..sst.t....
....st.sst......
....st.stt......
.....ststt......
.....stsst......
......sstt......
......sstt......
.....ssttt......
....ssstttt.....
""".split()

CAPS = _plant(G='2f9c7e', H='58cfa6', h='c4fbe0', b='1f6458', s='c9c3a6', t='9b9478')


def cap_rows(rows):
    return drawn(rows, CAPS)


def threads(length, seed):
    """glowworm snares: single hanging threads with bright drops, one to three blocks long"""
    r = np.random.default_rng(seed)
    height, colours = 16 * length, brush.PALETTES['thread']
    rgb, alpha = np.zeros((height, 16, 3), np.uint8), np.zeros((height, 16), bool)
    for x, share in zip((1, 3, 6, 8, 11, 12, 14), r.permutation([.32, .45, .55, .66, .78, .88, .98])):
        tall, drop = int(height * share), int(r.integers(1, 5))
        for y in range(tall):
            bright = y == drop or y == tall - 1
            rgb[y, x], alpha[y, x] = colours[4 if y == tall - 1 else 3 if bright else int(y % 3 == 0)], True
            if y == drop:
                drop += int(r.integers(4, 9))
    return picture(rgb, alpha)


def ragged_moss(seed):
    """the edge moss draws over the rock beside it, solid at the top of the picture, longer teeth than ice has"""
    r = np.random.default_rng(seed)
    teeth = []
    while len(teeth) < 16:
        teeth += [int(r.choice([2, 3, 4, 5, 6, 7]))] * int(r.integers(1, 3))
    y = np.mgrid[0:16, 0:16][0]
    solid = y < np.array(teeth[:16])
    solid |= (y < np.array(teeth[:16]) + 3) & (r.random((16, 16)) < .22)
    return picture(tones(lumps(16, 3.2, 2.6, seed), 'moss', (16, 28, 30, 18, 8)), solid)


def draw_all():
    """texture name to picture"""
    t = {}
    for name, rgb in (('flowstone', draped('flowstone', 21)), ('amber_flowstone', draped('amber', 24)), ('banded_flowstone', banded())):
        n = DRAPED // 16  # the block shown where the position is not known is the most ordinary one, as in ice_cave_textures.spreads
        tiles = rgb.astype(float).reshape(n, 16, n, 16, 3)
        off = np.abs(tiles.mean((1, 3)) - rgb.mean((0, 1))).sum(-1) + np.abs(tiles.std((1, 3)) - rgb.astype(float).std((0, 1))).sum(-1)
        row, column = np.unravel_index(off.argmin(), off.shape)
        rgb = np.roll(rgb, (-16 * row, -16 * column), (0, 1))
        t[name] = picture(rgb)
        t[name + '_particle'] = picture(rgb[:16, :16])
    t.update({'moss_edge': ragged_moss(11), 'glowcap_buttons': cap_rows(BUTTONS), 'glowcap': cap_rows(LOW_CAPS), 'glowcap_tall': cap_rows(TALL_CAPS),
              'citrine': brush.skin('citrine', 33, (14, 22, 24, 20, 13, 7))})
    for length, seed in ((1, 4), (2, 6), (3, 8)):
        whole = threads(length, seed)
        for part in range(length):
            t['glowworm_threads_%d_%d' % (length, part)] = whole.crop((0, 16 * part, 16, 16 * part + 16))
    return t
