#!/usr/bin/env python3
"""Draws the textures of Novigen's ice caves (blocks, plants, crystals, icicles, torn edges). Used by tools/gen_ice_cave_assets.py.

32 pixels per block, painted look: broad strokes lit from the top left, no single-pixel grain, tinted shadows. Everything is drawn here from noise and
simple shapes; no picture of another game or mod is used. The drawings depend only on the seeds below, so a run always gives the same files.
"""
import math

import numpy as np
from PIL import Image


def _hex(*colours):
    return np.array([[int(c[i:i + 2], 16) for i in (0, 2, 4)] for c in colours], float)


# dark to light
PALETTES = {
    'glacier': _hex('6f9db0', '86b2c1', '9dc5cf', 'b3d5db', 'c6e1e4', 'd8ecec', 'e6f4f1'),
    'deep': _hex('123a55', '1a4d6b', '236482', '307d98', '4497ab', '62b1be', '8accd0'),
    'scallop': _hex('0f3550', '174b69', '216584', '2f83a0', '49a3b9', '78c5d0', 'b4e4e3'),
    'ash': _hex('161a24', '202732', '2d3744'),
    'lake': _hex('0b2233', '102f45', '173f58', '20526b', '2f6b81', '5796a4', 'a5d0d2'),
    'rime': _hex('8fabc4', 'a5bfd2', 'bad1de', 'cfe1e8', 'dfecee', 'ecf4f2', 'f4f8f3'),
    'rock': _hex('19161f', '231f2a', '2f2a35', '3b353f', '494149', '584e53', '6b6062'),
    'till': _hex('1b1a22', '28262f', '37343c', '49454a', '5e595a', '77706c', '938a82'),
    'glow': _hex('0b6f95', '109abd', '25c0da', '55dcec', '93f1f6', 'c9fbf8', 'ecfffb'),
    'pink': _hex('4b3550', '6c4b6a', '8f6685', 'b0889f', 'cfaeb9', 'e6d0d3', 'f3e8e5'),
    'bark': _hex('120f17', '1d1822', '2a222c', '3b3037', '4f4146', '6a585a', '87726f'),
}


def ramp(values, palette):
    """0..1 to a colour of the palette, in half steps, so areas stay flat like painted strokes"""
    colours = PALETTES[palette]
    q = np.round(np.clip(values, 0, 1) * (len(colours) - 1) * 2) / 2
    i = np.floor(q).astype(int)
    j = np.minimum(i + 1, len(colours) - 1)
    f = (q - i)[..., None]
    return colours[i] * (1 - f) + colours[j] * f


def noise(size, cells, seed, ax=1, ay=1):
    """smooth noise 0..1 that repeats at the texture's edges"""
    gx, gy = max(1, cells * ax), max(1, cells * ay)
    grid = np.random.default_rng(seed).random((gy, gx))
    y, x = np.mgrid[0:size, 0:size]
    u, v = x / size * gx, y / size * gy
    i, j = np.floor(u).astype(int), np.floor(v).astype(int)
    fu, fv = u - i, v - j
    fu, fv = fu * fu * (3 - 2 * fu), fv * fv * (3 - 2 * fv)

    def at(jj, ii):
        return grid[jj % gy, ii % gx]

    return (at(j, i) * (1 - fu) + at(j, i + 1) * fu) * (1 - fv) + (at(j + 1, i) * (1 - fu) + at(j + 1, i + 1) * fu) * fv


def cells(size, count, seed, sx=1., sy=1., warp=0.):
    """repeating stone cells: nearest cell, distance to it, distance to the second one, offset to the centre, a random value per cell"""
    r = np.random.default_rng(seed)
    m = int(math.ceil(math.sqrt(count)))
    points = [((a + .15 + .7 * r.random()) * size / m, (b + .15 + .7 * r.random()) * size / m) for a in range(m) for b in range(m)]
    y, x = np.mgrid[0:size, 0:size] + .5
    if warp:
        x = x + (noise(size, 4, seed + 5) - .5) * warp
        y = y + (noise(size, 4, seed + 6) - .5) * warp
    dist, off_x, off_y = [], [], []
    for px, py in points:
        dx = (x - px + size / 2) % size - size / 2
        dy = (y - py + size / 2) % size - size / 2
        dist.append(np.hypot(dx / sx, dy / sy))
        off_x.append(dx)
        off_y.append(dy)
    order = np.argsort(np.array(dist), 0)

    def take(values, i):
        return np.take_along_axis(np.array(values), order[i:i + 1], 0)[0]

    return order[0], take(dist, 0), take(dist, 1), take(off_x, 0), take(off_y, 0), r.random(len(points))


def facets(size, count, seed, sx=1, sy=1, edge=.35, shade=.045, spread=.3, base=.5, warp=5):
    """broken stone: every cell slopes away from the light, its lit rim is bright and the other one dark"""
    cell, f1, f2, dx, dy, rv = cells(size, count, seed, sx, sy, warp)
    v = base + (rv[cell] - .5) * spread - (dx * .6 + dy) * shade * 32 / size
    rim = np.clip(1 - (f2 - f1) / 2.2, 0, 1)
    v += np.where(-(dx + dy * 1.4) > 0, rim * edge * .55, -rim * edge)
    return v + (noise(size, 4, seed + 9) - .5) * .16


def dabs(seed, count, sx, sy, edge, base, amount):
    """two layers of soft overlapping brush dabs: ice, where an edge shows only here and there"""
    a = facets(32, count, seed, sx, sy, edge, .018, .30, 0, 8)
    b = facets(32, count + 7, seed + 50, sx, sy, edge * .8, .02, .20, 0, 6)
    m = np.clip((noise(32, 3, seed + 2) - .35) * 3, 0, 1)
    return base + (a * m + b * (1 - m) * .7) * amount + (noise(32, 2, seed + 4) - .5) * .30 + (noise(32, 1, seed + 8, 8, 2) - .5) * .12


def image(rgb, alpha=None):
    im = np.clip(rgb, 0, 255).astype(np.uint8)
    if alpha is not None:
        im = np.dstack([im, np.clip(alpha, 0, 255).astype(np.uint8)])
    return Image.fromarray(im)


# ---------------------------------------------------------------- blocks

def scalloped_ice():
    """cups melted by wind and water: a bright rim above, shadow under it. 64 px, two blocks wide and high"""
    cell, f1, f2, dx, dy, rv = cells(64, 40, 71, 1.9, 1.0, 7)
    rim = np.clip(1 - (f2 - f1) / 1.5, 0, 1)
    v = .42 + (rv[cell] - .5) * .18 + dy * .055 + (noise(64, 3, 8) - .5) * .3
    return ramp(np.where(dy > 0, v + rim * .42, v - rim * .26), 'scallop')


def ash_ice():
    """glacier ice with thin dark layers that run on from block to block"""
    out = ramp(dabs(91, 5, 1.6, 1, .16, .55, .8), 'glacier')
    y, x = np.mgrid[0:32, 0:32]
    wave = 1.6 * np.sin(2 * np.pi * x / 32 + .6) + .9 * np.sin(4 * np.pi * x / 32)
    ash = PALETTES['ash']
    for y0, half in ((6, .5), (17, 1.7), (21.5, .3)):
        d = np.abs(y + .5 - (y0 + wave))
        k = (np.clip(half + .7 - d, 0, 1) * (.55 + .45 * (noise(32, 5, int(y0) + 3) > .35)))[..., None]
        mottle = noise(32, 8, int(y0))[..., None]
        out = out * (1 - k) + (ash[1] * (1 - .4 * mottle) + ash[2] * .4 * mottle) * k
        below = np.clip(1 - (y + .5 - (y0 + wave) - half) / 3, 0, 1) * (y > y0 + wave)
        out *= 1 - .16 * below[..., None]
    return out


def lake_ice():
    """dark clear ice, white cracks, stacks of trapped bubbles"""
    cell, f1, f2, dx, dy, rv = cells(32, 4, 17, 1, 1, 9)
    v = .26 + (noise(32, 3, 5) - .5) * .34 + np.clip(1 - (f2 - f1) / 1.1, 0, 1) * .42 + np.clip(1 - (f2 - f1) / 4, 0, 1) * .12
    out = ramp(v, 'lake')
    r = np.random.default_rng(4)
    for _ in range(11):
        cx, cy, w = r.integers(3, 28), r.integers(3, 28), r.choice([1, 1, 2, 2, 3])
        h = max(1, w - 1)
        out[cy:cy + h, cx:cx + w] = PALETTES['lake'][5]
        out[cy, cx] = PALETTES['lake'][6]
        if w > 1:
            out[cy + h, cx:cx + w] *= .7
    return out


def rime(seed):
    return ramp(.60 + (dabs(seed + 60, 4, 1.5, .9, .14, .5, .8) - .5) * .55 + (noise(32, 3, seed) - .5) * .40 + (noise(32, 6, seed + 1) - .5) * .18
                + np.clip(noise(32, 8, seed + 2) - .8, 0, 1) * .9, 'rime')


def rimed_frostrock():
    """frostrock with frost caught in the cracks"""
    cell, f1, f2, dx, dy, rv = cells(32, 12, 33, 1.1, 1, 5)
    out = ramp(facets(32, 12, 33, 1.1, 1, .42, .04, .32, .44), 'rock')
    k = (np.clip(1 - (f2 - f1) / 1.7, 0, 1) * (noise(32, 3, 77) > .42) * np.where(dy < 0, 1, .45))[..., None]
    return out * (1 - k) + PALETTES['glacier'][3] * k


def glacial_till():
    """pebbles frozen into dark grit"""
    cell, f1, f2, dx, dy, rv = cells(32, 34, 61, 1.15, 1, 2)
    v = np.where(f2 - f1 < 1.0, .10, .22 + rv[cell] * .42 - (dx * .5 + dy) * .075)
    out = ramp(v, 'till')
    out[(noise(32, 4, 3) > .70) & (f2 - f1 < 1.0)] = PALETTES['glacier'][0] * .7
    return out


def glow_ice():
    centre = 1 - np.hypot(*(np.mgrid[0:32, 0:32] - 15.5)) / 23
    return ramp(.18 + .62 * dabs(52, 5, 1, 1.4, .24, .5, 1.0) + .22 * centre, 'glow')


def ragged(width, seed, low, high, step=2):
    r = np.random.default_rng(seed)
    heights = []
    while len(heights) < width:
        heights += [r.uniform(low, high)] * int(r.integers(1, step + 1))
    return np.array(heights[:width])


def torn_edge(palette, seed):
    """the edge ice draws over the block beside it: solid at the top of the picture, torn teeth towards the bottom"""
    h = ragged(32, seed, 1, 11, 3)
    y = np.mgrid[0:32, 0:32][0]
    return image(ramp(.72 + (noise(32, 4, seed) - .5) * .4 - np.clip(y - h + 3, 0, 3) * .12, palette), (y < h) * 255)


# ---------------------------------------------------------------- props

def hanging(width, height, seed, count, base, palette, low, high, thin, thick, v0, v1):
    """icicles that hang from a ragged sheet of ice, v0 (top) to v1 (tips) on the palette"""
    r = np.random.default_rng(seed)
    alpha, v = np.zeros((height, width)), np.zeros((height, width))
    y, x = np.mgrid[0:height, 0:width]
    centres = np.linspace(2, width - 3, count) + r.uniform(-1.2, 1.2, count)
    for cx in centres[np.argsort(r.random(count))]:
        length, w = r.uniform(low, high) * height, r.uniform(thin, thick)
        t = y / length
        half = w * np.clip(1 - t, 0, 1) ** .75
        inside = (np.abs(x + .5 - cx) <= np.maximum(half, .5)) & (y < length)
        side = (x + .5 - cx) / np.maximum(half, .6)
        value = v0 + (v1 - v0) * t - np.clip(side, -1, 1) * .20 + (np.abs(side + .35) < .3) * .16
        v[inside] = value[inside]
        alpha[inside] = 1
    sheet = y < ragged(width, seed + 1, base * .5, base, 3)
    v[sheet & (alpha == 0)] = v0 + (v1 - v0) * .2 - .08
    alpha[sheet] = 1
    return ramp(v + (noise(max(width, height), 6, seed + 3)[:height, :width] - .5) * .12, palette), alpha * 255


def frostbeard(height, seed):
    rgb, alpha = hanging(32, height, seed, 9, 8 + height * 3 // 16, 'pink', .35, .95, 1.6, 3.0, .18, .75)
    return image(rgb * .50 + np.array([112, 140, 165]) * .50, alpha)


def plume(palette, seed, width, height, canvas):
    """a pointed spire of upward barbs, standing at the bottom centre of the canvas (sides are powers of two: other sizes cost the block atlas its mipmaps)"""
    r = np.random.default_rng(seed)
    rgb, alpha = np.zeros((height, width, 3)), np.zeros((height, width))
    cx = width / 2

    def put(x, y, value):
        x, y = int(x), int(y)
        if 0 <= x < width and 0 <= y < height:
            rgb[y, x] = ramp(np.array(value), palette)
            alpha[y, x] = 255

    for y in range(height - 1, -1, -1):
        t = 1 - y / (height - 1)
        half = (width * .46) * (np.sin(np.pi * min(1, t + .12)) ** .55) * (1 - t) ** .38 + .6
        for side in (-1, 1):
            if (y + (side > 0)) % 2 == 0 or t < .9:
                length = half * r.uniform(.72, 1.08)
                for k in range(int(length) + 1):
                    put(cx + side * k - (side < 0), y - k * .55, .16 + .62 * t + .10 * (side < 0) + .16 * k / max(length, 1) - .12 * ((y // 2 + k) % 3 == 0))
        if t < .985:
            put(cx, y, .12 + .5 * t)
        if t < .94:
            put(cx - 1, y, .30 + .6 * t)
    return on_canvas(image(rgb, alpha), canvas)


def on_canvas(img, size):
    out = Image.new('RGBA', size)
    out.paste(img, ((size[0] - img.width) // 2, size[1] - img.height))
    return out


def glow_sprout():
    """bent stalks with bulbs"""
    rgb, alpha = np.zeros((32, 32, 3)), np.zeros((32, 32))
    glow = PALETTES['glow']
    for x0, bend, height in ((8, -3, 15), (13, -2, 24), (17, 1, 28), (22, 3, 20), (26, 3, 11)):
        for i in range(height):
            t = i / height
            x, y = int(round(x0 + bend * t * t)), 31 - i
            for d in (0, 1):
                rgb[y, min(31, x + d)] = glow[1 + int(t * 2.4)] * (1 if d == 0 else .72)
                alpha[y, min(31, x + d)] = 255
        x, y = int(round(x0 + bend)), 31 - height
        for dy in range(-2, 3):
            for dx in range(-2, 3):
                if abs(dx) + abs(dy) <= 3 and 0 <= y + dy < 32 and 0 <= x + dx < 32:
                    rgb[y + dy, x + dx] = glow[6 if dx + dy < -1 else 5 if dx + dy < 1 else 4 if dx + dy < 2 else 3]
                    alpha[y + dy, x + dx] = 255
    return image(rgb, alpha)


def frozen_shrub(size, seed):
    """dark forked twigs, frost on their upper sides"""
    r = np.random.default_rng(seed)
    rgb, alpha = np.zeros((size, size, 3)), np.zeros((size, size))
    bark = PALETTES['bark']

    def branch(x, y, angle, length, width, depth):
        for _ in range(int(length * 2)):
            x += math.cos(angle) * .5
            y -= math.sin(angle) * .5
            angle += r.uniform(-.09, .09)
            for k in range(max(1, int(round(width)))):
                px, py = int(x) + k, int(y)
                if 0 <= px < size and 0 <= py < size:
                    rgb[py, px] = bark[min(6, (4 if k == 0 else 2) + (depth > 2))]
                    alpha[py, px] = 255
                if depth >= 2 and k == 0 and r.random() < .30 and 0 <= py - 1 < size and 0 <= px < size:
                    rgb[py - 1, px] = PALETTES['glacier'][3]
                    alpha[py - 1, px] = 255
        if depth < 4:
            for q in range(2 if depth else 3):
                branch(x, y, angle + (q - (.5 if depth else 1)) * r.uniform(.6, .95) + r.uniform(-.12, .12), length * r.uniform(.62, .82), width * .62, depth + 1)

    for q in (-1, 0, 1):
        branch(size / 2 + q * 1.5, size - 1, math.pi / 2 - q * .55, size * .20, 2.4, 0)
    return image(rgb, alpha)


def frost_feather():
    """a fan of flat ice blades"""
    n = 32
    r = np.random.default_rng(6)
    rgb, alpha = np.zeros((n, n, 3)), np.zeros((n, n))
    colours = PALETTES['rime']

    def put(x, y, c):
        if 0 <= int(x) < n and 0 <= int(y) < n:
            rgb[int(y), int(x)] = c
            alpha[int(y), int(x)] = 255

    for angle in np.linspace(.25, math.pi - .25, 9):
        length = n * (.62 + .34 * math.sin(angle)) * r.uniform(.85, 1.05)
        for i in range(int(length)):
            x, y = n / 2 + math.cos(angle) * i, n - 1 - math.sin(angle) * i
            put(x, y, colours[min(6, 2 + int(5 * i / length))])
            put(int(x) + 1, y, colours[min(6, 2 + int(5 * i / length))])
            if i > length * .3 and i % 4 == 0:
                for side in (-1, 1):
                    for k in range(1, 1 + int(4 * (1 - abs(i / length - .6)))):
                        put(x + math.cos(angle + side) * k, y - math.sin(angle + side) * k, colours[4])
    return image(rgb, alpha)


def crystal_skin():
    """dark root, bright broken top, upright facets; 32 x 64, the skin of the crystal boxes. Second result: the same for the ice stumps"""
    y = np.mgrid[0:64, 0:32][0]
    cell, f1, f2, dx, dy, rv = cells(64, 30, 15, .7, 2.2, 4)
    cell_value, rim = rv[cell][:, :32], np.clip(1 - (f2 - f1)[:, :32] / 1.4, 0, 1)
    crystal = ((.92 - y / 64 * .86) + (cell_value - .5) * .22 - rim * .10) * .86
    crystal[:3] += .18
    stump = (.90 - y / 64 * .7) + (cell_value - .5) * .34 - rim * .16
    return image(ramp(crystal, 'glow')), image(ramp(stump, 'glacier'))


def draw_all():
    """texture name to picture"""
    t = {}
    for i, s in enumerate((3, 14, 25)):
        t['glacier_ice_%d' % i] = image(ramp(dabs(s, 5, 1.2, 1, .30, .56, 1.35), 'glacier'))
    for i, s in enumerate((41, 52)):
        t['deep_ice_%d' % i] = image(ramp(dabs(s, 5, 1, 1.4, .24, .47, 1.0), 'deep'))
    t['scalloped_ice'] = image(scalloped_ice())
    t['ash_banded_ice'] = image(ash_ice())
    t['lake_ice'] = image(lake_ice(), np.full((32, 32), 225))
    for i, s in enumerate((7, 19)):
        t['rime_%d' % i] = image(rime(s))
    for i, s in enumerate((33, 46, 58)):
        t['frostrock_%d' % i] = image(ramp(facets(32, 12, s, 1.1, 1, .42, .040, .32, .44), 'rock'))
    t['rimed_frostrock'] = image(rimed_frostrock())
    t['glacial_till'] = image(glacial_till())
    t['glow_ice'] = image(glow_ice())
    t['edge_glacier'] = torn_edge('glacier', 5)
    t['edge_rime'] = torn_edge('rime', 6)
    # icicles and frostbeards hang 1, 2 or 3 blocks down: one picture per length, cut into blocks
    curtains = {1: hanging(32, 32, 2, 8, 7, 'glacier', .45, .98, 1.4, 2.7, .45, .95), 2: hanging(32, 64, 9, 8, 16, 'glacier', .40, .98, 1.7, 3.1, .40, .95),
                3: hanging(32, 96, 13, 8, 22, 'glacier', .45, .98, 1.9, 3.4, .36, .95)}
    for length in (1, 2, 3):
        for name, whole in (('icicle_curtain', image(*curtains[length])), ('frostbeard', frostbeard(32 * length, 23))):
            for part in range(length):
                t['%s_%d_%d' % (name, length, part)] = whole.crop((0, 32 * part, 32, 32 * part + 32))
    t['frost_plume'] = plume('rime', 3, 20, 60, (32, 64))
    t['rose_plume'] = plume('pink', 4, 20, 60, (32, 64))
    t['frost_plume_icon'] = plume('rime', 8, 16, 32, (32, 32))
    t['rose_plume_icon'] = plume('pink', 9, 16, 32, (32, 32))
    t['glow_sprout'] = glow_sprout()
    t['frozen_shrub'] = on_canvas(frozen_shrub(48, 12), (64, 64))
    t['frozen_shrub_icon'] = frozen_shrub(32, 29)
    t['frost_feather'] = frost_feather()
    t['glow_crystal'], t['ice_stump'] = crystal_skin()
    return t
