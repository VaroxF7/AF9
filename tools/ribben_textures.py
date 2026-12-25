#!/usr/bin/env python3
"""Draws the textures of the Ribben caves and the Acidic Plain (rock, crust, crystal, fluid, plants). Used by tools/gen_ribben_assets.py.

The rules are those of ice_cave_textures.py: the game's own block textures as the measure, 16 pixels per block, about five close colours, small soft patches, no outlines and
no drawn cracks. Rock is dark and nearly grey; only the liquid, its crystal and what lives on it are red. Plants are drawn like TerraFirmaCraft's: stems and separate leaves
with air between them, two or three tones for each part. The liquid and the solid Ribben are strips of frames that flow into each other and end where they began.
Everything is drawn here; no picture of the game or of a mod is copied.
"""
import math

import numpy as np

import ice_cave_textures as base
from ice_cave_textures import _hex, lumps, noise, picture, tones, torn_edge

base.PALETTES.update({
    'corroded': _hex('2a2024', '35282c', '413136', '4e3b40', '5f494d'),
    'soaked': _hex('46131c', '5a1721', '701c28', '892531', 'a5343c'),
    'crust': _hex('b58580', 'c69a92', 'd4aea4', 'e1c3b8', 'eed9ce'),
    'palestone': _hex('b3a39d', 'c1b2ab', 'cdc0b8', 'd8ccc4', 'e6dcd5'),
    'rubble': _hex('9c8a85', 'ad9b95', 'bfaea7', 'cdbeb6', 'dccfc7', 'ebe1da'),
    'ribben_moss': _hex('4e111b', '641824', '7c202c', '952c35', 'b04143'),
    'turf': _hex('701c24', '82242b', '942d33', 'a63a3c', 'ba4d48'),
    'soil': _hex('3a2826', '48322e', '563c36', '644840', '75574b'),
    'crystal': _hex('a81a32', 'c22c43', 'da475a', 'ee6d77', 'ffb9b3'),
    'shard': _hex('7e0f26', 'a31a34', 'c72c46', 'e65466', 'fba3a2', 'ffe0d8'),
    'liquid': _hex('680b1a', '710e1d', '7b1121', '861525', '931b2b', 'a62836'),
    'solid': _hex('a00f26', 'ba182f', 'd3283d', 'e8464f', 'f87268', 'ffa98c'),
    'bark': _hex('8f7f79', 'a29089', 'b5a49b', 'c6b7ad', 'd6cac0'),
    'leaf': _hex('6d1420', '89202a', 'a52d33', 'bf4040', 'd65b50'),
    'ember': _hex('9a3a16', 'b7501d', 'cf6a29', 'e2873c', 'f1a65a'),
})


# ---------------------------------------------------------------- full blocks

def corroded_rock():
    """dark rock with a breath of red, eight blocks wide and high"""
    return lumps(128, 5.4, 3.3, 205) + .14 * noise(128, 10, 10, 206)


def corroded_colours(values):
    return tones(values, 'corroded', (15, 27, 30, 20, 8))


def soaked_rock(values):
    """the same rock with the liquid drawn up into it: soft red stains"""
    out = corroded_colours(values)
    stain = lumps(128, 6.2, 3.8, 211, own=1., dome=.4, light=.1, grain=.25) + 1.1 * noise(128, 11, 11, 212)
    cover = stain > np.quantile(stain, .68)
    out[cover] = tones(lumps(128, 4.4, 3, 213) + .5 * stain, 'soaked', (16, 27, 30, 19, 8))[cover]
    return out


def crust():
    """what the liquid leaves on its rims: pale, a little rosy"""
    return tones(lumps(64, 4.4, 2.8, 221, light=.45) + .2 * noise(64, 7, 7, 222), 'crust', (12, 26, 33, 21, 8))


def palestone():
    """pale rock of the Acidic Plain with faint upright bands, eight blocks wide and high"""
    x = np.mgrid[0:128, 0:128][1]
    bands = .16 * np.sin(x * 2 * math.pi / 128 * 11 + 2.5 * noise(128, 6, 2, 233))
    return tones(lumps(128, 3.6, 5.6, 231, light=.45) + .16 * noise(128, 12, 6, 232) + bands, 'palestone', (11, 26, 34, 21, 8))


def rubble():
    return tones(lumps(64, 2.8, 2.2, 241, grain=.42), 'rubble', (10, 22, 30, 22, 12, 4))


def moss():
    return tones(lumps(64, 3.2, 2.6, 251, dome=.6), 'ribben_moss', (15, 27, 30, 20, 8))


def turf():
    return tones(lumps(16, 2.3, 2, 261, grain=.5), 'turf', (12, 25, 31, 22, 10))


def soil():
    return tones(lumps(16, 2.8, 2.2, 271, grain=.4), 'soil', (13, 27, 31, 20, 9))


def turf_side():
    """soil with the turf hanging over its upper edge"""
    out, top = soil(), turf()
    r = np.random.default_rng(275)
    for x in range(16):
        deep = int(r.choice([2, 3, 3, 4, 5]))
        out[:deep, x] = top[:deep, x]
        out[deep, x] = (out[deep, x] * .72).astype(np.uint8)
    return out


def crystal():
    """clear red crystal: long soft streaks that lean, a few light ones; you look into it"""
    v = lumps(64, 8.5, 2.7, 281, .9, light=.4, grain=.22) + .2 * noise(64, 7, 7, 282)
    rgb = tones(v, 'crystal', (17, 31, 30, 17, 5))
    rank = v.ravel().argsort().argsort().reshape(v.shape) / v.size
    return picture(rgb, np.where(rank > .95, 226, np.where(rank > .78, 198, 168)))


def flowing(size, frames, bumps, seed, stretch=1.):
    """heights that drift and change and come back to where they began, one array for each frame; they repeat at the edges"""
    layers = [(bumps, 0), (bumps * 2, 1), (bumps, 2)]
    fields = [(noise(size, b, max(1, round(b / stretch)), seed + k), noise(size, b, max(1, round(b / stretch)), seed + 10 + k)) for b, k in layers]
    out = []
    for f in range(frames):
        a = 2 * math.pi * f / frames
        v = 0.
        for k, (p, q) in enumerate(fields):
            weight = (1., .45, .8)[k]
            # two still pictures fading into each other on a circle, pushed around a little on another: slow swelling, never a jump
            shift = int(round(size / bumps * .35 * math.sin(a + k)))
            v = v + weight * (np.roll(p, shift, 1) * math.cos(a + k * 2.1) + np.roll(q, -shift, 0) * math.sin(a + k * 2.1))
        out.append(v)
    return np.array(out)


def strip(values, palette, shares, alpha=None):
    """the frames one below the other in one set of limits, so the picture as a whole keeps its brightness"""
    rgb = tones(values.reshape(-1, values.shape[-1]), palette, shares)
    return picture(rgb, None if alpha is None else np.full(rgb.shape[:2], alpha))


def liquid_still():
    grain = lumps(16, 4, 2.6, 291, light=.2, own=.5, grain=.15)
    drift = flowing(16, 32, 4, 292)
    for axis in (1, 2):  # no row or column brighter than the others: over a whole lake that would show as stripes
        drift = drift - drift.mean(axis=axis, keepdims=True)
        grain = grain - grain.mean(axis=axis - 1, keepdims=True)
    return strip(drift + .22 * grain, 'liquid', (18, 28, 27, 17, 8, 2), 232)


def liquid_flow():
    """runs down the picture as the game's flowing water does"""
    v = noise(32, 4, 2, 301) + .6 * noise(32, 8, 3, 302) + .25 * lumps(32, 2.4, 6, 303, light=.1, grain=.2)
    return strip(np.array([np.roll(v, k, 0) for k in range(32)]), 'liquid', (18, 28, 27, 17, 8, 2), 232)


def solid():
    """solid Ribben: the liquid held still in the crystal, light moving slowly through it; two blocks wide and high"""
    v = flowing(32, 24, 3, 312, 1.4) + .5 * lumps(32, 5.5, 3.4, 311, .8, light=.4, grain=.2)
    return strip(v, 'solid', (15, 26, 27, 18, 10, 4))


def shard_skin():
    """the skin of the crystal boxes: bright at the tip, deep red at the foot, 16 x 32"""
    r = np.random.default_rng(321)
    y, x = np.mgrid[0:32, 0:16]
    v = (1 - y / 31) * 1.5 + .55 * lumps(32, 2.4, 7, 322, light=.7, grain=.25)[:, :16] + .25 * r.random((32, 16))
    out = tones(v, 'shard', (16, 25, 26, 18, 11, 4))
    out[0] = base.PALETTES['shard'][5]
    return picture(out)


def bark():
    x = np.mgrid[0:16, 0:16][1]
    return tones(lumps(16, 2, 5.5, 331, grain=.35) + .1 * np.sin(x * 2.4), 'bark', (13, 26, 31, 21, 9))


def rings():
    y, x = np.mgrid[0:16, 0:16] - 7.5
    far = np.maximum(np.abs(x), np.abs(y))
    out = tones(-(np.floor(far) % 2) * .5 + lumps(16, 3, 3, 335, grain=.3) * .5, 'crust', (15, 27, 30, 20, 8))
    out[far > 7] = bark()[far > 7]
    return out


def leaves(palette, seed):
    v = lumps(16, 3, 2.4, seed, own=.7, dome=.7, grain=.35)
    holes = lumps(16, 2.6, 2.2, seed + 1, own=1., grain=.3)
    return picture(tones(v, palette, (15, 26, 29, 20, 10)), holes > np.quantile(holes, .23))


# ---------------------------------------------------------------- growths

class Sheet:
    """a picture that plants are drawn on, pixel by pixel; x to the right, y up from the ground"""

    def __init__(self, width, height):
        self.w, self.h = width, height
        self.rgb = np.zeros((height, width, 3), np.uint8)
        self.alpha = np.zeros((height, width), bool)

    def put(self, x, y, colour, under=False):
        x, y = int(math.floor(x)), self.h - 1 - int(math.floor(y))
        if 0 <= x < self.w and 0 <= y < self.h and not (under and self.alpha[y, x]):
            self.rgb[y, x], self.alpha[y, x] = colour, True

    def path(self, x, y, angle, length, bend=0., step=1.):
        """the points of a stem that starts at (x, y), rises at this angle (radians from upright) and bends by bend over its length"""
        points, n = [], max(1, int(length / step))
        for k in range(n + 1):
            points.append((x, y))
            a = angle + bend * k / n
            x, y = x + math.sin(a) * step, y + math.cos(a) * step
        return points

    def picture(self):
        return picture(self.rgb, self.alpha)


def _tones(*colours):
    return [_hex(c)[0] for c in colours]


GRASS = _tones('6b1622', '8a1f2b', 'aa2f36', 'c94a45', 'e4735c')
FERN = _tones('6e2016', '94301b', 'b94724', 'd96a33', 'f09a55')
CUP = _tones('5c1424', '7e1c30', 'b02a3e', 'dd4a50', 'ff8d6e', 'ffd3a0')
FINGER = _tones('5a1530', '7d1d3b', 'a32c47', 'c84a58', 'e98479', 'f8cbb0')
CREAM = _tones('5b2024', '7d2d2f', 'a8584e', 'd9b49c', 'efdcc4', 'fdf4e4')
RIBBON = _tones('32101c', '481524', '611b2c', '7f2536', 'a53a45')
THREAD = _tones('561323', '77192c', '9d2738', 'c9424a', 'ff9a78', 'ffe0b0')


def blades(width, height, count, seed, tall, colours=GRASS, seeds=False):
    """grass: single blades from the ground, each darker at its foot, bent to the side it leans to; some with a head of seeds"""
    s, r = Sheet(width, height), np.random.default_rng(seed)
    for k in range(count):
        x = width * (.14 + .72 * (k + r.random() * .8) / count)
        lean = (x / width - .5) * 1.1 + r.normal(0, .12)
        length = tall * r.uniform(.55, 1.) * (1 - .35 * abs(x / width - .5) * 2)
        points = s.path(x, 0, lean * .35, length, lean * 1.3)
        lift = int(r.integers(0, 2))
        for i, (px, py) in enumerate(points):
            t = i / len(points)
            s.put(px, py, colours[min(4, int(t * 3.6) + lift)])
            if t < .3 and k % 2:
                s.put(px + 1, py, colours[min(4, int(t * 3) + lift)], True)
        if seeds and length > tall * .72:
            for i, (px, py) in enumerate(points[-6:]):
                s.put(px + (1 if i % 2 else -1), py, CUP[4 if i % 3 else 5])
    return s.picture()


def fern(width, height, count, seed, tall, every=2, wide=.17, arch=1.25):
    """fronds that rise from one root and arch over, with leaflets on both sides that shorten to the tip"""
    s, r = Sheet(width, height), np.random.default_rng(seed)
    order = sorted(range(count), key=lambda k: -abs(k - (count - 1) / 2))
    for k in order:
        side = (k - (count - 1) / 2) / max(1, (count - 1) / 2)
        length = tall * (1 - .22 * abs(side)) * r.uniform(.9, 1.)
        points = s.path(width / 2 + side * 1.6, 0, side * .55, length, side * arch)
        for i, (px, py) in enumerate(points):
            t = i / len(points)
            if i > 2 and i % every == 0:
                reach = max(1, round((tall * wide) * math.sin(math.pi * min(1, t * .8 + .22))))
                a = side * .55 + side * arch * t
                for way in (-1, 1):
                    for d in range(1, reach + 1):
                        b = a + way * 1.15
                        s.put(px + math.sin(b) * d, py + math.cos(b) * d, FERN[min(4, 1 + int(t * 1.6) + (d >= reach) + (way > 0 and d > 1))])
            s.put(px, py, FERN[0 if t < .5 else 1])
        s.put(*points[-1], FERN[4])
    return s.picture()


def cup(s, x, y, wide, deep, glow):
    """a trumpet from the side: narrow below, its lip open and bright, dark inside"""
    for d in range(deep + 1):
        t = d / deep
        half = wide / 2 * (.22 + .78 * t ** 1.5)
        for px in range(int(math.floor(x - half)), int(math.floor(x + half)) + 1):
            edge = (px - x) / max(.5, half)
            tone = 2 + (edge < -.2) + (t > .6) - (edge > .55)
            s.put(px, y + d, CUP[max(1, min(4, tone))])
    half = int(round(wide / 2))
    for px in range(-half, half + 1):
        s.put(x + px, y + deep + 1, CUP[5 if glow else 4])
        if abs(px) < half:
            s.put(x + px, y + deep, CUP[1] if abs(px) < half - 1 and wide > 5 else CUP[4])


def trumpets(width, height, seed, stalks):
    """stalks (x at the ground, lean, length, width of the cup) of one bush, a few small leaves at the foot"""
    s, r = Sheet(width, height), np.random.default_rng(seed)
    for x, lean, length, wide in stalks:
        points = s.path(x, 0, lean, length, -lean * 1.1)
        for i, (px, py) in enumerate(points):
            s.put(px, py, CUP[0 if i < len(points) * .5 else 1])
            if width > 16:
                s.put(px + 1, py, CUP[1 if i < len(points) * .6 else 2], True)
            if i in (3, 6, 10) and i < len(points) - 3:
                way = 1 if r.random() < .5 else -1
                for d in range(1, 3 + (width > 16)):
                    s.put(px + way * d, py + d * .7, CUP[2 if d < 3 else 3])
        cup(s, points[-1][0], points[-1][1], wide, max(3, round(wide * .7)), True)
    return s.picture()


def fingers(width, height, seed, stalks, thick):
    """a bush of round soft fingers that fork, pale at their ends"""
    s, r = Sheet(width, height), np.random.default_rng(seed)

    def grow(x, y, angle, length, bend, forks):
        points = s.path(x, y, angle, length, bend)
        for i, (px, py) in enumerate(points):
            t = (py / height) * .9 + .1 * i / len(points)
            for d in range(thick):
                s.put(px + d - thick / 2 + .5, py, FINGER[min(4, max(0, int(t * 4) + (d == 0) - (d == thick - 1 and thick > 1)))])
        ex, ey = points[-1]
        for d in range(thick):
            s.put(ex + d - thick / 2 + .5, ey, FINGER[5])
        if thick > 2:
            s.put(ex, ey + 1, FINGER[5])
        for _ in range(forks):
            i = int(len(points) * r.uniform(.35, .7))
            way = 1 if r.random() < .5 else -1
            grow(*points[i], angle + way * r.uniform(.6, .9), length * r.uniform(.4, .55), -way * .7, 0)

    for x, angle, length, bend, forks in stalks:
        grow(x, 0, angle, length, bend, forks)
    return s.picture()


def parasols(width, height, seed, stalks):
    """thin red stems under flat cream caps, the caps lit from above"""
    s, r = Sheet(width, height), np.random.default_rng(seed)
    for x, lean, length, wide in stalks:
        points = s.path(x, 0, lean, length, -lean * .9)
        for i, (px, py) in enumerate(points):
            s.put(px, py, CREAM[0 if i < len(points) * .4 else 1])
            if i > 3 and i % 5 == 0:
                way = 1 if r.random() < .5 else -1
                s.put(px + way, py, CREAM[1])
                s.put(px + 2 * way, py + 1, CREAM[2])
        x, y = points[-1]
        half = wide / 2
        for d, (share, tone) in enumerate(((.62, 2), (1., 3), (.86, 4), (.5, 5))):
            for px in range(int(round(-half * share)), int(round(half * share)) + 1):
                s.put(x + px, y + d, CREAM[tone if px < half * share - 1 else max(2, tone - 1)])
    return s.picture()


def ribbons(width, height, seed, count, tall):
    """a low fan of broad dark ribbons with a light rim, bent outwards at their ends"""
    s, r = Sheet(width, height), np.random.default_rng(seed)
    order = sorted(range(count), key=lambda k: -abs(k - (count - 1) / 2))
    for k in order:
        side = (k - (count - 1) / 2) / ((count - 1) / 2)
        points = s.path(width / 2 + side * width * .10, 0, side * 1.05, tall * r.uniform(.8, 1.) * (1 + .15 * abs(side)), side * .75)
        for i, (px, py) in enumerate(points):
            t = i / len(points)
            wide = 1 + round(2.4 * math.sin(math.pi * min(1, .25 + t * .75)))
            a = side * 1.05 + side * .75 * t
            for d in range(wide):
                o = d - (wide - 1) / 2
                s.put(px + math.cos(a) * o, py - math.sin(a) * o, RIBBON[min(4, 1 + (k % 2) + (d == 0) + (t > .8))])
        s.put(*points[-1], RIBBON[4])
    return s.picture()


def tendrils(length, seed):
    """threads that hang from a roof with a drop of light at the end of the longer ones, one to three blocks long"""
    s, r = Sheet(16, 16 * length), np.random.default_rng(seed)
    height = 16 * length
    for k, share in enumerate((.55, .93, .42, .76, .60)):
        x, long = 1.5 + k * 3.1 + r.random(), int(height * share * r.uniform(.94, 1.))
        phase = r.random() * 6
        for i in range(long):
            px = x + .9 * math.sin(i / 6 + phase)
            t = i / long
            s.put(px, height - 1 - i, THREAD[min(3, int(t * 3.4))])
            if i % 5 == 2 and t < .85:
                s.put(px + (1 if i % 2 else -1), height - 1 - i, THREAD[2])
        if share > .5:
            px = x + .9 * math.sin(long / 6 + phase)
            for d, (wide, tone) in enumerate(((2, 4), (2, 5), (1, 4))):
                for o in range(wide):
                    s.put(px + o, height - 1 - long - d, THREAD[tone])
    return s.picture()


def draw_all():
    """name to picture, for textures/block/ribben"""
    rock = corroded_rock()
    out = {
        'corroded_rock': picture(corroded_colours(rock)), 'soaked_rock': picture(soaked_rock(rock)), 'ribben_crust': picture(crust()), 'palestone': picture(palestone()),
        'palestone_rubble': picture(rubble()), 'ribben_moss_block': picture(moss()), 'ribben_crystal': crystal(), 'solid_ribben': solid(),
        'ribben_turf_top': picture(turf()), 'ribben_turf_side': picture(turf_side()), 'acidic_soil': picture(soil()),
        'ribbenwood_log': picture(bark()), 'ribbenwood_log_top': picture(rings()), 'ribben_leaves': leaves('leaf', 341), 'ember_leaves': leaves('ember', 351),
        'ribben_lites_still': liquid_still(), 'ribben_lites_flow': liquid_flow(), 'shard': shard_skin(), 'edge_moss': torn_edge('ribben_moss', 361),
        'ribben_grass': blades(16, 16, 8, 401, 14), 'ribben_grass_1': blades(16, 16, 7, 402, 12),
        'ember_fern': fern(16, 16, 5, 411, 14),
        'trumpet_cups': trumpets(16, 16, 421, [(6, -.45, 6, 4), (9, .5, 5, 4), (8, .05, 9, 5)]),
        'finger_bush': fingers(16, 16, 431, [(6, -.55, 9, .35, 1), (8, .05, 12, 0, 1), (9, .6, 9, -.35, 1)], 2),
        'giant_trumpets': trumpets(32, 32, 441, [(12, -.75, 11, 7), (20, .8, 10, 6), (14, -.32, 18, 9), (18, .38, 17, 8), (16, .02, 23, 9)]),
        'giant_trumpets_1': trumpets(32, 32, 442, [(12, -.85, 9, 6), (19, .6, 15, 8), (14, -.42, 20, 9), (17, .12, 13, 7)]),
        'giant_finger_bush': fingers(32, 32, 451, [(12, -.75, 17, .5, 2), (20, .75, 17, -.5, 2), (14, -.3, 23, .2, 2), (18, .32, 22, -.2, 2), (16, 0, 26, .05, 2)], 3),
        'giant_finger_bush_1': fingers(32, 32, 452, [(13, -.6, 20, .5, 2), (19, .85, 15, -.6, 1), (17, .25, 25, -.3, 2), (15, -.15, 15, .1, 1)], 3),
        'parasol_bush': parasols(32, 32, 461, [(12, -.7, 13, 9), (20, .75, 12, 9), (14, -.35, 20, 10), (18, .4, 18, 10), (16, .03, 25, 12)]),
        'parasol_bush_1': parasols(32, 32, 462, [(13, -.8, 10, 8), (19, .5, 16, 10), (15, -.28, 22, 11), (18, .8, 9, 7)]),
        'ribbon_fan': ribbons(32, 16, 471, 9, 15), 'ribbon_fan_1': ribbons(32, 16, 472, 8, 14),
    }
    out['tall_ribben_grass'], out['large_ember_fern'] = blades(16, 32, 8, 481, 31, seeds=True), fern(16, 32, 4, 491, 29, 4, .11, .55)
    for length in (1, 2, 3):
        tall = tendrils(length, 500 + length)
        for k in range(length):
            out['ribben_tendrils_%d_%d' % (length, k)] = tall.crop((0, 16 * k, 16, 16 * k + 16))
    return out


if __name__ == '__main__':
    import sys
    from PIL import Image
    pictures = draw_all()
    sheet, x, y, row = Image.new('RGBA', (1500, 1500), (70, 76, 82, 255)), 8, 8, 0
    for name, p in pictures.items():
        w, h = p.size
        if h > 4 * w:
            p, h = p.crop((0, 0, w, w * 4)), w * 4
        z = 6 if w <= 32 else 3
        p = p.convert('RGBA').resize((w * z, h * z), Image.NEAREST)
        if x + p.width > 1490:
            x, y, row = 8, y + row + 8, 0
        sheet.alpha_composite(p, (x, y))
        x, row = x + p.width + 8, max(row, p.height)
    sheet.save(sys.argv[1])
