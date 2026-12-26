#!/usr/bin/env python3
"""Draws the textures of Novigen's sulfur caves: sulfur, cinnabar and what is cut from them, sulfur crystals, the blue flame and the Sulfur Cube. Used by tools/gen_sulfur_cave_assets.py.

Same rules as the ice and rock caves (ice_cave_textures.py, whose brushes are used here): the blocks look like the game's own, soft patches of about five close colours. Minecraft 26.2 has
sulfur caves too; its pictures are not used, everything here is drawn from the seeds below.
"""
import numpy as np

import ice_cave_textures as brush
from ice_cave_textures import _hex, lumps, noise, picture, tones

# dark to light
brush.PALETTES.update({
    'sulfur': _hex('a8963f', 'b9a748', 'c9b955', 'd6c966', 'e6dd86'),
    'cinnabar': _hex('6c2c30', '7f363a', '924246', 'a35252', 'b96d67'),
    'potent': _hex('a7a02c', 'c0bb36', 'd3d046', 'e3e25c', 'f3f58c'),
    'crystal': _hex('9a7d12', 'c4a41d', 'e2c935', 'f2e25a', 'faf190', 'fffccc'),
    'flame': _hex('1c2c86', '2a4dc4', '3f7bea', '7cb4fb', 'd5efff'),
    'jelly': _hex('b7ad55', 'cdc566', 'ddd879', 'ebe892', 'f8f7bd'),
    'core': _hex('9c7d33', 'b5953f', 'c9ac4e', 'd9c063'),
})
WIDE = 64
SHARES = (13, 26, 32, 21, 8)


def sulfur():
    """crumbly crust, laid down in thin flat layers, four blocks wide and high"""
    return tones(lumps(WIDE, 4.4, 2.6, 41, own=.5, grain=.4) + .22 * noise(WIDE, 9, 12, 42), 'sulfur', SHARES)


def cinnabar():
    """red ore with a lean to its grain, four blocks wide and high"""
    return tones(lumps(WIDE, 5.0, 2.8, 51, -.6, own=.55, light=.4, grain=.35) + .2 * noise(WIDE, 8, 8, 52), 'cinnabar', SHARES)


def tile(palette, seed):
    return lumps(16, 4.6, 2.2, seed, own=.35, light=.3, dome=.35, grain=.25), palette


def framed(palette, seed, frames):
    """a smooth face whose rectangles (x0, y0, x1, y1, exclusive) have a light edge at the top left and a dark one at the bottom right"""
    values, palette = tile(palette, seed)
    out = tones(values, palette, (6, 30, 38, 22, 4)).astype(int)
    colours = brush.PALETTES[palette].astype(int)
    dark = (colours[0] * .74).astype(int)
    for x0, y0, x1, y1 in frames:
        out[y1 - 1, x0:x1], out[y0:y1, x1 - 1] = colours[0], colours[0]
        out[y0, x0:x1 - 1], out[y0:y1 - 1, x0] = colours[4], colours[4]
        out[y1 - 1, x1 - 1] = dark
    return out, colours, dark


def polished(palette, seed):
    return framed(palette, seed, [(0, 0, 16, 16)])[0]


def bricks(palette, seed):
    out, colours, dark = framed(palette, seed, [(0, 0, 15, 7), (0, 8, 7, 15), (8, 8, 15, 15)])
    out[7], out[15], out[0:7, 15], out[8:15, 7], out[8:15, 15] = dark, dark, dark, dark, dark
    return out


def chiseled(palette, seed, sign):
    """the smooth face with a sign cut into it: # is the cut, + its lit lower edge"""
    out, colours, dark = framed(palette, seed, [(0, 0, 16, 16)])
    for y, row in enumerate(sign):
        for x, c in enumerate(row):
            if c == '#':
                out[y + 2, x + 2] = dark
            elif c == '+':
                out[y + 2, x + 2] = colours[4]
            elif c == 'o':
                out[y + 2, x + 2] = colours[0]
    return out


# a crystal of sulfur (two pyramids) and a drop of quicksilver
CRYSTAL = """
.....##.....
....#oo#....
...#o++o#...
..#oo++oo#..
.#ooo++ooo#.
############
.++++##++++.
..#oo++oo#..
...#o++o#...
....#oo#....
.....##.....
......+.....
""".split()
DROP = """
.....##.....
.....##.....
....#oo#....
....#oo#....
...#oooo#...
..#oo++oo#..
.#oo+oooo#+.
.#oo+oooo#+.
.#oooooo#+..
..######+...
...+++++....
............
""".split()


def flames(frames=16):
    """blue fire, one picture under the other; the tongues rise and fall and the last picture leads back to the first"""
    colours = brush.PALETTES['flame']
    r = np.random.default_rng(5)
    phase, speed, tall = r.random(16) * 6.28, r.integers(1, 4, 16), 5.5 + 5 * r.random(16)
    x = np.arange(16)
    shape = np.clip(1.25 - ((x - 7.5) / 8) ** 2 * 1.35, 0, 1)
    out = np.zeros((16 * frames, 16, 4), np.uint8)
    for f in range(frames):
        t = 6.2832 * f / frames
        top = shape * (tall + 2.6 * np.sin(phase + speed * t) + 1.3 * np.sin(2 * phase + 4 * t))
        top = .25 * np.roll(top, 1) + .5 * top + .25 * np.roll(top, -1)
        for c in range(16):
            for up in range(int(max(0, round(top[c])))):
                part = up / top[c]
                tone = 4 if part < .16 else 3 if part < .4 else 2 if part < .68 else 1 if part < .88 else 0
                out[16 * f + 15 - up, c] = (*colours[tone], 255)
    return picture(out[..., :3], out[..., 3])


def cube():
    """the Sulfur Cube in the layout of a slime (64 x 32): the see-through jelly, the core in it, the eyes and the mouth"""
    rgb, alpha = np.zeros((32, 64, 3), np.uint8), np.zeros((32, 64), np.uint8)

    def put(x, y, w, h, palette, seed, a, shares):
        rgb[y:y + h, x:x + w] = tones(lumps(64, 3.2, 2.8, seed, own=.4, grain=.3), palette, shares)[:h, :w]
        alpha[y:y + h, x:x + w] = a
    jelly, core = (8, 24, 36, 24, 8), (15, 35, 33, 17)
    put(8, 0, 16, 8, 'jelly', 61, 150, jelly)
    put(0, 8, 32, 8, 'jelly', 62, 150, jelly)
    # every side of the jelly gets a rim, so the cube reads as one body
    dark, light = brush.PALETTES['jelly'][0], brush.PALETTES['jelly'][4]
    for x, y in ((8, 0), (16, 0), (0, 8), (8, 8), (16, 8), (24, 8)):
        rgb[y + 7, x:x + 8], rgb[y:y + 8, x + 7] = dark, dark
        rgb[y, x:x + 8], rgb[y:y + 8, x] = light, light
        alpha[y, x:x + 8] = alpha[y + 7, x:x + 8] = alpha[y:y + 8, x] = alpha[y:y + 8, x + 7] = 205
    put(6, 16, 12, 6, 'core', 63, 255, core)
    put(0, 22, 24, 6, 'core', 64, 255, core)
    for y in (0, 4):
        rgb[y:y + 4, 32:40], alpha[y:y + 4, 32:40] = (70, 50, 26), 255
        rgb[y + 2, 34] = (240, 236, 170)  # a glint in the front of the eye
    rgb[8:10, 32:36], alpha[8:10, 32:36] = (92, 66, 32), 255
    return picture(rgb, alpha)


BUCKET = """
................
.....KKKKKK.....
....KJJjjJJK....
...KJjlljjjJK...
..WKjljjjjjJKW..
..WKjEEjjEEjKW..
..WKjEEjjEEjKW..
..WWKJjjmmjJKWW.
..WgWWWWWWWWWgd.
..WggGGGGGGggdd.
...WgGGGGGGgdd..
...WgGGGGGggdd..
...WggGGGGgdd...
....WgGGGggdd...
.....ddddddd....
................
""".split()
IN_BUCKET = {'K': '9c7d33', 'J': 'cdc566', 'j': 'ebe892', 'l': 'fdfcd9', 'E': '4c3518', 'm': '7d5a2b', 'W': 'e8e8e8', 'g': 'c6c6c6', 'G': 'a8a8a8', 'd': '6b6b6b'}


def bucket():
    rgb, alpha = np.zeros((16, 16, 3), np.uint8), np.zeros((16, 16), bool)
    for y, row in enumerate(BUCKET):
        for x, c in enumerate(row[:16]):
            if c != '.':
                rgb[y, x], alpha[y, x] = _hex(IN_BUCKET[c])[0], True
    return picture(rgb, alpha)


def draw_all():
    """texture name to picture"""
    t = {}
    for name, rgb in (('sulfur', sulfur()), ('cinnabar', cinnabar())):
        n = WIDE // 16  # the block shown where the position is not known is the most ordinary one, as in ice_cave_textures.spreads
        tiles = rgb.astype(float).reshape(n, 16, n, 16, 3)
        off = np.abs(tiles.mean((1, 3)) - rgb.mean((0, 1))).sum(-1) + np.abs(tiles.std((1, 3)) - rgb.astype(float).std((0, 1))).sum(-1)
        row, column = np.unravel_index(off.argmin(), off.shape)
        rgb = np.roll(rgb, (-16 * row, -16 * column), (0, 1))
        t[name] = picture(rgb)
        t[name + '_particle'] = picture(rgb[:16, :16])
    for name, seed, sign in (('sulfur', 71, CRYSTAL), ('cinnabar', 81, DROP)):
        t['polished_' + name] = picture(polished(name, seed))
        t[name + '_bricks'] = picture(bricks(name, seed + 1))
        t['chiseled_' + name] = picture(chiseled(name, seed + 2, sign))
    t['potent_sulfur'] = picture(tones(lumps(16, 3.6, 2.8, 91, own=.6, dome=.7, grain=.3), 'potent', (12, 24, 30, 23, 11)))
    t['sulfur_crystal'] = brush.skin('crystal', 95, (12, 22, 26, 20, 13, 7))
    t['blue_flame'] = flames()
    return t
