#!/usr/bin/env python3
"""Textures, models, block states, loot tables, tags and names of the ten corals in NovigenReefCorals, alive and dead (own drawings, no copied art).

Every kind has what the corals of the game have: a block, a coral, a fan and a wall fan, and the same four dead. The dead ones are the living drawings in grey.

Run from the repo root: python3 tools/gen_coral_kinds.py"""
from sea_art import *

KINDS = {  # palette from dark to light, English and German name
    "lace": (pal("3a2a82", "573fae", "785dcf", "a189e6", "d0bef9"), "Lace Coral", "Filigrankoralle"),
    "sun": (pal("8a2f0a", "b9480f", "e0681a", "f58f33", "ffc56e"), "Sun Coral", "Sonnenkoralle"),
    "lettuce": (pal("1f6a24", "34902c", "55b637", "86d84c", "c6f284"), "Lettuce Coral", "Salatkoralle"),
    "cactus": (pal("2b3911", "42551a", "5e7426", "829839", "b1c35b"), "Cactus Coral", "Kaktuskoralle"),
    "hammer": (pal("0b4a58", "126a78", "1d8b97", "3fb3b6", "8fe0d8"), "Hammer Coral", "Hammerkoralle"),
    "torch": (pal("12508f", "1b76bf", "2c9fe6", "5cc6f8", "b8edff"), "Torch Coral", "Fackelkoralle"),
    "leather": (pal("402a1f", "5d3e2d", "7e573f", "a37857", "cca882"), "Leather Coral", "Lederkoralle"),
    "ivory": (pal("8b8da5", "aeb1c5", "cdd0de", "e6e8f1", "ffffff"), "Ivory Coral", "Elfenbeinkoralle"),
    "black": (pal("0f0e17", "1b1925", "2a2737", "413c53", "675f7e"), "Black Coral", "Schwarze Koralle"),
    "frogspawn": (pal("1f5f52", "2f8069", "4aa383", "78c7a1", "b9e9c8"), "Frogspawn Coral", "Froschlaichkoralle"),
}
GREY = pal("55504b", "6f6963", "89837b", "a49d94", "c3bcb2")


# ------------------------------------------------------------------------------------------------ blocks: every one tiles

def tiled(p, seed, shade):
    """a block from a function of the place: shade(x, y, random) gives 0 (dark) to 1 (light)"""
    c = Pic(seed)
    for y in range(16):
        for x in range(16):
            c.dot(x, y, p, shade(x, y, c.r))
    return c.image()


def near(points, x, y):
    """the distances to the nearest and the second nearest of some points on the tile, and the nearest itself"""
    d = sorted((math.hypot((x - a + 8) % 16 - 8, (y - b + 8) % 16 - 8), i) for i, (a, b) in enumerate(points))
    return d[0][0], d[1][0], d[0][1]


def scatter(seed, n, apart):
    """points on the tile that keep their distance"""
    r, out = random.Random(seed), []
    for _ in range(4000):
        q = (r.uniform(0, 16), r.uniform(0, 16))
        if len(out) < n and all(math.hypot((q[0] - a + 8) % 16 - 8, (q[1] - b + 8) % 16 - 8) >= apart for a, b in out):
            out.append(q)
    return out


def block_lace(p, seed):
    at = scatter(seed, 13, 3.4)  # holes in a net of pale threads

    def shade(x, y, r):
        a, b, _ = near(at, x, y)
        return (0.74 if b - a < 0.9 else 0.16 + 0.12 * a) + r.uniform(-0.07, 0.07)
    return tiled(p, seed, shade)


def block_sun(p, seed):
    at = scatter(seed, 9, 4.6)  # open cups with a dark mouth

    def shade(x, y, r):
        a, b, i = near(at, x, y)
        rays = 0.10 if int(round(math.atan2(y - at[i][1], x - at[i][0]) * 8 / math.pi)) % 2 else 0.0
        return (0.18 if a < 0.8 else 0.80 - rays if a < 2.1 else 0.40 - 0.05 * (a - 2.1)) + r.uniform(-0.06, 0.06)
    return tiled(p, seed, shade)


def block_lettuce(p, seed):
    def shade(x, y, r):  # leaves edge to edge, each lit along its upper rim
        wave = y + 1.6 * math.sin(2 * math.pi * x / 16.0) + 0.9 * math.sin(4 * math.pi * x / 16.0 + 1.0)
        return (0.92, 0.66, 0.46, 0.20)[int(wave) % 4] + r.uniform(-0.07, 0.07)
    return tiled(p, seed, shade)


def block_cactus(p, seed):
    def shade(x, y, r):  # stout ribs with a pale spine now and then
        bend = x + 0.9 * math.sin(2 * math.pi * y / 16.0)
        rib = (0.24, 0.50, 0.62, 0.44)[int(bend) % 4]
        return (0.95 if int(bend) % 4 == 2 and (y + int(bend) // 4 * 2) % 5 == 0 else rib) + r.uniform(-0.07, 0.07)
    return tiled(p, seed, shade)


def block_hammer(p, seed):
    c = Pic(seed)
    for y in range(16):
        for x in range(16):
            c.dot(x, y, p, 0.30 + c.r.uniform(-0.08, 0.08))
    for k, (x, y) in enumerate(((1, 1), (9, 2), (5, 6), (13, 6), (1, 10), (9, 10), (5, 14), (13, 14))):  # anchors that lie on their sides by turns
        for i in range(-2, 3):
            a, b = (x + i, y - (1 if abs(i) < 2 else 0)) if k % 2 else (x + (1 if abs(i) < 2 else 0), y + i)
            c.dot(a % 16, b % 16, p, 0.86 - 0.10 * abs(i))
            c.dot((a + (0 if k % 2 else -1)) % 16, (b + (1 if k % 2 else 0)) % 16, p, 0.52)
    return c.image()


def block_torch(p, seed):
    r = random.Random(seed)
    tops = [r.randrange(8) for _ in range(16)]  # tentacles side by side, hanging down with glowing tips

    def shade(x, y, q):
        k = (y + tops[x]) % 8
        return (0.98 if k == 7 else 0.74 if k == 6 else 0.26 + 0.055 * k + 0.10 * (x % 2)) + q.uniform(-0.05, 0.05)
    return tiled(p, seed, shade)


def block_leather(p, seed):
    at = scatter(seed, 16, 3.0)  # smooth folds with small pores

    def shade(x, y, r):
        a, _, i = near(at, x, y)
        fold = 0.52 + 0.16 * math.sin(2 * math.pi * (x + 2 * math.sin(2 * math.pi * y / 16.0)) / 8.0)
        return (0.14 if a < 0.75 else 0.86 if a < 1.35 and i % 3 == 0 else fold) + r.uniform(-0.05, 0.05)
    return tiled(p, seed, shade)


def block_ivory(p, seed):
    at = scatter(seed, 20, 2.6)

    def shade(x, y, r):  # worn, faceted limestone, a star here and there
        a, b, i = near(at, x, y)
        return (0.30 if b - a < 0.35 else 0.96 if a < 0.6 and i % 2 else 0.56 + 0.05 * (i % 5)) + r.uniform(-0.05, 0.05)
    return tiled(p, seed, shade)


def block_black(p, seed):
    r = random.Random(seed)
    cracks = [r.uniform(0, 6.28) for _ in range(4)]  # wood-like, gnarled strands

    def shade(x, y, q):
        s = x + 1.3 * math.sin(2 * math.pi * y / 16.0 + cracks[(x // 4) % 4])
        return (0.10, 0.42, 0.72, 0.36)[int(s) % 4] + q.uniform(-0.14, 0.14)
    return tiled(p, seed, shade)


def block_frogspawn(p, seed):
    at = scatter(seed, 26, 2.4)  # crowded bubbles, each with a point of light

    def shade(x, y, r):
        a, b, i = near(at, x, y)
        dx, dy = (x + 0.5 - at[i][0] + 8) % 16 - 8, (y + 0.5 - at[i][1] + 8) % 16 - 8
        return 0.16 if b - a < 0.3 else max(0.2, min(0.98, 0.58 - 0.20 * dx - 0.24 * dy)) + r.uniform(-0.04, 0.04)
    return tiled(p, seed, shade)


# ------------------------------------------------------------------------------------------------ corals: they stand on the lower edge

def coral_lace(p, seed):
    c = Pic(seed)

    def fork(x, y, n, lean, v):
        for i in range(n):
            c.dot(x, y, p, v + c.r.uniform(-0.06, 0.06))
            x, y = x + lean * (0.55 if i % 2 else 1.0), y - 1
        if n > 2 and y > 0:
            fork(x, y, n - 1, lean - 0.75, v + 0.17)
            fork(x, y, n - 1, lean + 0.75, v + 0.17)
        else:
            c.dot(x, y, p, 0.98)
    for x, lean in ((7, -0.65), (8, 0.65), (7.5, 0.0)):
        fork(x, 15, 5, lean, 0.18)
    return c.image()


def coral_sun(p, seed):
    c = Pic(seed)
    for x, top, lean in ((7, 9, -4), (8, 10, 4), (7, 4, -1.6), (8, 5, 2.4)):  # flowers on short stalks, the lower ones behind
        c.strand(x, 15, 15 - top, lean, p, wide=2, light=(0.12, 0.42))
        cx, cy = x + lean, top
        for a in range(10):
            dx, dy = math.cos(a * math.pi / 5), math.sin(a * math.pi / 5)
            for k in range(1, 4 if a % 2 else 3):
                c.dot(cx + 0.5 + dx * k, cy + 0.5 + dy * k * 0.85, p, 0.52 + 0.15 * k)
        c.dot(cx, cy, p, 0.25)
        c.dot(cx + 1, cy, p, 0.30)
    return c.image()


def coral_lettuce(p, seed):
    c = Pic(seed)
    for cx, base, half, tall in ((8, 10, 5.0, 8), (4.5, 14, 4.6, 7), (11.5, 14, 4.6, 7), (8, 17, 5.4, 7)):  # curled leaves, one before the other
        for x in range(int(cx - half), int(cx + half) + 1):
            u = (x + 0.5 - cx) / half
            if abs(u) > 1:
                continue
            rim = base - tall * math.sqrt(1 - u * u * 0.75) + (0.9 if x % 3 == 0 else 0)
            for y in range(int(rim), int(base - 2.0 * u * u)):
                inside = y - int(rim)
                c.dot(x, y, p, (0.96 if inside == 0 else 0.70 if inside == 1 else 0.50 - 0.035 * inside) - (0.14 if x % 3 == 0 else 0) + c.r.uniform(-0.05, 0.05))
    return c.image()


def coral_cactus(p, seed):
    c = Pic(seed)
    for x, tall, wide in ((2, 7, 4), (10, 8, 4), (6, 13, 5)):  # ribbed columns with round heads
        for k in range(wide):
            cut = 1 if k in (0, wide - 1) else 0
            for i in range(tall - cut):
                spine = (i + k) % 4 == 1 and k % 2 == 1
                c.dot(x + k, 15 - i, p, (0.94 if spine else 0.30 + 0.24 * i / tall + (0.12 if k % 2 else 0.0) - 0.05 * k) + c.r.uniform(-0.04, 0.04))
    return c.image()


def coral_hammer(p, seed):
    c = Pic(seed)
    for x, tall, lean in ((6, 7, -4.0), (9, 7, 4.0), (6, 11, -2.2), (9, 10, 2.4), (7, 14, 0.0)):  # stalks that end in a bent bar
        pts = c.strand(x, 15, tall, lean, p, light=(0.14, 0.56))
        hx, hy = pts[-1]
        for i in range(-2, 3):
            c.dot(hx + i, hy + (1 if abs(i) == 2 else 0), p, 0.92 - 0.08 * (i + 2) * 0.5)
            if abs(i) < 2:
                c.dot(hx + i, hy + 1, p, 0.52)
    return c.image()


def coral_torch(p, seed):
    c = Pic(seed)
    c.blob(8, 14.6, 3.4, 2.0, p, 0.22)
    for x, tall, lean, bend in ((5, 6, -3.6, -0.8), (11, 6, 3.4, 0.8), (5, 10, -2.6, 1.6), (10, 10, 2.8, -1.4), (7, 13, -1.2, -0.8), (8, 12, 1.4, 1.0), (7, 15, 0.4, 0.0)):
        pts = c.strand(x, 14, tall, lean, p, bend=bend, light=(0.24, 0.62))
        tx, ty = pts[-1]
        for dx, dy in ((0, 0), (1, 0), (0, -1), (1, -1)):
            c.dot(tx + dx, ty + dy, p, 0.98 if dy else 0.80)
    return c.image()


def coral_leather(p, seed):
    c = Pic(seed)
    for cx, cap, half in ((4.5, 10, 4.2), (11.5, 9, 4.4), (8, 5, 5.6)):  # toadstools with a frilled brim
        for y in range(cap, 16):
            for x in range(int(cx - 1.2), int(cx + 1.8)):
                c.dot(x, y, p, 0.30 - 0.06 * (x - cx) + c.r.uniform(-0.04, 0.04))
        for x in range(int(cx - half), int(cx + half) + 1):
            u = (x + 0.5 - cx) / half
            if abs(u) > 1:
                continue
            top = cap - 2.4 * math.sqrt(1 - u * u)
            for y in range(int(math.floor(top)), cap + (2 if x % 2 else 1)):
                c.dot(x, y, p, (0.88 if y == int(math.floor(top)) else 0.62 if y < cap else 0.40) - 0.10 * u + c.r.uniform(-0.05, 0.05))
    return c.image()


def coral_ivory(p, seed):
    c = Pic(seed)

    def zig(x, y, n, side, v):  # crooked twigs with a bud at every bend
        for i in range(n):
            c.dot(x, y, p, v + c.r.uniform(-0.05, 0.05))
            if i % 3 == 2:
                c.dot(x - side, y, p, 0.98)
                side = -side
            x, y = x + side * 0.7, y - 1
        c.dot(x, y, p, 0.98)
    for x, n, side, v in ((7, 8, -1, 0.40), (9, 8, 1, 0.40), (4, 7, -1, 0.62), (12, 7, 1, 0.62), (8, 14, 1, 0.52)):
        zig(x, 15 if n != 7 else 10, n, side, v)
    for k in range(5):
        c.dot(4 + k * 0.8, 11 + k * 0.7, p, 0.34)
        c.dot(12 - k * 0.8, 11 + k * 0.7, p, 0.34)
    return c.image()


def coral_black(p, seed):
    c = Pic(seed)
    for x, tall, lean, bend in ((7, 9, -6.0, 0.8), (8, 9, 6.0, -0.8), (7, 13, -4.0, 0.6), (8, 13, 4.4, -0.8), (7, 15, -1.0, 0.6), (8, 14, 1.6, 0.8)):  # wiry sprays
        for i, (px, py) in enumerate(c.strand(x, 15, tall, lean, p, bend=bend, light=(0.10, 0.70))):
            if i > 3 and i % 3 == 0:
                side = -1 if lean < 0 else 1
                c.dot(px + side, py - 1, p, 0.72)
                c.dot(px + 2 * side, py - 2, p, 0.95)
    return c.image()


def coral_frogspawn(p, seed):
    c = Pic(seed)
    for x, tall, lean in ((6, 8, -3), (9, 8, 3), (7, 11, 0)):
        c.strand(x, 15, tall, lean, p, wide=2, light=(0.10, 0.36))
    for x, y, r in ((3.0, 10.0, 1.9), (13.0, 9.8, 1.9), (5.4, 12.0, 1.7), (10.8, 12.0, 1.7), (3.8, 6.4, 1.9), (12.2, 6.2, 1.9), (6.2, 8.6, 2.0), (9.9, 8.4, 2.0), (6.4, 3.6, 1.9), (10.0, 3.8, 1.9), (8.2, 5.8, 2.0)):
        c.blob(x, y, r, r, p, 0.56, 0.04)
        c.dot(x - 0.8, y - 0.9, p, 0.98)
    return c.image()


# ------------------------------------------------------------------------------------------------ fans: they spread upwards from the middle of the lower edge

def ray(c, p, angle, length, v0, v1, wide=1, bend=0.0):
    """one ray of a fan; 0 is straight up; returns its end"""
    x, y = 7.5, 15.5
    for i in range(int(length)):
        a = angle + bend * i / length
        c.dot(x, y, p, v0 + (v1 - v0) * i / length + c.r.uniform(-0.06, 0.06))
        if wide > 1:
            c.dot(x + 1, y, p, v0 + (v1 - v0) * i / length - 0.14)
        x, y = x + math.sin(a), y - math.cos(a)
    return x, y


def half_disc(c, p, reach, shade):
    for y in range(16):
        for x in range(16):
            dx, dy = x + 0.5 - 8, 16 - (y + 0.5)
            a, d = math.atan2(dx, dy), math.hypot(dx * 0.98, dy)
            if d <= reach(a):
                c.dot(x, y, p, shade(a, d, reach(a)) + c.r.uniform(-0.05, 0.05))


def fan_lace(p, seed):
    c = Pic(seed)
    for k in range(-5, 6):
        ray(c, p, k * 0.27, 12.5 + (k % 2) * 2 - abs(k) * 0.4, 0.20, 0.82)
    for d in (5, 8, 11):
        for i in range(46):
            a = -1.3 + 2.6 * i / 45
            if c.r.random() < 0.72:
                c.dot(7.5 + d * math.sin(a), 15.5 - d * math.cos(a), p, 0.40 + 0.045 * d)
    return c.image()


def fan_sun(p, seed):
    c = Pic(seed)
    for k in (-4, 4, -3, 3, -1, 1, -2, 2, 0):  # broad petals
        half, length = 0.13, 13.5 if k % 2 == 0 else 11.0
        for i in range(int(length * 2)):
            d = i / 2.0
            w = half * math.sin(math.pi * min(1.0, 0.25 + 0.75 * d / length)) * d
            for s in range(-3, 4):
                if abs(s) * 0.5 <= w:
                    a = k * 0.34
                    c.dot(7.5 + d * math.sin(a) + s * 0.5 * math.cos(a), 15.5 - d * math.cos(a) + s * 0.5 * math.sin(a), p, 0.22 + 0.70 * d / length - (0.18 if s == 0 else 0) + (0.05 if k % 2 == 0 else -0.08))
    return c.image()


def fan_lettuce(p, seed):
    c = Pic(seed)
    for size in (1.0, 0.70, 0.42):  # three frilled leaves on top of each other
        half_disc(c, p, lambda a: size * (13.2 + 1.1 * math.cos(a * 9)) * (1 - 0.10 * abs(a)),
                  lambda a, d, r: 0.98 if d > r - 1.1 else 0.72 if d > r - 2.2 else 0.36 + 0.22 * d / r - (0.12 if math.cos(a * 9) < -0.3 else 0.0))
    return c.image()


def fan_cactus(p, seed):
    c = Pic(seed)
    for k in (-2, 2, -1, 1, 0):  # thick ribbed fingers with round ends and pale spines
        a, length = k * 0.60, 13.0 if k % 2 == 0 else 11.5
        for i in range(int(length * 2)):
            d = i / 2.0
            w = 2.0 * min(1.0, 0.45 + d / 8.0) * math.sqrt(max(0.0, 1.0 - max(0.0, (d - length + 2.0) / 2.0) ** 2))
            for j in range(-5, 6):
                q = j * 0.45
                if abs(q) > w:
                    continue
                v = 0.96 if j == 0 and i % 6 == 4 else 0.20 if abs(q) > w - 0.5 and d < length - 1.5 else 0.44 + 0.24 * d / length - 0.05 * q
                c.dot(8 + d * math.sin(a) + q * math.cos(a), 15.9 - d * math.cos(a) + q * math.sin(a), p, v)
    return c.image()


def fan_hammer(p, seed):
    c = Pic(seed)
    for k in (-4, -2, 0, 2, 4, -3, -1, 1, 3):
        a = k * 0.33
        x, y = ray(c, p, a, 12 if k % 2 == 0 else 7.5, 0.16, 0.56)
        for s in (-1.6, -0.8, 0, 0.8, 1.6):  # the bar across the end
            c.dot(x + s * math.cos(a), y + s * math.sin(a), p, 0.92 - 0.06 * abs(s))
            c.dot(x - math.sin(a) + s * 0.7 * math.cos(a), y + math.cos(a) + s * 0.7 * math.sin(a), p, 0.54)
    return c.image()


def fan_torch(p, seed):
    c = Pic(seed)
    for k in range(-4, 5):
        x, y = ray(c, p, k * 0.33, 11 + (k % 2) * 2.4, 0.22, 0.66, wide=2, bend=0.22 if k < 0 else -0.22 if k else 0.1)
        for dx, dy in ((0, 0), (1, 0), (0, 1), (1, 1)):
            c.dot(x + dx, y + dy, p, 0.98 if not dy else 0.82)
    return c.image()


def fan_leather(p, seed):
    c = Pic(seed)
    half_disc(c, p, lambda a: 12.2 + 1.3 * math.cos(a * 11),  # one broad folded skin with a pale hem
              lambda a, d, r: 0.92 if d > r - 1.2 else 0.72 if d > r - 2.3 else (0.30 if math.cos(a * 11) < -0.35 else 0.56) + 0.08 * d / r - 0.10 * (d < 3))
    return c.image()


def fan_ivory(p, seed):
    c = Pic(seed)
    for k in range(-4, 5):
        a = k * 0.34
        x, y = ray(c, p, a, 9.5, 0.36, 0.72)
        for s in (-0.38, 0.38):  # every ray forks
            for i in range(4 if k % 2 else 5):
                c.dot(x + i * math.sin(a + s), y - i * math.cos(a + s), p, 0.78 + 0.06 * i)
    return c.image()


def fan_black(p, seed):
    c = Pic(seed)
    for k in range(-5, 6):
        a = k * 0.28 + c.r.uniform(-0.06, 0.06)
        x, y = ray(c, p, a, 13.5 - (abs(k) % 3) * 1.8, 0.14, 0.72, bend=c.r.uniform(-0.3, 0.3))
        c.dot(x, y, p, 0.96)
        c.dot(7.5 + 8 * math.sin(a + 0.12), 15.5 - 8 * math.cos(a + 0.12), p, 0.62)
    return c.image()


def fan_frogspawn(p, seed):
    c = Pic(seed)
    for k in range(-3, 4):
        ray(c, p, k * 0.42, 10, 0.12, 0.34)
    for d, n in ((4.5, 3), (8.0, 5), (11.8, 7)):
        for i in range(n):
            a = (i - (n - 1) / 2.0) * 2.7 / n
            x, y = 8 + d * math.sin(a), 16 - d * math.cos(a)
            c.blob(x, y, 1.8, 1.8, p, 0.56, 0.04)
            c.dot(x - 0.8, y - 0.9, p, 0.98)
    return c.image()


# ------------------------------------------------------------------------------------------------ files

def variants(name, v):
    write(os.path.join(BS, name + ".json"), {"variants": v})


def silk(name, otherwise=None):
    """as the game's corals: whole only with silk touch; a block without it is dead"""
    touch = {"condition": "minecraft:match_tool", "predicate": {"enchantments": [{"enchantment": "minecraft:silk_touch", "levels": {"min": 1}}]}}
    pool = {"rolls": 1, "entries": [{"type": "minecraft:item", "name": "novigen:" + name}], "conditions": [touch]}
    if otherwise:
        pool = {"rolls": 1, "entries": [{"type": "minecraft:alternatives", "children": [
            {"type": "minecraft:item", "name": "novigen:" + name, "conditions": [touch]},
            {"type": "minecraft:item", "name": "novigen:" + otherwise, "conditions": [{"condition": "minecraft:survives_explosion"}]}]}]}
    return {"type": "minecraft:block", "pools": [pool]}


def add_tag(kind, path, values):
    """adds what is missing to a tag of the game"""
    path = os.path.join(ROOT, "data", "minecraft", "tags", kind, path + ".json")
    os.makedirs(os.path.dirname(path), exist_ok=True)
    data = {"replace": False, "values": []}
    if os.path.exists(path):
        with open(path, encoding="utf-8") as f:
            data = json.load(f)
    there = {v if isinstance(v, str) else v["id"] for v in data["values"]}
    data["values"] += [v for v in values if v not in there]
    write(path, data)


names, solid, plants, fans, walls, all_blocks = {}, [], [], [], [], []
for i, (kind, (living, english, german)) in enumerate(KINDS.items()):
    for dead in (False, True):
        p, pre, seed = GREY if dead else living, "dead_" if dead else "", 3100 + i  # one seed: the dead coral is the same drawing
        block, coral, fan, wall = (pre + kind + end for end in ("_coral_block", "_coral", "_coral_fan", "_coral_wall_fan"))
        for name, draw in ((block, "block_"), (coral, "coral_"), (fan, "fan_")):
            save(name, globals()[draw + kind](p, seed))
        model(block, "minecraft:block/cube_all", {"all": t(block)})
        model(coral, "minecraft:block/cross", {"cross": t(coral)})
        model(fan, "minecraft:block/coral_fan", {"fan": t(fan)})
        model(wall, "minecraft:block/coral_wall_fan", {"fan": t(fan)})
        for name in (block, coral, fan):
            variants(name, {"": {"model": "novigen:block/" + name}})
        variants(wall, {"facing=" + d: {"model": "novigen:block/" + wall} | ({"y": y} if y else {}) for d, y in (("north", 0), ("east", 90), ("south", 180), ("west", 270))})
        item(block, of_block="novigen:block/" + block)
        item(coral, t(coral))
        item(fan, t(fan))
        if dead:
            loot(block)
        else:
            write(os.path.join(LT, block + ".json"), silk(block, "dead_" + block))
        for name, drop in ((coral, coral), (fan, fan), (wall, fan)):
            write(os.path.join(LT, name + ".json"), silk(drop))
        en, de = ("Dead " + english, "Abgestorbene " + german) if dead else (english, german)
        names |= {block: (en + " Block", "Abgestorbener " + german + "nblock" if dead else german + "nblock"), coral: (en, de), fan: (en + " Fan", "Abgestorbener " + german + "nfächer" if dead else german + "nfächer"),
                  wall: (en + " Wall Fan", "Abgestorbener " + german + "n-Wandfächer" if dead else german + "n-Wandfächer")}
        all_blocks += ["novigen:" + n for n in (block, coral, fan, wall)]
        if not dead:
            solid.append("novigen:" + block)
            plants.append("novigen:" + coral)
            fans.append("novigen:" + fan)
            walls.append("novigen:" + wall)

names["black_coral_block"] = ("Black Coral Block", "Schwarzer Korallenblock")
names["black_coral_fan"] = ("Black Coral Fan", "Schwarzer Korallenfächer")
names["black_coral_wall_fan"] = ("Black Coral Wall Fan", "Schwarzer Korallen-Wandfächer")
names["dead_black_coral_block"] = ("Dead Black Coral Block", "Abgestorbener schwarzer Korallenblock")
names["dead_black_coral"] = ("Dead Black Coral", "Abgestorbene schwarze Koralle")
names["dead_black_coral_fan"] = ("Dead Black Coral Fan", "Abgestorbener schwarzer Korallenfächer")
names["dead_black_coral_wall_fan"] = ("Dead Black Coral Wall Fan", "Abgestorbener schwarzer Korallen-Wandfächer")

add_tag("blocks", "coral_blocks", solid)
add_tag("blocks", "coral_plants", plants)
add_tag("blocks", "corals", fans)  # holds #coral_plants already
add_tag("blocks", "wall_corals", walls)
add_tag("blocks", "mineable/pickaxe", all_blocks)

for code, column in (("en_us", 0), ("de_de", 1)):
    path = os.path.join(A, "lang", code + ".json")
    with open(path, encoding="utf-8") as f:
        data = json.load(f)
    data.update({"block.novigen." + b: n[column] for b, n in names.items()})
    with open(path, "w", encoding="utf-8", newline="\n") as f:
        json.dump(data, f, indent=2, ensure_ascii=False)
        f.write("\n")
