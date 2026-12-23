#!/usr/bin/env python3
"""Draws the textures of Novigen's ice caves (blocks, plants, crystals, icicles, torn edges). Used by tools/gen_ice_cave_assets.py.

They follow the game's own block textures: 16 pixels per block, about five close colours, and nothing but small soft patches of one to four pixels, a little wider than
high, with their light side to the top left. No outlines, no drawn cracks or stones, no fine detail. Contrast and patch size were measured on stone, deepslate, tuff,
gravel and packed ice (spread of the brightness 10 to 21 of 255, patches 1.3 to 1.8 pixels wide on average) and the pictures here keep to them.

Pictures of the full blocks are several blocks wide and high and repeat at their edges; the model (SpreadModel) lays them over the walls, so patches cross the block edges
and no tile shows. Everything is drawn here; no picture of the game or of a mod is copied. The drawings depend only on the seeds below, so a run always gives the same files.
"""
import math

import numpy as np
from PIL import Image


def _hex(*colours):
    return np.array([[int(c[i:i + 2], 16) for i in (0, 2, 4)] for c in colours], np.uint8)


# dark to light
PALETTES = {
    'rock': _hex('3b3d49', '494b57', '585a65', '686a74', '7b7d86'),
    'till': _hex('45454d', '55545a', '646267', '757175', '878284', '9b9594'),
    'glacier': _hex('8fb6d0', '9ec3d9', 'acd0e1', 'bcdce9', 'd6eef4'),
    'deep': _hex('2b6289', '336e95', '3b7ba1', '4589ac', '5ea3c0'),
    'scallop': _hex('24597b', '2d6789', '387797', '478aa7', '5fa2b9'),
    'ash': _hex('5a6472', '6e7a88', '8592a0'),
    'lake': _hex('1c4a68', '225473', '295f7e', '326c8a', '5490aa'),
    'rime': _hex('d3e1ec', 'dfeaf2', 'e9f1f6', 'f3f8fa', 'ffffff'),
    'glow': _hex('1b9fbe', '35bcd3', '5bd3e2', '8de8ef', 'c4f8f8', 'f0ffff'),
    'frost': _hex('7f9cb6', '96b1c8', 'aec6d8', 'c8dce7', 'e9f4f7'),
    'hoar': _hex('677d92', '7990a5', '8ea5b8', 'a9bfce'),
    'beard': _hex('566080', '6d7796', '8791ac', 'a5aec4', 'c6cddd'),
}


def tones(values, palette, shares):
    """the values, sorted by height, dealt out to the colours of the palette in these shares"""
    colours = PALETTES[palette][:len(shares)]
    limits = np.quantile(values, np.cumsum(shares)[:-1] / np.sum(shares))
    return colours[np.searchsorted(limits, values)]


def noise(size, across, down, seed):
    """smooth noise 0..1 with this many bumps, repeating at the edges"""
    grid = np.random.default_rng(seed).random((down, across))
    y, x = np.mgrid[0:size, 0:size]
    u, v = x / size * across, y / size * down
    i, j = np.floor(u).astype(int), np.floor(v).astype(int)
    fu, fv = u - i, v - j
    fu, fv = fu * fu * (3 - 2 * fu), fv * fv * (3 - 2 * fv)

    def at(jj, ii):
        return grid[jj % down, ii % across]

    return (at(j, i) * (1 - fu) + at(j, i + 1) * fu) * (1 - fv) + (at(j + 1, i) * (1 - fu) + at(j + 1, i + 1) * fu) * fv


def lumps(size, wide, high, seed, lean=0., light=.5, own=.5, dome=.5, grain=.35):
    """
    The ground of every block texture: little lumps side by side, about this wide and high (pixels), repeating at the edges. Each has its own brightness (own), is a little
    brighter in its middle (dome) and at its top left (light), and single pixels stray (grain). lean turns their long side (radians, up to the right).
    """
    r = np.random.default_rng(seed)
    across, down = round(size / wide), round(size / high)
    if lean:
        across = down = round(size / math.sqrt(wide * high))
    cx = ((np.arange(across)[None, :] + .5 + (np.arange(down)[:, None] % 2) * .5 + (r.random((down, across)) - .5) * .9) * size / across).ravel()
    cy = ((np.arange(down)[:, None] + .5 + (r.random((down, across)) - .5) * .9) * size / down).ravel()
    y, x = np.mgrid[0:size, 0:size] + .5
    dx = (x[None] - cx[:, None, None] + size / 2) % size - size / 2
    dy = (y[None] - cy[:, None, None] + size / 2) % size - size / 2
    along, over = dx * math.cos(lean) - dy * math.sin(lean), dx * math.sin(lean) + dy * math.cos(lean)
    far = np.hypot(along / wide, over / high) + (r.random((across * down, 1, 1)) - .5) * .25
    nearest = far.argmin(0)

    def of(values):
        return np.take_along_axis(values, nearest[None], 0)[0]

    return own * r.random(across * down)[nearest] - dome * of(far) - light * (of(dx) / wide + of(dy) / high) / 2 + grain * (r.random((size, size)) - .5)


def picture(rgb, alpha=None):
    rgb = np.asarray(rgb, np.uint8)
    if alpha is not None:
        rgb = np.dstack([rgb, np.where(alpha, 255, 0).astype(np.uint8) if alpha.dtype == bool else alpha.astype(np.uint8)])
    return Image.fromarray(rgb)


# ---------------------------------------------------------------- stones

ROCK = 128


def frostrock():
    """dark cold rock, a cousin of deepslate, eight blocks wide and high. Returns heights: the frosted rock is the same rock"""
    return lumps(ROCK, 5.2, 3.4, 5) + .12 * noise(ROCK, 10, 10, 6)


def rock_colours(values):
    return tones(values, 'rock', (14, 26, 30, 21, 9))


def rimed_frostrock(values):
    """the same rock with frost grown over it, like moss on cobblestone"""
    out = rock_colours(values)
    frost = lumps(ROCK, 4.6, 3.6, 77, own=1., dome=.4, light=.1, grain=.3) + .6 * noise(ROCK, 16, 16, 78)
    cover = frost > np.quantile(frost, .62)
    out[cover] = tones(lumps(ROCK, 3.6, 2.8, 79), 'hoar', (26, 38, 26, 10))[cover]
    return out


def glacial_till():
    """gravel of the glacier: small stones, a few cold ones between, four blocks wide and high"""
    small = lumps(64, 2.6, 2.1, 61, grain=.45)
    out = tones(small, 'till', (10, 23, 30, 21, 12, 4))
    cold = lumps(64, 2.4, 2.0, 62, own=1., grain=.2)
    out[cold > np.quantile(cold, .95)] = PALETTES['frost'][0]
    return out


# ---------------------------------------------------------------- ice

UPHILL = .75


def ice(palette, seed):
    """short soft streaks that lean to the right, a few bright pixels, four blocks wide and high"""
    return tones(lumps(64, 7.5, 2.8, seed, UPHILL, light=.35, grain=.28) + .15 * noise(64, 9, 9, seed + 1), palette, (19, 33, 29, 15, 4))


def scalloped_ice():
    """round dents one beside the other"""
    return tones(lumps(64, 4.6, 3.8, 71, dome=.8, light=.8, own=.25, grain=.25), 'scallop', (14, 26, 31, 20, 9))


def ash_ice():
    """glacier ice with soft grey layers of volcanic ash, four blocks wide and high"""
    out = ice('glacier', 5)
    y, x = np.mgrid[0:64, 0:64]
    dash = lumps(64, 4.5, 1.5, 31, own=.8, light=.2, grain=.3)
    dash = (dash - dash.mean()) / dash.std()
    layer = np.full((64, 64), -9.)
    for middle, thick in ((5, 2.2), (18, 1.0), (30, 2.8), (43, 1.1), (54, 1.8)):
        d = np.abs((y - middle - 3 * (noise(64, 6, 2, middle) - .5) + 32) % 64 - 32)
        layer = np.maximum(layer, thick - d)
    inside = layer + dash * .8 > .2
    out[inside] = tones(dash, 'ash', (28, 42, 30))[inside]
    return out


def lake_ice():
    """dark clear ice, calmer than the other ices"""
    return tones(lumps(64, 8, 3.4, 18, UPHILL, light=.3, own=.4, grain=.22) + .3 * noise(64, 9, 9, 19), 'lake', (22, 35, 28, 12, 3))


def rime():
    """packed snow"""
    return tones(lumps(64, 4.2, 3, 7, light=.4), 'rime', (11, 27, 34, 20, 8))


def glow_ice():
    """bright ice, two blocks wide and high"""
    return tones(lumps(32, 3.8, 3.4, 52, dome=.8), 'glow', (12, 24, 28, 22, 11, 3))


def torn_edge(palette, seed):
    """the edge ice draws over the block beside it: solid at the top of the picture, torn teeth towards the bottom"""
    r = np.random.default_rng(seed)
    teeth = []
    while len(teeth) < 16:
        teeth += [int(r.choice([1, 2, 2, 3, 4, 5]))] * int(r.integers(1, 3))
    y = np.mgrid[0:16, 0:16][0]
    return picture(tones(lumps(16, 4, 2.7, seed), palette, (15, 30, 30, 20, 5)), y < np.array(teeth[:16]))


# ---------------------------------------------------------------- growths
# The shapes are the tall feathers, bells and beards of a fantasy ice cave; the drawing follows TerraFirmaCraft's plants: real stems and separate leaves with air
# between them, two or three plain tones for each part, the stem in another colour than the leaves, frost only on the tips.

def _plant(**colours):
    return {k: _hex(v)[0] for k, v in colours.items()}


FROSTED = _plant(a='3c5a66', b='577985', c='5c8690', d='82aab0', e='b4d2d6', f='e6f4f5')
ROSE = _plant(a='7a3f5e', b='a05c7e', c='94708f', d='b992ad', e='d9bccd', f='f3e6ec')
TWIG = _plant(a='33272a', b='4d3b3b', c='6a5450', e='bcd3db', f='e8f3f6')
BELLS = _plant(s='2f7480', t='245a68', l='3f8f8f', m='2b6e74', G='5fd6e2', H='a6f1f4', h='eeffff')


def drawn(rows, colours):
    """a picture from text, one letter per pixel, dots are empty"""
    rgb, alpha = np.zeros((len(rows), 16, 3), np.uint8), np.zeros((len(rows), 16), bool)
    for y, row in enumerate(rows):
        assert len(row) == 16, (y, row)
        for x, c in enumerate(row):
            if c != '.':
                rgb[y, x], alpha[y, x] = colours[c], True
    return picture(rgb, alpha)


SPROUT = """
................
.....sss........
....s...s.......
....s..GGG...ss.
.ss.s..GHH..s..s
s..ss...h...s.GG
GG..t.......s.HH
HH..t..ss...t..h
h.l.t.s..s..t...
..l.t.s.GGG.t...
.ll.t.t.GHH.t.l.
.lm.tt...h.tt.ll
..ll.t.t...t.ml.
..mllt.t.ttlll..
...mlltttttlm...
.....mttttmm....
""".split()

FEATHER = """
................
................
................
................
.......f....e...
..e....e....d...
..de...d...ed...
...d...d...d..f.
.f.dc.cd..cd..e.
.e..d.cd..d..ed.
..d.dc.c.cd..d..
..cd.d.cbd..cd..
...c.cbcbd.dc...
...ccdcbacdc....
....bccbabc.....
......bbaa......
""".split()

SHRUB = """
................
.......f....e...
..e....c....c...
..c..e.c.e..c...
..b..c.b.c.cb.f.
f.b..b.cb..b..c.
c.cb.b.b..cb.cb.
b..b.bcb.cb..b..
cb.cbbb..b.ccb..
.bb.bab.cb.b....
..bbbab.abb..ec.
.e..abbab..ccb..
.cc..abba.bb....
...bbbaabbb.....
.....aaab.......
......aab.......
""".split()


def plume(colours, height, seed):
    """a tall frosted feather: one stem, slim at the foot and widest in the middle, with leaflets that rise steeply and end in frost"""
    r = np.random.default_rng(seed)
    rgb, alpha = np.zeros((height, 16, 3), np.uint8), np.zeros((height, 16), bool)

    def put(x, y, c):
        if 0 <= x < 16 and 0 <= y < height:
            rgb[y, x], alpha[y, x] = colours[c], True

    widest = 6.2 if height > 16 else 5
    for k, y in enumerate(range(height - 2, 4, -3)):
        t = (height - 2 - y) / (height - 4)
        reach = max(2, round(widest * min(1, .5 + t * 1.7) * min(1, (1 - t) * 1.9)))
        for side in (-1, 1):
            foot, length = y - (side > 0) - int(r.random() < .3), max(2, reach - int(r.random() < .35))
            for d in range(1, length + 1):
                row = foot - d + (d > 3)
                put(7 + side * d, row, 'c' if d < length / 2 else 'd')
                if 1 < d < length or (d == length and length < 3):
                    put(7 + side * d, row - 1, 'd' if d < length - 1 else 'e')
            put(7 + side * length, foot - length + (length > 3) - 1, 'f' if r.random() < .4 else 'e')
    for y in range(2, height):
        put(7, y, 'a' if y > height * .75 or y % 4 == 3 else 'b')
        if y > height * .8:
            put(8, y, 'a')
    put(7, 0, 'f')
    put(7, 1, 'e')
    put(7, 2, 'e')
    return picture(rgb, alpha)


def icicles(length, seed):
    """broad cones that end in a thin tip, light on the left and dark on the right like pointed dripstone, one to three blocks long"""
    r = np.random.default_rng(seed)
    height, colours = 16 * length, PALETTES['frost']
    rgb, alpha = np.zeros((height, 16, 3), np.uint8), np.zeros((height, 16), bool)
    cones = [(1, 3, .55), (5, 4, .97), (10, 3, .70), (14, 2, .40)]
    if seed % 2:
        cones = [(15 - x - w + 1, w, t) for x, w, t in cones]
    for x, wide, share in cones:
        tall = max(4, int(height * share))
        cuts = sorted(r.uniform(.25, .85, wide - 1))
        for y in range(tall):
            w = wide - sum(y > tall * c for c in cuts)
            left = x + (wide - w) // 2
            for d in range(w):
                tone = 2 if w == 1 else 3 if d == 0 else 1 if d == w - 1 else 2
                if (y * 7 + x) % 11 < 2 and d == 1:
                    tone += 1
                if 0 <= left + d < 16:
                    rgb[y, left + d], alpha[y, left + d] = colours[min(4, tone + (y >= tall - 2))], True
    for x in range(16):
        for y in range(1 + (x * 5 % 7 < 4)):
            rgb[y, x], alpha[y, x] = colours[3 - y], True
    return picture(rgb, alpha)


def frostbeard(length, seed):
    """a hanging beard like Spanish moss: loose threads in a few tones, one to three blocks long"""
    r = np.random.default_rng(seed)
    height, colours = 16 * length, PALETTES['beard']
    rgb, alpha = np.zeros((height, 16, 3), np.uint8), np.zeros((height, 16), bool)
    for x0, share in ((0, .62), (3, .96), (7, .48), (10, .82), (13, .58)):
        for x in range(x0, min(16, x0 + 3)):
            tall = int(height * share) - int(r.integers(0, 3)) - 2 * (x != x0 + 1)
            tone = int(r.integers(1, 4))
            for y in range(tall):
                if y % 3 == 0 and r.random() < .6:
                    tone = int(r.integers(1, 4))
                if r.random() > .10 + .22 * y / tall or y < 2:
                    rgb[y, x], alpha[y, x] = colours[min(4, tone + (y >= tall - 1))], True
    return picture(rgb, alpha)


def skin(palette, seed, shares):
    """the skin of the crystal boxes, 16 x 32: upright patches, bright at the broken top and darker towards the root"""
    y = np.mgrid[0:32, 0:16][0]
    return picture(tones(lumps(32, 2.6, 5.5, seed, light=.2, grain=.2)[:, :16] - y / 32 * 1.3 + (y == 0) * .6, palette, shares))


def spreads():
    """
    The pictures of the full blocks, several blocks wide and high. The block in the top left corner stands for the whole picture where the position is not known
    (items, far terrain), so each picture is moved until its most ordinary block is there. The two frostrocks move together: their patches have to meet.
    """
    rock = frostrock()
    out = {}
    for group in ({'rimed_frostrock': rimed_frostrock(rock), 'frostrock': rock_colours(rock)}, {'glacial_till': glacial_till()}, {'glacier_ice': ice('glacier', 5)},
                  {'deep_ice': ice('deep', 41)}, {'scalloped_ice': scalloped_ice()}, {'ash_banded_ice': ash_ice()}, {'lake_ice': lake_ice()}, {'rime': rime()},
                  {'glow_ice': glow_ice()}):
        first = next(iter(group.values())).astype(float)
        n = len(first) // 16
        tiles = first.reshape(n, 16, n, 16, 3)
        off = np.abs(tiles.mean((1, 3)) - first.mean((0, 1))).sum(-1) + np.abs(tiles.std((1, 3)) - first.std((0, 1))).sum(-1)
        row, column = np.unravel_index(off.argmin(), off.shape)
        for name, rgb in group.items():
            out[name] = np.roll(rgb, (-16 * row, -16 * column), (0, 1))
    return out


def draw_all():
    """texture name to picture"""
    t = {}
    for name, rgb in spreads().items():
        t[name] = picture(rgb, np.full(rgb.shape[:2], 225, np.uint8) if name == 'lake_ice' else None)
        t[name + '_particle'] = picture(rgb[:16, :16])
    t.update({
        'edge_glacier': torn_edge('glacier', 5), 'edge_rime': torn_edge('rime', 6),
        'glow_sprout': drawn(SPROUT, BELLS), 'frost_feather': drawn(FEATHER, FROSTED), 'frozen_shrub': drawn(SHRUB, TWIG),
        'glow_crystal': skin('glow', 30, (14, 20, 22, 20, 16, 8)), 'ice_stump': skin('glacier', 40, (16, 26, 28, 20, 10)),
    })
    # icicles and frostbeards hang 1, 2 or 3 blocks down: one picture per length, cut into blocks
    for length, seed in ((1, 2), (2, 9), (3, 13)):
        for name, whole in (('icicle_curtain', icicles(length, seed)), ('frostbeard', frostbeard(length, seed))):
            for part in range(length):
                t['%s_%d_%d' % (name, length, part)] = whole.crop((0, 16 * part, 16, 16 * part + 16))
    for name, colours in (('frost_plume', FROSTED), ('rose_plume', ROSE)):
        t[name + '_tall'] = plume(colours, 32, 3)
        t[name] = plume(colours, 16, 5)
    return t
