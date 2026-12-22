#!/usr/bin/env python3
"""Draws the textures of Novigen's ice caves (blocks, plants, crystals, icicles, torn edges). Used by tools/gen_ice_cave_assets.py.

Standard Minecraft pixel art: 16 pixels per block, five to seven plain colours per picture, hard pixels, light from the top left. Pictures of the full blocks are
several blocks wide and high and repeat at their edges; the model (SpreadModel) lays them over the walls, so the pattern runs on from block to block.
Everything is drawn here; no picture of the game or of a mod is used. The drawings depend only on the seeds below, so a run always gives the same files.
"""
import numpy as np
from PIL import Image


def _hex(*colours):
    return np.array([[int(c[i:i + 2], 16) for i in (0, 2, 4)] for c in colours], np.uint8)


# dark to light
PALETTES = {
    'glacier': _hex('86adc4', '98bdd0', 'a9cbda', 'bbd8e3', 'cfe6ec', 'e8f6f7'),
    'deep': _hex('1d4f73', '265f83', '2f7094', '3b83a5', '4c98b6', '74b9cd'),
    'scallop': _hex('18425f', '205473', '2a6888', '387f9d', '55a0b7', '8ccbd6'),
    'ash': _hex('252a36', '343b49', '4c5666'),
    'lake': _hex('12344c', '17405a', '1d4c69', '2a627f', '4f8ba3', '9accd6'),
    'rime': _hex('b9cede', 'c9dae7', 'd8e6ee', 'e5eff4', 'f2f8fa', 'ffffff'),
    'rock': _hex('33323d', '45444f', '585763', '6b6a76', '807f8a', '9a99a2'),
    'till': _hex('35343d', '49474e', '5e5b60', '746f71', '8c8786', 'a9a39f'),
    'glow': _hex('1184a8', '1ba9c8', '37cbe0', '76e6f0', 'b8f8f8', 'f2ffff'),
    'frost': _hex('6f93b5', '8fb2cd', 'b0cee0', 'd2e6ef', 'f4fbfc'),
    'pink': _hex('6a4767', '8b6085', 'b083a4', 'd0aac3', 'ecd3e0'),
    'beard': _hex('4c5474', '636c8d', '8089a8', 'a3abc4', 'ccd3e3'),
    'bark': _hex('2a222c', '3f343d', '594a50', '78666a'),
}


def paint(values, palette):
    """0..1 to the nearest colour of the palette"""
    colours = PALETTES[palette]
    return colours[np.clip(np.round(values * (len(colours) - 1)), 0, len(colours) - 1).astype(int)]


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


def strokes(size, across, down, seed):
    """noise drawn out along the diagonal from bottom left to top right, like the streaks in the game's ice"""
    n = noise(size, across, down, seed)
    y, x = np.mgrid[0:size, 0:size]
    return n[y, (x + y) % size]


def picture(rgb, alpha=None):
    rgb = np.asarray(rgb, np.uint8)
    if alpha is not None:
        rgb = np.dstack([rgb, np.where(alpha, 255, 0).astype(np.uint8) if alpha.dtype == bool else alpha.astype(np.uint8)])
    return Image.fromarray(rgb)


# ---------------------------------------------------------------- stones

def stones(size, spacing, seed, jitter=.42, sizes=.5, sx=1.):
    """
    A repeating wall of angular stones with straight edges (a power diagram, so small stones sit between big ones). For every pixel: the stone, the distance to its edge
    in pixels, how much that edge faces the light from the top left (-1..1), and the offset to the stone's middle.
    """
    r = np.random.default_rng(seed)
    m = max(2, round(size / spacing))
    cell = size / m
    px = ((np.arange(m)[None, :] + .5 + (r.random((m, m)) * 2 - 1) * jitter + .5 * (np.arange(m)[:, None] % 2)) * cell).ravel() % size
    py = ((np.arange(m)[:, None] + .5 + (r.random((m, m)) * 2 - 1) * jitter) * cell).ravel() % size
    weight = (r.random(m * m) * sizes * cell) ** 2
    y, x = np.mgrid[0:size, 0:size] + .5
    dx = (x[None] - px[:, None, None] + size / 2) % size - size / 2
    dy = (y[None] - py[:, None, None] + size / 2) % size - size / 2
    power = (dx / sx) ** 2 + dy ** 2 - weight[:, None, None]
    order = np.argpartition(power, 1, 0)[:2]
    near = np.take_along_axis(power, order, 0)
    order = np.where(near[:1] <= near[1:], order, order[::-1])

    def take(values, k):
        return np.take_along_axis(values, order[k:k + 1], 0)[0]

    ax, ay = take(dx, 0) - take(dx, 1), take(dy, 0) - take(dy, 1)
    edge = (take(power, 1) - take(power, 0)) / (2 * np.hypot(ax / sx, ay) + 1e-6)
    facing = -(ax * .55 + ay * .83) / (np.hypot(ax, ay) + 1e-6)
    return order[0], edge, facing, take(dx, 0), take(dy, 0)


ROCK = 128


def frostrock():
    """
    Broken rock, eight blocks wide and high: big slabs, each of angular stones. Second result: where frost gathers. The rock with and without frost has the same
    stones, so one runs into the other.
    """
    slab, slab_edge, _, _, _ = stones(ROCK, 26, 5, .42, .55, 1.3)
    stone, edge, face, dx, dy = stones(ROCK, 7.6, 12, .46, .75, 1.35)
    r = np.random.default_rng(13)
    v = .46 + (r.random(slab.max() + 1)[slab] - .5) * .16 + (r.random(stone.max() + 1)[stone] - .5) * .26 - (dx * .5 + dy) * .022
    v += (noise(ROCK, 32, 64, 21) - .5) * .16
    lit = (edge < 1.5) & (face > .25)
    v = np.where(lit, v + .20, v)
    crack = (edge < .55) & (face < .2)
    v = np.where(crack, v - .30, v)
    v = np.where(slab_edge < .6, .04, v)
    return v, (crack | (slab_edge < .8)), lit


def rimed_frostrock(values, cracks, tops):
    """the same rock with frost in its cracks and on its upper edges, in patches"""
    out = paint(values, 'rock')
    cover = noise(ROCK, 9, 9, 77) * .6 + noise(ROCK, 40, 40, 78) * .4
    out[tops & (cover > .52)] = PALETTES['frost'][1]
    out[cracks & (cover > .47)] = PALETTES['frost'][0]
    out[cracks & (cover > .60)] = PALETTES['frost'][2]
    return out


def glacial_till():
    """pebbles in dark grit, four blocks wide and high"""
    pebble, edge, face, dx, dy = stones(64, 4.3, 61, .48, .95, 1.2)
    v = .50 + (np.random.default_rng(62).random(pebble.max() + 1)[pebble] - .5) * .55
    v = np.where((edge < 1.4) & (face > .3), v + .17, np.where((edge < 1.2) & (face < -.3), v - .17, v))
    v = np.where(edge < .45, .05 + .2 * (noise(64, 32, 32, 65) > .5), v)
    out = paint(v, 'till')
    out[(edge < .45) & (noise(64, 9, 9, 3) > .66)] = PALETTES['frost'][0]
    return out


# ---------------------------------------------------------------- ice

def ice(palette, seed, base=.42, streak=.34):
    """streaked ice, four blocks wide and high, a few bright glints"""
    v = base + (strokes(64, 16, 6, seed) - .5) * streak + (strokes(64, 32, 13, seed + 1) - .5) * streak * .9 + (noise(64, 5, 5, seed + 2) - .5) * .28
    glint = (strokes(64, 32, 11, seed + 3) > .84) & (noise(64, 7, 7, seed + 4) > .45)
    return paint(np.where(glint, np.maximum(v + .35, .82), v), palette)


def scalloped_ice():
    """cups melted by wind and water: a bright rim below, shadow above. Four blocks wide and high"""
    cup, edge, face, dx, dy = stones(64, 7.2, 71, .28, .35, 1.55)
    v = .44 + dy * .035 + (np.random.default_rng(72).random(cup.max() + 1)[cup] - .5) * .18
    v = np.where((edge < 1.0) & (dy > 1), .80 + .20 * (np.abs(dx) < 1.6), np.where((edge < 1.1) & (dy < -1), .16, v))
    return paint(v, 'scallop')


# height, thickness of the dark layers in four blocks of ash-banded ice (pixels)
ASH = ((6, 2), (13, 1), (25, 3), (37, 1), (44, 2), (57, 1))


def ash_ice():
    """glacier ice with dark layers of volcanic ash at uneven distances, four blocks wide and high"""
    out = ice('glacier', 5)
    y, x = np.mgrid[0:64, 0:64]
    speck = np.random.default_rng(8).random((64, 64))
    for k, (height, thick) in enumerate(ASH):
        wave = np.round(1.2 * np.sin(2 * np.pi * x / 64 + k * 1.7) + .8 * np.sin(2 * np.pi * x / 64 * 3 + k)).astype(int)
        d = (y - height - wave) % 64
        for line in range(thick):
            out[(d == line) & ((thick > 1) | (noise(64, 8, 8, 30 + k) > .36))] = PALETTES['ash'][0 if line == thick - 1 and thick > 1 else 1]
        out[(d == thick) & (speck < .35) & (thick > 1)] = PALETTES['ash'][2]
    return out


def lake_ice():
    """dark clear ice with white cracks and trapped bubbles, four blocks wide and high"""
    plate, edge, _, _, _ = stones(64, 16, 17, .46, .4)
    v = .20 + (strokes(64, 16, 6, 18) - .5) * .40
    out = paint(v, 'lake')
    crack = (edge < .55) & (noise(64, 10, 10, 19) > .36)
    out[crack] = PALETTES['lake'][4]
    out[crack & (noise(64, 16, 16, 20) > .62)] = PALETTES['lake'][5]
    r = np.random.default_rng(4)
    for _ in range(26):
        out[r.integers(0, 64), r.integers(0, 64)] = PALETTES['lake'][4]
    return out


def rime():
    """packed snow with faint streaks, four blocks wide and high"""
    v = .62 + (strokes(64, 16, 9, 7) - .5) * .42 + (noise(64, 32, 32, 8) - .5) * .34
    return paint(v, 'rime')


def glow_ice():
    """bright ice with a glow in its middle, two blocks wide and high"""
    v = .50 + (strokes(32, 8, 4, 52) - .5) * .45 + (noise(32, 16, 16, 53) - .5) * .25 + (noise(32, 4, 4, 54) - .5) * .35
    return paint(v, 'glow')


def torn_edge(palette, seed):
    """the edge ice draws over the block beside it: solid at the top of the picture, torn teeth towards the bottom"""
    r = np.random.default_rng(seed)
    teeth = []
    while len(teeth) < 16:
        teeth += [int(r.choice([1, 2, 2, 3, 4, 5]))] * int(r.integers(1, 3))
    y = np.mgrid[0:16, 0:16][0]
    deep = np.array(teeth[:16])
    v = .62 + (noise(16, 8, 8, seed) - .5) * .4 - (y == deep - 1) * .30
    return picture(paint(v, palette), y < deep)


# ---------------------------------------------------------------- growths

def drawn(rows, palette):
    """a picture from text: digits are colours of the palette, letters colours of the frost palette (a = 0), dots are empty"""
    rgb, alpha = np.zeros((len(rows), 16, 3), np.uint8), np.zeros((len(rows), 16), bool)
    for y, row in enumerate(rows):
        assert len(row) == 16, (y, row)
        for x, c in enumerate(row):
            if c != '.':
                rgb[y, x] = PALETTES[palette][int(c)] if c.isdigit() else PALETTES['frost'][ord(c) - 97]
                alpha[y, x] = True
    return picture(rgb, alpha)


SPROUT = """
................
.......44.......
......4554......
......3443...44.
..44...33...4554
.4554..12...3443
.3443..12....33.
..33...12....21.
..12...12...21..
...12..12...21..
...12..12..21...
....12.12.21.44.
.44..1212.214554
4554.1121121.33.
.33.1.111211.21.
..11..011110.1..
""".split()

FEATHER = """
................
................
................
.......4........
..4....3....4...
..34..43...43...
...3...34..3..4.
4..343.3..343.3.
34..33.3..3..33.
.33..3.34.3.33..
4.32.323232.2.34
33.22.2221.22.3.
.3222.2221.2223.
...221.11.122...
....2110111.....
......10011.....
""".split()

SHRUB = """
................
...c....d....c..
....2..c2...c2..
.c..2...2...2...
..2.12..2..21.d.
c..2.1.31..1.2..
.2..11..2.21.2..
..2..1..12.112..
d..2.21.1..1...c
.2..1.1.1.21..2.
..21..12121..2..
....1..111.121..
.....11.11.1....
.......1011.....
.......1010.....
......110011....
""".split()

SPIRE = (1, 1, 1, 2, 1, 2, 3, 2, 3, 4, 3, 4, 3, 5, 4, 5, 4, 6, 5, 6, 4, 6, 5, 6, 5, 5, 6, 5, 4, 5, 3, 4)


def plume(palette, spires, height):
    """pointed spires of upward barbs, like a small conifer: a light side, a dark side and a pale stem"""
    colours = PALETTES[palette]
    rgb, alpha = np.zeros((height, 16, 3), np.uint8), np.zeros((height, 16), bool)
    for cx, tall, wide in spires:
        for i in range(tall):
            y = height - tall + i
            half = min(wide, max(1, round(SPIRE[min(31, i * 32 // tall)] * wide / 6))) if i > 1 else 0
            for k in range(-half, half + 1):
                x = cx + k
                if not 0 <= x < 16:
                    continue
                if k == 0:
                    c = 4 if i < tall * .7 else 3
                elif abs(k) == half and half > 1:
                    c = 3 if k < 0 else 2
                else:
                    c = (2 if k < 0 else 1) - ((i + abs(k)) % 5 == 0)
                rgb[y, x], alpha[y, x] = colours[c], True
    return picture(rgb, alpha)


def hanging(length, palette, seed, count):
    """icicles under a ragged sheet of ice, one to three blocks long"""
    r = np.random.default_rng(seed)
    height = 16 * length
    rgb, alpha = np.zeros((height, 16, 3), np.uint8), np.zeros((height, 16), bool)
    colours = PALETTES[palette]
    slots = np.linspace(0, 14, count).round().astype(int)
    for k, x in enumerate(slots):
        tall = int(height * (r.uniform(.72, .98) if k % 3 == 1 else r.uniform(.30, .70)))
        for y in range(tall):
            wide = 3 if y < tall * .30 else 2 if y < tall * .72 else 1
            for d in range(wide):
                if x + d < 16:
                    c = (3, 2, 1)[d] if wide == 3 else (3, 1)[d] if wide == 2 else 3
                    rgb[y, x + d], alpha[y, x + d] = colours[min(len(colours) - 1, c + (y > tall * .86))], True
    for x in range(16):
        for y in range(int(r.integers(1, 4))):
            rgb[y, x], alpha[y, x] = colours[2 + (y == 0)], True
    return picture(rgb, alpha)


def skin(palette, top):
    """the skin of the crystal boxes, 16 x 32: a bright broken top, darker towards the root, upright facets"""
    y, x = np.mgrid[0:32, 0:16]
    facet = np.array([.10, .10, -.06, .04, -.10, -.10, .08, .08, -.04, .04, -.12, .06, .06, -.08, .0, -.08])[x]
    step = (np.floor((y + (x * 5 % 7)) / 4) * 4) / 32
    v = top - step * .95 + facet
    v = np.where(y == 0, 1, np.where(y == 1, v + .12, v))
    return picture(paint(v, palette))


def spreads():
    """
    The pictures of the full blocks, several blocks wide and high. The block in the top left corner stands for the whole picture where the position is not known
    (items, far terrain), so each picture is moved until its most ordinary block is there. The two frostrocks move together: their stones have to meet.
    """
    rock, cracks, tops = frostrock()
    out = {}
    for group in ({'rimed_frostrock': rimed_frostrock(rock, cracks, tops), 'frostrock': paint(rock, 'rock')}, {'glacial_till': glacial_till()}, {'glacier_ice': ice('glacier', 5)},
                  {'deep_ice': ice('deep', 41, .40)}, {'scalloped_ice': scalloped_ice()}, {'ash_banded_ice': ash_ice()}, {'lake_ice': lake_ice()}, {'rime': rime()},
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
        'glow_sprout': drawn(SPROUT, 'glow'), 'frost_feather': drawn(FEATHER, 'frost'), 'frozen_shrub': drawn(SHRUB, 'bark'),
        'glow_crystal': skin('glow', .80), 'ice_stump': skin('glacier', .72),
    })
    # icicles and frostbeards hang 1, 2 or 3 blocks down: one picture per length, cut into blocks
    for length, seed in ((1, 2), (2, 9), (3, 13)):
        for name, palette, count in (('icicle_curtain', 'frost', 6), ('frostbeard', 'beard', 7)):
            whole = hanging(length, palette, seed + count, count)
            for part in range(length):
                t['%s_%d_%d' % (name, length, part)] = whole.crop((0, 16 * part, 16, 16 * part + 16))
    for name, palette in (('frost_plume', 'frost'), ('rose_plume', 'pink')):
        t[name + '_tall'] = plume(palette, ((12, 17, 3), (3, 21, 3), (8, 31, 5)), 32)
        t[name] = plume(palette, ((13, 8, 2), (3, 10, 2), (8, 15, 4)), 16)
    return t
