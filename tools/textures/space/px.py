"""Pixel-art helpers for the Ashfall Space textures: everything is drawn from height maps, lit from the top left and snapped to short
hue-shifted colour ramps, so that the result has clean clusters of colour and no random static. All pixels are our own work."""
import numpy as np
from PIL import Image

def hexc(h): return np.array([int(h[i:i + 2], 16) for i in (0, 2, 4)], float)
def ramp(s): return np.array([hexc(h) for h in s.split()])

MOON = ramp("3b3c48 50515d 676872 7f7f86 97969a adabab c4c1bd d8d5cf")
ROCK = ramp("25262f 363743 484a56 5c5e69 72747c 888a8f a1a2a4 babab8")
DEEP = ramp("14141b 1e1f29 2a2c38 383b48 484c59 5b606c 717680 8b9097")
HULL = ramp("4a4d5a 6d717c 8f9399 adb0b1 c6c7c4 d9d8d1 e9e7de f7f4ea")
DARK = ramp("0e0f14 181a21 23262f 30343f 3f4450 515764 697080 878e9c")
EMBER = ramp("3d0f0c 6b1c0f 9e3213 cf5218 ee7a22 fba13c ffc768 ffe6a4")
STEEL = ramp("1d212b 313744 485160 616c7c 7f8b99 a0abb5 c3ccd1 e6ebeb")
GLASS = ramp("06141c 0b2632 12404f 1d6270 2f8b93 55b8b5 93ded1 dbfbef")
GOLD = ramp("3a2210 63401a 946522 c08f33 e0b74c f3d775 fdefad fffbe0")
CLOTH = ramp("5a5c66 7d8086 9ea0a2 bababa d0cfcb e1dfd8 efece3 fbf9f0")
RUBBER = ramp("101116 1a1c22 262930 343840 444952 575d67 6f757f 8c929b")
ROSE = ramp("2c1622 47233a 66354f 874b64 a7667a c38893 dbaeb1 efd5d1")

def noise(rng, n, cells, oct=1):
    """tileable smooth noise in 0..1, n x n"""
    out = np.zeros((n, n)); amp = 1; tot = 0
    for o in range(oct):
        c = cells * 2 ** o; g = rng.random((c, c)); t = np.arange(n) * c / n
        i = t.astype(int); f = t - i; f = f * f * (3 - 2 * f); j = (i + 1) % c; i %= c
        a = g[np.ix_(i, i)] * (1 - f)[None] + g[np.ix_(i, j)] * f[None]
        b = g[np.ix_(j, i)] * (1 - f)[None] + g[np.ix_(j, j)] * f[None]
        out += amp * (a * (1 - f)[:, None] + b * f[:, None]); tot += amp; amp *= .5
    out /= tot; return (out - out.min()) / (out.max() - out.min())

def cells(rng, n, grid, jitter=.8, aspect=1.0):
    """tileable voronoi: (edge distance, cell id, offset x, offset y)"""
    gx = grid; gy = max(1, int(round(grid * aspect)))
    pts = np.array([((i + .5 + (rng.random() - .5) * jitter) / gx * n, (j + .5 + (rng.random() - .5) * jitter) / gy * n) for j in range(gy) for i in range(gx)])
    Y, X = np.mgrid[0:n, 0:n] + .5
    d = []; ox = []; oy = []
    for p in pts:
        dx = (X - p[0] + n / 2) % n - n / 2; dy = (Y - p[1] + n / 2) % n - n / 2
        d.append(np.hypot(dx, dy)); ox.append(dx); oy.append(dy)
    d = np.array(d); o = np.argsort(d, 0); f1 = np.take_along_axis(d, o[:1], 0)[0]; f2 = np.take_along_axis(d, o[1:2], 0)[0]
    return f2 - f1, o[0], np.take_along_axis(np.array(ox), o[:1], 0)[0], np.take_along_axis(np.array(oy), o[:1], 0)[0]

def light(h, k=1.0):
    """slope light from the top left, wraps round the tile"""
    return k * ((h - np.roll(h, 1, 0)) + (h - np.roll(h, 1, 1)) - (np.roll(h, -1, 0) - h) * 0 )

def snap(v, r):
    """v = ramp position (float) -> RGBA"""
    i = np.clip(np.rint(v), 0, len(r) - 1).astype(int)
    return np.dstack([r[i], np.full(v.shape, 255.)])

def clean(v):
    """removes lone pixels: a pixel none of whose 4 neighbours shares its tone takes the most common neighbour tone"""
    q = np.rint(v).astype(int); nb = np.stack([np.roll(q, s, a) for s, a in ((1, 0), (-1, 0), (1, 1), (-1, 1))])
    lone = (nb != q).all(0); med = np.sort(nb, 0)[1]; return np.where(lone, med, q).astype(float)

def save(a, path): img(a).save(path)
def img(a): return Image.fromarray(np.clip(np.rint(a), 0, 255).astype('uint8'), 'RGBA')

class Cv:
    """canvas for drawn things: every cell holds a ramp and a tone"""
    def __init__(s, w, h=None): s.w = w; s.h = h or w; s.a = np.zeros((s.h, s.w, 4))
    def p(s, x, y, r, t):
        if 0 <= x < s.w and 0 <= y < s.h: s.a[y, x, :3] = r[int(max(0, min(len(r) - 1, t)))]; s.a[y, x, 3] = 255
    def rect(s, x0, y0, x1, y1, r, t):
        for y in range(y0, y1 + 1):
            for x in range(x0, x1 + 1): s.p(x, y, r, t)
    def plate(s, x0, y0, x1, y1, r, t, hi=2, lo=2):
        """raised plate: lit top and left edge, dark bottom and right edge"""
        s.rect(x0, y0, x1, y1, r, t)
        for x in range(x0, x1 + 1): s.p(x, y0, r, t + hi); s.p(x, y1, r, t - lo)
        for y in range(y0, y1 + 1): s.p(x0, y, r, t + hi - 1); s.p(x1, y, r, t - lo)
        s.p(x1, y0, r, t); s.p(x0, y1, r, t)
    def bolt(s, x, y, r, t):
        s.p(x, y, r, t + 2); s.p(x + 1, y, r, t); s.p(x, y + 1, r, t); s.p(x + 1, y + 1, r, t - 3)
    def paste(s, a, x, y): h, w = a.shape[:2]; s.a[y:y + h, x:x + w] = a
