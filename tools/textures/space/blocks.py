#!/usr/bin/env python3
"""Ashfall Space block textures, 16 x 16 in the style of the game: few tones, flat shapes, no fine detail.
Run: python3 tools/textures/space/blocks.py <assets/ashfall_space/textures/block>"""
import sys, os, math
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from px import *
N = 16
R = lambda s: np.random.default_rng(s)
DUST = ramp("7c7c82 8f8f93 9f9fa1 adadad b9b8b6 c8c6c2"); MARE = ramp("3d3f48 4a4c55 565861 62646c 6e7077 7d7f85")
STONE = ramp("4f515a 5f616a 6c6e76 777981 83858c 92949a"); DEEPS = ramp("25262e 31333c 3b3d47 454852 50535d 5e616b")

def dust(seed, r, pits):
    """soft speckle and two or three small pits"""
    g = R(seed); n = noise(g, N, 5); v = np.full((N, N), 3.); v[n < .3] = 2; v[n > .74] = 4
    for _ in range(16): y, x = g.integers(0, N, 2); v[y, x] += g.choice((-1, 1))
    for x, y in pits:
        for dx, dy, t in ((0, 0, 1), (1, 0, 2), (0, 1, 2), (1, 1, 3), (2, 1, 4), (1, 2, 4)): v[(y + dy) % N, (x + dx) % N] = t
    return snap(np.clip(v, 1, 5), r)

def stone(seed, r):
    """flat streaks that lie over each other"""
    g = R(seed); v = np.full((N, N), 3.)
    for t, k in ((2, 13), (4, 11), (1, 5)):
        for _ in range(k):
            x, y = g.integers(0, N, 2); w = g.integers(2, 6)
            for i in range(w): v[y, (x + i) % N] = t
            if w > 3:
                for i in range(1, w - 1): v[(y + 1) % N, (x + i) % N] = t
    return snap(v, r)

def cobble(seed, r):
    g = R(seed); e, c, ox, oy = cells(g, N, 3, .7, 1.35); k = int(c.max()) + 1; t = g.choice((2.6, 3.2, 3.8), k)[c]
    v = np.where(e < 1.1, 0, np.where(ox + oy < -2.2, t + 1.4, np.where(ox + oy > 2.6, t - 1.2, t))); return snap(v, r)

def bricks(seed, r):
    v = stone(seed, r); g = R(seed); q = np.zeros((N, N)); n = noise(g, N, 6)
    for y in range(N):
        for x in range(N):
            X = (x + (8 if y >= 8 else 0)) % N; Y = y % 8; q[y, x] = 0 if Y == 7 or X == 15 else 5 if Y == 0 or X == 0 else 2 if Y == 6 or X == 14 else 3 + (n[y, x] > .7) - (n[y, x] < .25)
    return snap(q, r)

def polished(seed, r):
    n = noise(R(seed), N, 4); v = 3. + (n > .72) - (n < .25); v[0] = 5; v[:, 0] = 5; v[-1] = 1; v[:, -1] = 1; v[-1, 0] = v[0, -1] = 3; return snap(v, r)

def hull(kind):
    c = Cv(N)
    if kind == 'plating':
        c.plate(0, 0, 15, 15, HULL, 4, 1, 2)
        for i in range(1, 15): c.p(i, 7, HULL, 3); c.p(i, 8, HULL, 5)
        for x, y in ((2, 2), (13, 2), (2, 13), (13, 13)): c.p(x, y, HULL, 1)
    if kind == 'dark':
        c.plate(0, 0, 15, 15, DARK, 4, 1, 2)
        for i in range(1, 15): c.p(i, 7, DARK, 3); c.p(i, 8, DARK, 5)
        for x, y in ((2, 2), (13, 2), (2, 13), (13, 13)): c.p(x, y, DARK, 6)
    if kind == 'hazard':
        c.plate(0, 0, 15, 15, DARK, 4, 1, 2)
        for y in range(4, 12):
            for x in range(16): s = (x + y) % 8 < 4; c.p(x, y, GOLD if s else DARK, (4 if y < 11 else 3) if s else 1)
        for x in (2, 13): c.p(x, 2, DARK, 6); c.p(x, 13, DARK, 6)
    if kind == 'grate':
        c.plate(0, 0, 15, 15, DARK, 4, 1, 2)
        for y in range(2, 14):
            for x in range(2, 14):
                if (x - 2) % 4 < 3 and (y - 2) % 4 < 3: c.p(x, y, DARK, 1 if (y - 2) % 4 else 0)
    if kind == 'lamp':
        c.plate(0, 0, 15, 15, DARK, 4, 1, 2); c.rect(2, 2, 13, 13, DARK, 1); c.rect(3, 3, 12, 12, GOLD, 5); c.rect(4, 4, 11, 11, GOLD, 6); c.rect(6, 6, 9, 9, GOLD, 7)
        for i in range(3, 13): c.p(i, 3, GOLD, 6) ; c.p(i, 12, GOLD, 4); c.p(12, i, GOLD, 4)
    return c.a

def launch_pad():
    """48 x 48, one picture for the nine blocks: hazard rim, a ring and a grate for the flame"""
    c = Cv(48)
    for y in range(48):
        for x in range(48):
            e = min(x, y, 47 - x, 47 - y); d = math.hypot(x - 23.5, y - 23.5); bx, by = x % 16, y % 16
            r, t = DARK, 5 if bx == 0 or by == 0 else 3 if bx == 15 or by == 15 else 4
            if 17 <= d < 19: r, t = HULL, 5
            if d < 11: r, t = STEEL, 4 if (x + y) % 2 else 3
            if 10 <= d < 11.4: r, t = STEEL, 5 if x + y < 47 else 2
            if d < 10 and (x % 3 == 0 or y % 3 == 0): r, t = STEEL, 3
            elif d < 10: r, t = DARK, 1
            if e < 3: s = (x + y) % 8 < 4; r, t = (GOLD, 4) if s else (DARK, 1)
            if e == 0: t += 1 if x == 0 or y == 0 else -1
            if e == 3: r, t = DARK, 2
            c.p(x, y, r, t)
    return c.a

def pad_side():
    c = Cv(16); c.rect(0, 0, 15, 15, DARK, 3)
    for y in range(6):
        for x in range(16): s = (x + y) % 8 < 4; c.p(x, y, GOLD if s and y < 5 else DARK, (5 if y == 0 else 4) if s and y < 5 else 1)
    return c.a

BLOCKS = {
    'moon_regolith': lambda: dust(11, DUST, ((2, 3), (10, 9))), 'mare_regolith': lambda: dust(47, MARE, ((9, 2), (3, 10))), 'moon_rock': lambda: stone(21, STONE), 'moon_cobble': lambda: cobble(5, STONE), 'moon_bricks': lambda: bricks(8, STONE),
    'polished_moon_rock': lambda: polished(4, STONE), 'deep_moon_rock': lambda: stone(33, DEEPS), 'deep_moon_bricks': lambda: bricks(18, DEEPS),
    'hull_plating': lambda: hull('plating'), 'dark_hull_plating': lambda: hull('dark'), 'hazard_plating': lambda: hull('hazard'), 'hull_grate': lambda: hull('grate'), 'hull_lamp': lambda: hull('lamp'),
}

if __name__ == '__main__':
    out = sys.argv[1]; os.makedirs(out, exist_ok=True)
    for k, f in BLOCKS.items(): save(f(), f'{out}/{k}.png')
    p = launch_pad()
    for z in range(3):
        for x in range(3): save(p[z * 16:z * 16 + 16, x * 16:x * 16 + 16], f'{out}/launch_pad_{x}{z}.png')
    save(pad_side(), f'{out}/launch_pad_side.png')
