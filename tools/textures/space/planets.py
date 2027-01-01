"""Pictures of the sun and the planets: shaded balls in pixel art, for the planet map and the sky. Our own work.
usage: planets.py <assets/ashfall_space/textures>"""
import sys, os
import numpy as np
from px import *

SUN = ramp("7a1f0a b23a0c dd6212 f58c20 ffb63c ffd968 fff0a8 fffbe6")
SEA = ramp("050b1c 0a1b3a 12305e 1b4a86 2a6bab 4a93c9 86bfe0 c6e4f0")
LAND = ramp("0b1a12 16301c 274c26 3f6b2f 638a3c 8fa656 b9be7c dcd9a8")
DRY = ramp("21150d 3e2a19 604428 83623a a5834f c3a46c ddc592 f0e2be")
SNOW = ramp("2a3346 4b5a72 74859c 9daec0 c1ced9 dce5ea eff4f5 ffffff")
CLOUD = ramp("20283a 3d4a61 66768d 95a4b6 bfcad4 dfe5e9 f4f6f6 ffffff")
MARE = ramp("15161d 23242d 343640 474a53 5b5e66 72757b 8d8f93 a8a9ab")
BALL = ramp("1d1e27 33343f 4f505a 6e6e76 8e8e92 aeadac ccc9c4 e6e3db")

def sphere(n, r):
    c = (n - 1) / 2; Y, X = np.mgrid[0:n, 0:n]; x = (X - c) / r; y = (Y - c) / r; d = x * x + y * y
    z = np.sqrt(np.clip(1 - d, 0, 1)); return x, y, z, d <= 1

def field(rng, x, y, z, scale, octaves=4):
    """smooth noise on the ball itself, so that it bends towards the rim"""
    out = np.zeros_like(x); amp = 1; tot = 0
    for o in range(octaves):
        s = scale * 2 ** o; g = rng.random((24, 24, 24)); p = [(q * s + 11.3) % 24 for q in (x, y, z)]
        i = [q.astype(int) % 24 for q in p]; f = [q - np.floor(q) for q in p]; f = [q * q * (3 - 2 * q) for q in f]; j = [(q + 1) % 24 for q in i]
        v = 0
        for a in (0, 1):
            for b in (0, 1):
                for c in (0, 1):
                    w = (f[0] if a else 1 - f[0]) * (f[1] if b else 1 - f[1]) * (f[2] if c else 1 - f[2])
                    v = v + w * g[(j if a else i)[0], (j if b else i)[1], (j if c else i)[2]]
        out += amp * v; tot += amp; amp *= .5
    return out / tot

def put(layers, mask):
    """layers: (mask, tone, ramp) painted one over the other"""
    n = mask.shape[0]; a = np.zeros((n, n, 4))
    for m, t, r in layers:
        q = snap(np.broadcast_to(t, (n, n)), r); k = m & mask; a[k] = q[k]
    return a

def earth(n, seed=12):
    rng = np.random.default_rng(seed); x, y, z, m = sphere(n, n / 2 - .5); lit = np.clip(.18 + .95 * (-.5 * x - .5 * y + .72 * z), 0, 1)
    h = field(rng, x, y, z, 1.9); dry = field(rng, x, y, z, 1.6, 3); cl = field(rng, x * .8 + y * .25, y * 2.2, z, 2.6)
    shore = np.abs(h - .5) < .018; lat = np.abs(y + (h - .5) * .35)
    return put([(m, .4 + lit * 4.4 - (h < .42) * .8, SEA), (shore & (h < .5), 1.6 + lit * 4.4, SEA), (h >= .5, .6 + lit * 4.6 + (h - .55) * 7, LAND),
                ((h >= .5) & (dry > .53) & (lat < .5), .6 + lit * 4.8 + (h - .55) * 6, DRY), (lat > .83, 1 + lit * 6, SNOW), (cl > .575, 1 + lit * 6 - (cl < .6) * 1, CLOUD)], m)

def moon(n, seed=5):
    rng = np.random.default_rng(seed); x, y, z, m = sphere(n, n / 2 - .5); lit = np.clip(.16 + .95 * (-.5 * x - .5 * y + .72 * z), 0, 1)
    h = field(rng, x, y, z, 1.5, 3); g = field(rng, x, y, z, 5, 3); t = lit * 6.2 + (g - .5) * 2.4; mare = h < .46
    for k in range(int(5 + n / 7)):
        v = rng.normal(size=3); v[2] = abs(v[2]) + .25; v /= np.linalg.norm(v); r = (.05 + .17 * rng.random() ** 2) * (1.5 if n < 40 else 1)
        d = np.sqrt((x - v[0]) ** 2 + (y - v[1]) ** 2 + (z - v[2]) ** 2) / r; side = (x - v[0] + y - v[1]) / r
        t = np.where(d < .8, t + np.clip(side, -1, 1) * 1.5 - .5, np.where(d < 1.1, t - np.clip(side, -1, 1) * 1.3 + .3, t))
    return put([(m, t, BALL), (mare, t - .3, MARE)], m)

def sun_map(n):
    """the sun of the map: a ball of fire with a stepped corona"""
    rng = np.random.default_rng(3); x, y, z, m = sphere(n, n * .34); d = np.sqrt(x * x + y * y); ang = np.arctan2(y, x)
    g = field(rng, x, y, z, 3.2); a = put([(m, 3.1 + z * 3.2 + (g - .5) * 5, SUN)], m)
    flare = 1.16 + .1 * np.sin(ang * 7 + 1) + .07 * np.sin(ang * 13) ; halo = ~m & (d < flare); a[halo, :3] = SUN[3]; a[halo, 3] = 150
    halo = ~m & (d >= flare) & (d < flare + .16); a[halo, :3] = SUN[2]; a[halo, 3] = 70
    return a

def sun_sky(n):
    """the sun in a sky without air: small, white and hard, with four thin rays. Drawn with the additive sky pipeline, so black is nothing."""
    c = (n - 1) / 2; Y, X = np.mgrid[0:n, 0:n]; dx = np.abs(X - c); dy = np.abs(Y - c); d = np.hypot(dx, dy); a = np.zeros((n, n, 4)); a[..., 3] = 255
    glow = np.clip(1 - d / (n * .46), 0, 1) ** 2.4; a[..., :3] = np.rint(glow[..., None] * 9) / 9 * np.array([150, 118, 74])
    ray = np.clip(1 - np.maximum(dx, dy) / (n * .48), 0, 1) ** 1.6 * (np.minimum(dx, dy) < 1); a[..., :3] = np.maximum(a[..., :3], np.rint(ray[..., None] * 8) / 8 * np.array([235, 205, 160]))
    a[d < n * .15, :3] = (255, 226, 160); a[d < n * .13, :3] = (255, 252, 240); return a

if __name__ == '__main__':
    out = sys.argv[1]
    for sub in ('planet', 'environment'): os.makedirs(f'{out}/{sub}', exist_ok=True)
    save(sun_map(32), f'{out}/planet/sun.png'); save(earth(32), f'{out}/planet/earth.png'); save(moon(16), f'{out}/planet/moon.png')
    save(earth(32), f'{out}/environment/earth.png'); save(sun_sky(32), f'{out}/environment/sun.png')
