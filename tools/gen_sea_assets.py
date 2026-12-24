#!/usr/bin/env python3
"""Textures, models, block states, loot tables and names of the sea and tundra life in NovigenSeaBlocks (own drawings, no copied art).

Run from the repo root: python3 tools/gen_sea_assets.py
Everything is drawn at 16 pixels to the block in the game's own style: few shades per colour, light from the top left, soft lumps of two or three pixels and
no outlines. Plants that sway get one frame per step with the rows shifted, stiff things stand still."""
import json, math, os, random
from PIL import Image

ROOT = os.path.join("novigen", "src", "main", "resources")
A = os.path.join(ROOT, "assets", "novigen")
TEX, ITEM = os.path.join(A, "textures", "block", "sea"), os.path.join(A, "textures", "item")
BS, MB, MI = os.path.join(A, "blockstates"), os.path.join(A, "models", "block"), os.path.join(A, "models", "item")
LT = os.path.join(ROOT, "data", "novigen", "loot_tables", "blocks")
for d in (TEX, ITEM, BS, MB, MI, LT):
    os.makedirs(d, exist_ok=True)


def rgb(h):
    return tuple(int(h[i:i + 2], 16) for i in (0, 2, 4))


def pal(*c):
    """a palette from dark to light"""
    return [rgb(x) for x in c]


class Pic:
    """a drawing in shades 0 (dark) to 1 (light) of a palette, painted back to front"""

    def __init__(self, seed, w=16, h=16):
        self.r = random.Random(seed)
        self.w, self.h = w, h
        self.px = {}

    def dot(self, x, y, p, v):
        x, y = int(math.floor(x)), int(math.floor(y))
        if 0 <= x < self.w and 0 <= y < self.h:
            i = max(0, min(len(p) - 1, int(v * len(p))))
            self.px[(x, y)] = p[i]

    def clear(self, x, y):
        self.px.pop((int(x), int(y)), None)

    def strand(self, x, y, length, lean, p, bend=0.0, wide=1, light=(0.25, 0.85), wave=0.0, phase=0.0):
        """a stalk or blade growing up from (x, y): `lean` pixels to the side by its tip, curling by `bend`; returns its points"""
        pts = []
        for i in range(int(length)):
            t = i / max(1.0, length - 1)
            cx = x + lean * t + bend * t * t + wave * math.sin(phase + t * 7.0) * t
            v = light[0] + (light[1] - light[0]) * t + self.r.uniform(-0.12, 0.12)
            n = wide if t < 0.75 else max(1, wide - 1)
            for k in range(n):
                self.dot(cx + k, y - i, p, v - 0.22 * k)
            pts.append((cx, y - i))
        return pts

    def blob(self, cx, cy, rx, ry, p, v=0.5, rough=0.16):
        """a lump lit from the top left"""
        for y in range(int(cy - ry - 1), int(cy + ry + 2)):
            for x in range(int(cx - rx - 1), int(cx + rx + 2)):
                dx, dy = (x + 0.5 - cx) / rx, (y + 0.5 - cy) / ry
                if dx * dx + dy * dy <= 1.0:
                    self.dot(x, y, p, v - 0.30 * dx - 0.38 * dy + self.r.uniform(-rough, rough))

    def image(self):
        im = Image.new("RGBA", (self.w, self.h), (0, 0, 0, 0))
        for (x, y), c in self.px.items():
            im.putpixel((x, y), c + (255,))
        return im


def save(name, im, sway=0.0, steps=16, time=3, hang=False):
    """writes a texture, as a swaying strip when `sway` (pixels at the free end) is not 0"""
    path = os.path.join(TEX, name + ".png")
    meta = path + ".mcmeta"
    if os.path.exists(meta):
        os.remove(meta)
    if not sway:
        im.save(path)
        return
    w, h = im.size
    strip = Image.new("RGBA", (w, h * steps), (0, 0, 0, 0))
    for s in range(steps):
        for y in range(h):
            free = (y / (h - 1.0)) if hang else 1.0 - y / (h - 1.0)
            if sway < 0:  # a part of something longer: every row moves the same way at its joint
                off = round(-sway * math.sin(2 * math.pi * (s / steps + y / h)))
            else:
                off = round(sway * free ** 1.3 * math.sin(2 * math.pi * s / steps + free * 1.6))
            strip.paste(im.crop((0, y, w, y + 1)), (off, s * h + y))
    strip.save(path)
    anim = {"frametime": time, "interpolate": True}
    if w != h:
        anim["width"], anim["height"] = w, h
    write(meta, {"animation": anim})


def write(path, data):
    with open(path, "w", newline="\n") as f:
        json.dump(data, f, indent=2)
        f.write("\n")


# ------------------------------------------------------------------------------------------------ ground

def full(name, p, seed, lumps, big=2.2, weights=None):
    """a block of soft lumps that tiles: every lump wraps round the edges"""
    r = random.Random(seed)
    g = [[0.45 + r.uniform(-0.1, 0.1) for _ in range(16)] for _ in range(16)]
    col = [[p for _ in range(16)] for _ in range(16)]
    for _ in range(lumps):
        q = r.choices(weights[0], weights[1])[0] if weights else p
        cx, cy, rx, ry, v = r.uniform(0, 16), r.uniform(0, 16), r.uniform(0.9, big), r.uniform(0.8, big * 0.8), r.uniform(0.35, 0.8)
        for y in range(-3, 4):
            for x in range(-3, 4):
                if (x / rx) ** 2 + (y / ry) ** 2 <= 1.0:
                    X, Y = int(cx + x) % 16, int(cy + y) % 16
                    g[Y][X] = v - 0.16 * x / rx - 0.24 * y / ry
                    col[Y][X] = q
                elif q is not p and (x / rx) ** 2 + ((y - 1) / ry) ** 2 <= 1.0:  # the shadow under a shell
                    X, Y = int(cx + x) % 16, int(cy + y) % 16
                    g[Y][X] *= 0.6
    im = Image.new("RGBA", (16, 16))
    for y in range(16):
        for x in range(16):
            q = col[y][x]
            im.putpixel((x, y), q[max(0, min(len(q) - 1, int(g[y][x] * len(q))))] + (255,))
    return im


SAND = pal("bda983", "cdba90", "dccb9f", "e6d8b0", "eee3c2")
SHELL = pal("b9a894", "d3c4b0", "e8dccb", "f5eee2")
PINK = pal("b57f72", "cd9a8b", "e0b5a6", "edcdbf")
GREY = pal("8f8a7e", "a7a294", "bdb9aa", "d1cebf")

save("coral_rubble", full("coral_rubble", SAND, 41, 46, 2.3, ([SAND, SHELL, PINK, GREY], [3, 5, 2, 3])))

# ------------------------------------------------------------------------------------------------ warm

SPONGES = {"violet": pal("4b2c57", "643b74", "804e92", "9f69b0", "c08fcc"), "yellow": pal("7a5a1c", "9d7826", "c09a35", "d9b84c", "efd77c"),
           "rose": pal("6d3140", "8e4353", "b05c69", "cc7c85", "e5a6a8")}


def sponge_side(p, seed, ribs=4):
    c = Pic(seed)
    for x in range(16):
        groove = 0.5 + 0.5 * math.cos(2 * math.pi * x / ribs)
        for y in range(16):
            c.dot(x, y, p, 0.26 + 0.34 * groove + 0.22 * (1 - y / 15.0) + c.r.uniform(-0.09, 0.09))
    for _ in range(12):
        c.dot(c.r.randrange(16), c.r.randrange(1, 16), p, 0.02)
    for x in range(16):
        c.dot(x, 0, p, 0.95)
    return c.image()


def sponge_top(p, seed, hole):
    c = Pic(seed)
    for y in range(16):
        for x in range(16):
            d = max(abs(x - 7.5), abs(y - 7.5))
            c.dot(x, y, p, (0.05 if d < hole - 1 else 0.18 if d < hole else 0.85 + c.r.uniform(-0.1, 0.1)))
    return c.image()


for i, (n, p) in enumerate(SPONGES.items()):
    save("tube_sponge_" + n, sponge_side(p, 100 + i))
    save("tube_sponge_" + n + "_top", sponge_top(p, 110 + i, 5.0))
BARREL = pal("562f27", "713f33", "8d5241", "a86a53", "c48b6f")
save("barrel_sponge", sponge_side(BARREL, 121, 3))
save("barrel_sponge_top", sponge_top(BARREL, 122, 5.6))

CLAM = pal("6e6455", "8a7f6c", "a89c86", "c4b9a2", "ddd4c0")
MANTLE = pal("123a52", "1d5a72", "2f7f8f", "4fa8a8", "8fd3c0")


def clam_shell():
    c = Pic(131)
    for x in range(16):
        rib = 0.5 + 0.5 * math.cos(2 * math.pi * x / 4.0)
        edge = 0 if rib > 0.6 else 2 if rib < 0.2 else 1  # the wavy lip
        for y in range(edge, 16):
            ring = 0.10 if (y - edge) % 4 == 3 else 0.0
            c.dot(x, y, CLAM, 0.28 + 0.42 * rib + 0.12 * (1 - y / 15.0) - ring + c.r.uniform(-0.07, 0.07))
    return c.image()


def clam_mantle():
    c = Pic(132)
    for y in range(16):
        for x in range(16):
            wave = math.sin(x * 1.57 + (0.8 if y < 8 else -0.8))
            mid = abs(y - 7.5) / 7.5
            c.dot(x, y, MANTLE, (0.06 if mid < 0.12 else 0.30 + 0.42 * mid) + 0.12 * wave + c.r.uniform(-0.10, 0.10))
    return c.image()


save("giant_clam", clam_shell())
save("giant_clam_mantle", clam_mantle())

STARS = {"orange": pal("8f3a17", "b04f1f", "cc6a2c", "e18a45", "f3b272"), "red": pal("5e1622", "7e2230", "9f3440", "bd4d54", "d97a78"),
         "ochre": pal("6f5524", "8f7132", "ac8d45", "c6aa62", "dfca8d")}


def star(p, seed, turn):
    c = Pic(seed)
    for arm in range(5):
        a = turn + arm * 2 * math.pi / 5
        for i in range(30):
            t = i / 29.0
            wide = 1.9 * (1 - t) + 0.55
            for k in range(-4, 5):
                o = k / 4.0 * wide
                x, y = 8 + math.cos(a) * t * 7.4 - math.sin(a) * o, 8 + math.sin(a) * t * 7.4 + math.cos(a) * o
                c.dot(x, y, p, 0.62 - 0.12 * t + (0.24 if abs(o) < 0.55 and i % 5 < 3 else 0.0) - (0.20 if o * (math.cos(a) - math.sin(a)) > 0.7 else 0.0))
    return c.image()


for i, (n, p) in enumerate(STARS.items()):
    save("starfish_" + n, star(p, 140 + i, [-1.57, -1.25, -1.9][i]))

URCHIN = pal("1d1226", "2e1d3b", "432b54", "5e4172", "80609a")


def urchin_body():
    c = Pic(151)
    for y in range(16):
        for x in range(16):
            c.dot(x, y, URCHIN, 0.32 + (0.25 if (x + (y // 3)) % 4 == 0 else 0.0) + 0.18 * (1 - y / 15.0) + c.r.uniform(-0.1, 0.1))
    return c.image()


def urchin_spikes():
    c = Pic(152)
    for i in range(26):
        a = i / 26.0 * 2 * math.pi + c.r.uniform(-0.1, 0.1)
        n = c.r.uniform(5.2, 7.8)
        for k in range(int(n * 2)):
            t = k / (n * 2)
            if t > 0.25:
                c.dot(8 + math.cos(a) * n * t, 8 + math.sin(a) * n * t, URCHIN, 0.25 + 0.65 * t)
    return c.image()


save("sea_urchin", urchin_body())
save("sea_urchin_spikes", urchin_spikes())

FEATHER = {"gold": pal("5b3b10", "80591b", "a87c2a", "cda144", "ecca78"), "red": pal("4c1218", "6f1e22", "963230", "bb5140", "dc815f")}


def feather_star(p, seed):
    c = Pic(seed)
    for i in range(9):
        lean = (i - 4) * 1.75
        pts = c.strand(7.5 + (i - 4) * 0.35, 15, 14 - abs(i - 4) * 0.9, lean * 0.55, p, bend=lean * 0.62, light=(0.15, 0.7))
        for j, (x, y) in enumerate(pts):
            if j > 3 and j % 2 == i % 2:  # pinnules on both sides of the arm
                c.dot(x - 1, y, p, 0.78 + c.r.uniform(-0.12, 0.12))
                c.dot(x + 1, y - 1, p, 0.62 + c.r.uniform(-0.12, 0.12))
    return c.image()


for i, (n, p) in enumerate(FEATHER.items()):
    save("feather_star_" + n, feather_star(p, 160 + i), sway=1.3, time=4)

# ------------------------------------------------------------------------------------------------ lukewarm

REDGRASS = pal("4a1519", "671f22", "87302d", "a8473a", "c9684e")


def red_seagrass(seed, tall):
    c = Pic(seed)
    for i in range(11):
        x = 1.5 + i * 1.3 + c.r.uniform(-0.6, 0.6)
        c.strand(x, 15, c.r.uniform(tall * 0.55, tall), c.r.uniform(-2.0, 2.0), REDGRASS, bend=c.r.uniform(-2.4, 2.4), wide=2 if i % 3 == 0 else 1, light=(0.08, 0.82))
    return c.image()


for i, tall in enumerate((14, 11, 15)):
    save("red_seagrass_%d" % i, red_seagrass(170 + i, tall), sway=1.6, time=3)

WHIPS = {"orange": pal("6d2f14", "91431d", "b65e2a", "d57f40", "eda766"), "plum": pal("3d1c33", "592a49", "783f62", "995b7d", "bc829c")}


def sea_whip(p, seed):
    c = Pic(seed)
    for x, n, lean, bend in ((5, 12, -3.0, 1.0), (7, 16, -0.6, 0.6), (9, 14, 2.0, 1.0), (10, 9, 3.0, 1.4), (6, 8, -3.2, -0.6)):
        for i, (px, py) in enumerate(c.strand(x, 15, n, lean, p, bend=bend, light=(0.2, 0.75))):
            if i % 2 and i > 2:  # polyps
                c.dot(px + (1 if i % 4 == 1 else -1), py, p, 0.92)
    return c.image()


for i, (n, p) in enumerate(WHIPS.items()):
    save("sea_whip_" + n, sea_whip(p, 180 + i), sway=1.2, time=4)

# ------------------------------------------------------------------------------------------------ ocean

KELP = pal("3a3d12", "50531b", "6c6c26", "8b8735", "a9a24a", "c5bd6a")


def kelp_blade(c, x, y, side, length, drop):
    """one ruffled blade hanging out from its float on the stem"""
    c.dot(x + side, y, KELP, 0.92)  # the float
    c.dot(x + side, y + 1, KELP, 0.70)
    for i in range(length):
        t = i / (length - 1.0)
        bx, by = x + side * (2 + i), y - 0.8 + drop * t * t
        wide = 1 + round(2.0 * math.sin(math.pi * min(1.0, t * 0.9 + 0.12)))
        for k in range(wide):
            ruffle = 0.14 if (i + k) % 3 == 0 else 0.0
            c.dot(bx, by + k, KELP, 0.72 - 0.17 * k - 0.16 * t + ruffle)


def giant_kelp(seed, head):
    """32 pixels wide, 24 of them on the plane, so the blades reach past the block"""
    c = Pic(seed, 32, 16)
    top = 3 if head else 0
    for y in range(top, 16):
        c.dot(12 + (1 if (y // 5) % 2 else 0), y, KELP, 0.30 + (0.2 if y % 3 == 0 else 0.0))
    for y, side in ((13, -1), (10, 1), (7, -1), (4, 1), (2 if head else 1, -1)):
        kelp_blade(c, 12.5, y, side, c.r.randint(7, 10), c.r.uniform(1.5, 4.5))
    if head:
        for i in range(5):
            c.dot(12 + i * 0.6, 3 - i * 0.7, KELP, 0.8)
            c.dot(13 + i * 0.8, 4 - i * 0.5, KELP, 0.6)
    return c.image()


save("giant_kelp", giant_kelp(191, True), sway=1.6, time=4)
for i in range(3):
    save("giant_kelp_plant_%d" % i, giant_kelp(192 + i, False), sway=-1.0, time=4)

WEED = pal("2f2a10", "443b16", "5d5120", "786a2d", "95863f")


def rockweed(seed):
    c = Pic(seed)

    def fork(x, y, a, n, depth):
        for i in range(n):
            x += math.cos(a) * 0.8
            y -= abs(math.sin(a)) * 0.9 + 0.1
            c.dot(x, y, WEED, 0.38 + 0.10 * (2 - depth) + c.r.uniform(-0.12, 0.12))
            if depth:
                c.dot(x + 1, y, WEED, 0.20 + 0.08 * (2 - depth))
        if depth:
            d = c.r.uniform(0.35, 0.6)
            fork(x, y, a + d, n, depth - 1)
            fork(x, y, a - d, n, depth - 1)
        else:
            c.dot(x, y, WEED, 0.95)  # the swollen tips
            c.dot(x, y - 1, WEED, 0.80)

    for x, a, n in ((4.5, 2.0, 3), (11, 1.15, 3), (7.5, 1.57, 4)):
        fork(x, 15, a, n, 2)
    return c.image()


for i in range(2):
    save("rockweed_%d" % i, rockweed(200 + i), sway=1.0, time=4)

PLUMOSE = {"white": pal("8f7f6f", "b3a390", "d2c6b4", "eae2d4", "fbf7ee"), "orange": pal("7c3414", "a14c1f", "c66c33", "e09354", "f3bd85")}


def plumose(p, seed):
    c = Pic(seed)
    for x, h, r in ((4.5, 7, 2.6), (10.5, 11, 3.6), (13.5, 5, 1.9)):
        base = 15
        for y in range(int(base - h), base + 1):
            for k in range(-1, 2 if r > 2 else 1):
                c.dot(x + k, y, p, 0.36 - 0.13 * k + 0.06 * (y % 2))
        c.blob(x + 0.3, base - h, r, r * 0.72, p, 0.78, 0.22)
        for i in range(int(r * 5)):  # the fringe of tentacles
            a = math.pi * (1.0 + i / (r * 5 - 1))
            c.dot(x + 0.3 + math.cos(a) * (r + 0.7), base - h + math.sin(a) * (r * 0.72 + 0.8), p, 0.95 if i % 2 else 0.62)
    return c.image()


for i, (n, p) in enumerate(PLUMOSE.items()):
    save("plumose_anemone_" + n, plumose(p, 210 + i), sway=0.8, time=5)

# ------------------------------------------------------------------------------------------------ cold

FINGERS = {"cream": pal("7d6a52", "a08b6d", "bfab8b", "d9c9ab", "eee3cb"), "pink": pal("6b3444", "8f4c5b", "b16b76", "cd8f95", "e6b8b8")}


def fingers(p, seed):
    c = Pic(seed)
    for x, h, w, lean in ((3, 6, 2, -0.6), (12, 7, 2, 0.8), (9, 11, 3, 0.8), (5, 9, 3, -0.9), (7, 7, 3, 0.0)):
        for i in range(h):
            t = i / (h - 1.0)
            n = w if t < 0.85 else max(1, w - 1)
            for k in range(n):
                c.dot(x + lean * t * 2 + k, 15 - i, p, 0.62 - 0.17 * k + 0.12 * t + c.r.uniform(-0.09, 0.09))
        for i in range(1, h, 2):  # polyps put out into the current
            c.dot(x + lean * i / h * 2 + (w if i % 4 == 1 else -1), 15 - i, p, 0.97)
    return c.image()


for i, (n, p) in enumerate(FINGERS.items()):
    save("dead_mans_fingers_" + n, fingers(p, 220 + i))

GLASS = pal("8fa3a8", "adc0c3", "c8d8d9", "e0ebea", "f6fbfa")


def glass_sponge(seed):
    """a vase of glass needles: a pale lattice with dark windows and an open rim"""
    c = Pic(seed)
    for x0, h, r0, r1 in ((8.0, 15, 1.2, 4.2), (2.6, 8, 0.7, 2.2), (13.2, 6, 0.6, 1.8)):
        for i in range(h):
            t = i / (h - 1.0)
            r = r0 + (r1 - r0) * math.sin(t * 1.9) ** 0.9 if t > 0.01 else r0
            y = 15 - i
            for x in range(int(x0 - r), int(math.ceil(x0 + r))):
                d = (x + 0.5 - x0) / max(r, 0.5)
                window = x % 2 == 0 and y % 2 == 0 and abs(d) < 0.8 and 0.12 < t < 0.92
                c.dot(x, y, GLASS, 0.06 if window or (t > 0.93 and abs(d) < 0.6) else 0.72 - 0.28 * d + c.r.uniform(-0.08, 0.08))
    return c.image()


for i in range(2):
    im = glass_sponge(230 + i)
    save("glass_sponge_%d" % i, im if i == 0 else im.transpose(Image.FLIP_LEFT_RIGHT))

PEN = pal("6b2f2a", "95483a", "bd6a50", "db9472", "f0c3a0")
GLOW = pal("5fb7a6", "9fe3cf", "d6fff0")


def sea_pen():
    c = Pic(241)
    for x0, h, r in ((9.0, 15, 4.2), (3.5, 10, 2.7)):
        for i in range(h):
            t = i / (h - 1.0)
            y = 15 - i
            c.dot(x0, y, PEN, 0.75)
            if t < 0.28:
                c.dot(x0 - 1, y, PEN, 0.45)
                continue
            w = r * math.sin(math.pi * min(1.0, (t - 0.28) / 0.72 * 0.86 + 0.12))
            for k in range(1, int(w) + 1):
                yy = y - k // 2
                if i % 2 == 0:
                    for s in (-1, 1):
                        c.dot(x0 + s * k, yy, PEN, 0.62 - 0.08 * k + (0.1 if s < 0 else -0.06))
                        if k == int(w):
                            c.dot(x0 + s * k, yy, GLOW, 0.4 + 0.5 * t)
    return c.image()


save("sea_pen", sea_pen(), sway=0.8, time=6)

TUBE = pal("8a8478", "aba597", "c9c4b5", "e3dfd2")
PLUME = pal("5f0e12", "88171a", "b2282a", "d34a43", "ec7c69")


def tube_worms(seed):
    c = Pic(seed)
    for i in range(7):
        x = 1.5 + i * 2.05 + c.r.uniform(-0.5, 0.5)
        h = c.r.randint(5, 11)
        lean = c.r.uniform(-1.4, 1.4)
        for k in range(h):
            for w in range(2):
                c.dot(x + lean * k / h + w, 15 - k, TUBE, 0.72 - 0.34 * w - (0.22 if k % 3 == 2 else 0.0))
        for k in range(c.r.randint(2, 4)):
            for w in range(-1 if k else 0, 3 if k else 2):
                c.dot(x + lean + w, 15 - h - k, PLUME, 0.75 - 0.16 * w - 0.08 * k + c.r.uniform(-0.1, 0.1))
    return c.image()


for i in range(2):
    save("tube_worms_%d" % i, tube_worms(250 + i))

# ------------------------------------------------------------------------------------------------ under the ice

SUGAR = pal("4b2f10", "694417", "8a5e22", "ab7d33", "c99d4c", "e0bf74")


def sugar_kelp(seed):
    """long blades with a crinkled middle and a pale ruffled hem, on short stalks"""
    c = Pic(seed)
    for x, h, w, lean, bend in ((11.5, 12, 4, 1.2, 1.2), (3.6, 13, 4, -0.8, -1.0), (7.6, 16, 5, 0.8, -1.2)):
        for i in range(h):
            t = i / (h - 1.0)
            cx = x + lean * t + bend * t * t + 0.5 * math.sin(i * 0.9)
            n = 1 if t < 0.16 else max(1, round(w * math.sin(math.pi * (0.14 + 0.76 * t)) ** 0.8))
            for k in range(n):
                hem = n > 2 and k in (0, n - 1)
                v = 0.86 if hem and (i + k) % 3 else 0.62 if hem else 0.30 + (0.16 if (i + k) % 3 == 0 else 0.0)
                c.dot(cx - n / 2.0 + k + 0.5, 15 - i, SUGAR, v - (0.14 if k == n - 1 else 0.0))
    return c.image()


for i in range(2):
    im = sugar_kelp(260 + i)
    save("sugar_kelp_%d" % i, im if i == 0 else im.transpose(Image.FLIP_LEFT_RIGHT), sway=1.5, time=4)

PARTS = {"single": (0, 1), "top_of_two": (0, 2), "tips_of_two": (1, 2), "top": (0, 3), "middle": (1, 3), "tips": (2, 3)}
ALGAE = pal("333c12", "4a551b", "667028", "868d3b", "a7aa58")
BRINE = pal("7fa3bf", "a5c4d8", "c8dfea", "e4f1f6", "f8fdff")


def algae_long():
    """the whole curtain, three blocks long; a part of it is a window of 16 rows"""
    c = Pic(271, 16, 48)
    for i in range(12):
        x = 0.8 + i * 1.28 + c.r.uniform(-0.5, 0.5)
        n = c.r.choice((14, 20, 27, 34, 41, 47))
        ph = c.r.uniform(0, 6)
        for y in range(n):
            t = y / 47.0
            c.dot(x + 1.1 * math.sin(ph + y * 0.21) * min(1.0, y / 8.0), y, ALGAE, 0.62 - 0.35 * t + c.r.uniform(-0.18, 0.18))
            if y < 7 and i % 2:
                c.dot(x + 1, y, ALGAE, 0.4)
    return c.image()


def brinicle_long():
    c = Pic(272, 16, 48)
    for y in range(48):
        t = y / 47.0
        r = 3.6 * (1 - t) ** 0.75 + 0.7 + 0.5 * math.sin(y * 0.8)
        cx = 7.6 + 0.8 * math.sin(y * 0.17)
        for x in range(int(cx - r), int(cx + r) + 1):
            d = (x + 0.5 - cx) / max(r, 0.6)
            c.dot(x, y, BRINE, 0.70 - 0.32 * d + (0.18 if (x * 3 + y * 5) % 7 == 0 else 0.0) - (0.16 if (x + y * 2) % 5 == 0 else 0.0))
    return c.image()


def parts(name, whole, sway):
    for part, (index, length) in PARTS.items():
        # a curtain of n blocks is the picture squeezed to n blocks, so it always tapers to its tips
        im = Image.new("RGBA", (16, 16 * length), (0, 0, 0, 0))
        for y in range(16 * length):
            im.paste(whole.crop((0, y * 3 // length, 16, y * 3 // length + 1)), (0, y))
        save("%s_%s" % (name, part), im.crop((0, 16 * index, 16, 16 * index + 16)), sway=sway, hang=True, time=5)


parts("ice_algae", algae_long(), -0.6)
parts("brinicle", brinicle_long(), 0.0)

# ------------------------------------------------------------------------------------------------ tundra

STALK = pal("3d4a24", "53622f", "6d7d3e", "8b9a53")
COTTON = pal("bdb7a6", "d8d4c6", "ecebe1", "fbfbf6")


def cotton_grass(seed):
    c = Pic(seed)
    for i in range(6):
        c.strand(3 + i * 1.8, 15, c.r.uniform(4, 8), c.r.uniform(-2, 2), STALK, light=(0.2, 0.9))
    for x, h, lean in ((4, 11, -1.5), (8, 13, 0.6), (11, 9, 1.8), (6, 8, -0.4)):
        px, py = c.strand(x, 15, h, lean, STALK, light=(0.3, 0.7))[-1]
        c.blob(px + 0.5, py - 0.6, 1.7, 1.5, COTTON, 0.72)
        c.dot(px, py + 1.4, COTTON, 0.35)
    return c.image()


for i in range(2):
    save("cotton_grass_%d" % i, cotton_grass(280 + i))

POPPY = {"yellow": pal("b3931f", "d2b533", "ead35a", "f8ec94"), "white": pal("b9b49a", "d8d4bd", "eeebda", "fdfcf3")}


def poppy(p, seed):
    c = Pic(seed)
    for i in range(7):
        c.strand(4 + i * 1.2, 15, c.r.uniform(2, 4.5), c.r.uniform(-2.5, 2.5), STALK, light=(0.2, 0.8))
    for x, h, lean in ((5, 8, -1.4), (10, 9, 1.4), (8, 6, 0.2)):
        px, py = c.strand(x, 15, h, lean, STALK, light=(0.35, 0.6))[-1]
        for dx, dy, v in ((-1, -1, 0.9), (0, -1, 0.75), (1, -1, 0.6), (-1, 0, 0.7), (0, 0, 0.5), (1, 0, 0.35), (-2, -1, 0.8), (2, -1, 0.5)):
            c.dot(px + dx, py + dy - 0.5, p, v)
    return c.image()


for i, (n, p) in enumerate(POPPY.items()):
    save("arctic_poppy_" + n, poppy(p, 290 + i))

LICHEN = pal("8f9478", "a9ae90", "c2c7a9", "d8dcc3", "ebeedc")


def lichen(seed):
    c = Pic(seed)
    for x, r in ((3.0, 2.6), (12.8, 2.5), (8.2, 3.6), (5.6, 2.2), (11.0, 2.0)):
        for i in range(int(r * 16)):
            a, d = c.r.uniform(0, math.pi), c.r.uniform(0.2, 1.0) * r
            c.dot(x + math.cos(a) * d, 15.5 - math.sin(a) * d * 1.15, LICHEN, 0.25 + 0.6 * d / r * math.sin(a) + c.r.uniform(-0.15, 0.2))
    return c.image()


for i in range(2):
    save("reindeer_lichen_%d" % i, lichen(300 + i))


# ================================================================================================ models, states, loot, names

def model(name, parent, textures, extra=None):
    m = {"parent": parent}
    if parent is None:
        del m["parent"]
    m["render_type"] = "minecraft:cutout"
    m["textures"] = textures
    if extra:
        m.update(extra)
    write(os.path.join(MB, name + ".json"), m)


def t(name):
    return "novigen:block/sea/" + name


def crosses(block, textures, turns=(0,), parent="minecraft:block/cross"):
    """a cross plant with a random picture per place"""
    out = []
    for i, tex in enumerate(textures):
        model("%s_%d" % (block, i), parent, {"cross": t(tex), "particle": t(tex)})
        for y in turns:
            out.append({"model": "novigen:block/%s_%d" % (block, i)} | ({"y": y} if y else {}))
    write(os.path.join(BS, block + ".json"), {"variants": {"": out if len(out) > 1 else out[0]}})


def item(name, texture=None, of_block=None):
    write(os.path.join(MI, name + ".json"), {"parent": of_block} if of_block else {"parent": "minecraft:item/generated", "textures": {"layer0": texture}})


def loot(name, drop=None):
    write(os.path.join(LT, name + ".json"), {"type": "minecraft:block", "pools": [{"rolls": 1, "entries": [{"type": "minecraft:item", "name": "novigen:" + (drop or name)}],
                                                                                "conditions": [{"condition": "minecraft:survives_explosion"}]}]})


def box(frm, to, faces, rotation=None, shade=True):
    e = {"from": frm, "to": to, "faces": faces}
    if rotation:
        e["rotation"] = rotation
    if not shade:
        e["shade"] = False
    return e


def sides(tex, uv, top=None, top_uv=None):
    f = {d: {"uv": uv, "texture": tex} for d in ("north", "south", "east", "west")}
    if top:
        f["up"] = {"uv": top_uv or [0, 0, 16, 16], "texture": top}
    return f


# the wide cross the blades of the giant kelp are drawn for: planes 24 pixels wide that reach out of the block
def plane(axis):
    e = {"from": [-4, 0, 8], "to": [20, 16, 8], "rotation": {"origin": [8, 8, 8], "axis": "y", "angle": 45, "rescale": False}, "shade": False,
         "faces": {"north": {"uv": [0, 0, 12, 16], "texture": "#cross"}, "south": {"uv": [12, 0, 0, 16], "texture": "#cross"}}}
    if axis:
        e["from"], e["to"] = [8, 0, -4], [8, 16, 20]
        e["faces"] = {"west": e["faces"]["north"], "east": e["faces"]["south"]}
    return e


write(os.path.join(MB, "wide_cross.json"), {"ambientocclusion": False, "elements": [plane(0), plane(1)]})

model("coral_rubble", "minecraft:block/cube_all", {"all": t("coral_rubble")})
write(os.path.join(BS, "coral_rubble.json"), {"variants": {"": [{"model": "novigen:block/coral_rubble"}, {"model": "novigen:block/coral_rubble", "y": 90},
                                                             {"model": "novigen:block/coral_rubble", "y": 180}, {"model": "novigen:block/coral_rubble", "y": 270}]}})
item("coral_rubble", of_block="novigen:block/coral_rubble")

variants = []
for n in SPONGES:
    side, top = "#side", "#top"
    model("tube_sponge_" + n, None, {"side": t("tube_sponge_" + n), "top": t("tube_sponge_" + n + "_top"), "particle": t("tube_sponge_" + n)}, {"ambientocclusion": False, "elements": [
        box([5, 0, 6], [10, 14, 11], sides(side, [5, 2, 10, 16], top), {"origin": [8, 0, 8], "axis": "z", "angle": 0}),
        box([1, 0, 3], [5, 9, 7], sides(side, [1, 0, 5, 9], top), {"origin": [3, 0, 5], "axis": "z", "angle": 22.5}),
        box([10, 0, 2], [14, 11, 6], sides(side, [9, 0, 13, 11], top), {"origin": [12, 0, 4], "axis": "z", "angle": -22.5}),
        box([10, 0, 10], [13, 6, 13], sides(side, [3, 0, 6, 6], top), {"origin": [11, 0, 11], "axis": "x", "angle": 22.5})]})
    variants += [{"model": "novigen:block/tube_sponge_" + n} | ({"y": y} if y else {}) for y in (0, 90, 180, 270)]
write(os.path.join(BS, "tube_sponge.json"), {"variants": {"": variants}})
item("tube_sponge", of_block="novigen:block/tube_sponge_violet")

model("barrel_sponge", None, {"side": t("barrel_sponge"), "top": t("barrel_sponge_top"), "particle": t("barrel_sponge")}, {"elements": [
    box([3.5, 0, 3.5], [12.5, 4, 12.5], sides("#side", [3.5, 12, 12.5, 16])), box([2, 4, 2], [14, 11, 14], sides("#side", [2, 5, 14, 12], "#top", [2, 2, 14, 14]) | {"down": {"uv": [2, 2, 14, 14], "texture": "#side"}}),
    box([3, 11, 3], [13, 15, 13], sides("#side", [3, 0, 13, 4], "#top"))]})
write(os.path.join(BS, "barrel_sponge.json"), {"variants": {"": [{"model": "novigen:block/barrel_sponge"}, {"model": "novigen:block/barrel_sponge", "y": 90}]}})
item("barrel_sponge", of_block="novigen:block/barrel_sponge")

lip = {"uv": [0, 0, 14, 8], "texture": "#shell"}
back = {"uv": [0, 0, 3, 8], "texture": "#shell"}
model("giant_clam", None, {"shell": t("giant_clam"), "mantle": t("giant_clam_mantle"), "particle": t("giant_clam")}, {"ambientocclusion": False, "elements": [
    box([1, 0, 4], [15, 8, 6], {"north": lip, "south": lip, "east": back, "west": back, "up": {"uv": [1, 0, 15, 2], "texture": "#shell"}}, {"origin": [8, 0, 6], "axis": "x", "angle": -22.5}),
    box([1, 0, 10], [15, 8, 12], {"north": lip, "south": lip, "east": back, "west": back, "up": {"uv": [1, 0, 15, 2], "texture": "#shell"}}, {"origin": [8, 0, 10], "axis": "x", "angle": 22.5}),
    box([1.5, 0, 5], [14.5, 5.5, 11], {"up": {"uv": [1, 3, 15, 13], "texture": "#mantle"}, "east": {"uv": [2, 8, 8, 13], "texture": "#shell"}, "west": {"uv": [2, 8, 8, 13], "texture": "#shell"}})]})
write(os.path.join(BS, "giant_clam.json"), {"variants": {"": [{"model": "novigen:block/giant_clam"} | ({"y": y} if y else {}) for y in (0, 90, 180, 270)]}})
item("giant_clam", of_block="novigen:block/giant_clam")

variants = []
for n in STARS:
    face = {"uv": [0, 0, 16, 16], "texture": "#star"}
    model("starfish_" + n, None, {"star": t("starfish_" + n), "particle": t("starfish_" + n)}, {"ambientocclusion": False, "elements": [
        box([2, 0.6, 2], [14, 0.6, 14], {"up": face, "down": face}), box([6, 0, 6], [10, 1.2, 10], {"up": {"uv": [5.4, 5.4, 10.6, 10.6], "texture": "#star"}})]})
    variants += [{"model": "novigen:block/starfish_" + n} | ({"y": y} if y else {}) for y in (0, 90, 180, 270)]
write(os.path.join(BS, "starfish.json"), {"variants": {"": variants}})
item("starfish", "novigen:block/sea/starfish_orange")

spikes = {"uv": [0, 0, 16, 16], "texture": "#spikes"}
model("sea_urchin", None, {"body": t("sea_urchin"), "spikes": t("sea_urchin_spikes"), "particle": t("sea_urchin")}, {"ambientocclusion": False, "elements": [
    box([6, 0, 6], [10, 3.5, 10], sides("#body", [6, 6, 10, 10], "#body", [6, 6, 10, 10])),
    box([3, -2.5, 8], [13, 7.5, 8], {"north": spikes, "south": spikes}, {"origin": [8, 2, 8], "axis": "y", "angle": 45}, False),
    box([8, -2.5, 3], [8, 7.5, 13], {"east": spikes, "west": spikes}, {"origin": [8, 2, 8], "axis": "y", "angle": 45}, False),
    box([3, 1.8, 3], [13, 1.8, 13], {"up": spikes, "down": spikes}, None, False)]})
write(os.path.join(BS, "sea_urchin.json"), {"variants": {"": [{"model": "novigen:block/sea_urchin"}, {"model": "novigen:block/sea_urchin", "y": 90}]}})
item("sea_urchin", "novigen:block/sea/sea_urchin_spikes")

crosses("feather_star", ["feather_star_" + n for n in FEATHER])
crosses("red_seagrass", ["red_seagrass_%d" % i for i in range(3)])
crosses("sea_whip", ["sea_whip_" + n for n in WHIPS])
crosses("giant_kelp", ["giant_kelp"], parent="novigen:block/wide_cross")
crosses("giant_kelp_plant", ["giant_kelp_plant_%d" % i for i in range(3)], turns=(0, 90), parent="novigen:block/wide_cross")
crosses("rockweed", ["rockweed_%d" % i for i in range(2)])
crosses("plumose_anemone", ["plumose_anemone_" + n for n in PLUMOSE])
crosses("dead_mans_fingers", ["dead_mans_fingers_" + n for n in FINGERS])
crosses("glass_sponge", ["glass_sponge_%d" % i for i in range(2)])
crosses("sea_pen", ["sea_pen"])
crosses("tube_worms", ["tube_worms_%d" % i for i in range(2)])
crosses("sugar_kelp", ["sugar_kelp_%d" % i for i in range(2)])
crosses("cotton_grass", ["cotton_grass_%d" % i for i in range(2)])
crosses("arctic_poppy", ["arctic_poppy_" + n for n in ("yellow", "yellow", "white")])
crosses("reindeer_lichen", ["reindeer_lichen_%d" % i for i in range(2)])
for b in ("ice_algae", "brinicle"):
    for p in PARTS:
        model("%s_%s" % (b, p), "minecraft:block/cross", {"cross": t("%s_%s" % (b, p))})
    write(os.path.join(BS, b + ".json"), {"variants": {"part=" + p: {"model": "novigen:block/%s_%s" % (b, p)} for p in PARTS}})

for b, tex in {"feather_star": "feather_star_gold", "red_seagrass": "red_seagrass_0", "sea_whip": "sea_whip_orange", "rockweed": "rockweed_0", "plumose_anemone": "plumose_anemone_white",
               "dead_mans_fingers": "dead_mans_fingers_cream", "glass_sponge": "glass_sponge_0", "sea_pen": "sea_pen", "tube_worms": "tube_worms_0", "sugar_kelp": "sugar_kelp_0",
               "ice_algae": "ice_algae_single", "brinicle": "brinicle_single", "cotton_grass": "cotton_grass_0", "arctic_poppy": "arctic_poppy_yellow",
               "reindeer_lichen": "reindeer_lichen_0"}.items():
    # items show the first frame, without the sway
    first = Image.open(os.path.join(TEX, tex + ".png")).crop((0, 0, 16, 16))
    first.save(os.path.join(ITEM, b + ".png"))
    item(b, "novigen:item/" + b)
giant_kelp(191, True).crop((4, 0, 20, 16)).save(os.path.join(ITEM, "giant_kelp.png"))
item("giant_kelp", "novigen:item/giant_kelp")

NAMES = {
    "coral_rubble": ("Coral Rubble", "Korallenschutt"), "tube_sponge": ("Tube Sponge", "Röhrenschwamm"), "barrel_sponge": ("Barrel Sponge", "Fassschwamm"),
    "giant_clam": ("Giant Clam", "Riesenmuschel"), "starfish": ("Starfish", "Seestern"), "sea_urchin": ("Sea Urchin", "Seeigel"), "feather_star": ("Feather Star", "Haarstern"),
    "red_seagrass": ("Red Seagrass", "Rotes Seegras"), "sea_whip": ("Sea Whip", "Seepeitsche"), "giant_kelp": ("Giant Kelp", "Riesentang"), "giant_kelp_plant": ("Giant Kelp", "Riesentang"),
    "rockweed": ("Rockweed", "Blasentang"), "plumose_anemone": ("Plumose Anemone", "Seenelke"), "dead_mans_fingers": ("Dead Man's Fingers", "Tote Mannshand"),
    "glass_sponge": ("Glass Sponge", "Glasschwamm"), "sea_pen": ("Sea Pen", "Seefeder"), "tube_worms": ("Tube Worms", "Röhrenwürmer"), "sugar_kelp": ("Sugar Kelp", "Zuckertang"),
    "ice_algae": ("Ice Algae", "Eisalgen"), "brinicle": ("Brinicle", "Brinikel"), "cotton_grass": ("Cotton Grass", "Wollgras"), "arctic_poppy": ("Arctic Poppy", "Arktischer Mohn"),
    "reindeer_lichen": ("Reindeer Lichen", "Rentierflechte")}
for b in NAMES:
    loot(b, "giant_kelp" if b == "giant_kelp_plant" else None)


def lang(code, column, more):
    path = os.path.join(A, "lang", code + ".json")
    with open(path, encoding="utf-8") as f:
        data = json.load(f)
    data.update({"block.novigen." + b: n[column] for b, n in NAMES.items()})
    data.update(more)
    with open(path, "w", encoding="utf-8", newline="\n") as f:
        json.dump(data, f, indent=2, ensure_ascii=False)
        f.write("\n")


lang("en_us", 0, {"biome.novigen.breakaway_ocean": "Breakaway Ocean", "biome.novigen.arctic_serene": "Arctic Serene", "biome.novigen.the_arctic": "The Arctic",
                  "biome.novigen.arctic_tundra": "Arctic Tundra"})
lang("de_de", 1, {"biome.novigen.breakaway_ocean": "Breakaway Ocean", "biome.novigen.arctic_serene": "Arctic Serene", "biome.novigen.the_arctic": "The Arctic",
                  "biome.novigen.arctic_tundra": "Arktische Tundra"})
