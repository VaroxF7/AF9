#!/usr/bin/env python3
"""The tier 1 rocket of Ashfall Space: mesh (own small JSON format, read by RocketMesh.java) and its 128 x 128 texture, 16 pixels a block like the game's own
blocks: an eight-sided hull and fins made of boxes. Our own design. Run: python3 tools/textures/space/rocket.py <assets/ashfall_space>
Units: pixels (1/16 block) in the code, blocks in the file; origin on the ground in the middle, +z = front."""
import sys, os, math, json
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from px import *
S = 128; W = 96; SIDE = 12        # eight sides of 12 pixels; the front side is pixels 36..47
HULL_H = 72; NOSE_H = 32

def texture():
    c = Cv(S)
    def wall(y0, h, f):
        for y in range(h):
            for x in range(W):
                r, t = f(x, y); k = x % SIDE; c.p(x, y0 + y, r, t + (k == 0) - (k == SIDE - 1))
    def hull(x, y):
        if y < 3: return DARK, 4 if y else 5
        if y in (26, 48): return HULL, 3
        if 52 <= y < 57: return EMBER, 4 if y < 56 else 3
        if y >= 64: return DARK, 4 if y > 64 else 5
        return HULL, 5
    wall(0, HULL_H, hull)
    for cx in (36, 84):                                                                     # round window, front and back
        for y in range(8):
            for x in range(8):
                d = math.hypot(x - 3.5, y - 3.5)
                if d < 4.3: c.p(cx + 2 + x, 10 + y, DARK, 3 if d > 3 else 1); 
                if d <= 2.6: c.p(cx + 2 + x, 10 + y, GLASS, 6 if x + y in (5, 6) else 4)
    c.rect(37, 28, 46, 46, DARK, 3); c.rect(38, 29, 45, 45, HULL, 4); c.rect(38, 29, 45, 29, HULL, 6); c.rect(43, 36, 44, 39, DARK, 3); c.rect(39, 31, 44, 32, EMBER, 4)   # hatch
    for y in (30, 42): c.rect(36, y, 37, y + 1, DARK, 5)
    for y in range(18, 25, 2): c.rect(62, y, 69, y, DARK, 4); c.rect(14, y, 21, y, DARK, 4)          # vents
    wall(HULL_H, NOSE_H, lambda x, y: (EMBER, 4) if y < 20 else (DARK, 4) if y < 22 else (HULL, 5))
    for y in range(12):                                                                     # engine bell, and its glowing inside
        for x in range(64): c.p(x, 104 + y, STEEL if y < 9 else GOLD, (4 if x % 4 else 5) - (x % 4 == 3) - (y in (4, 8)))
        for x in range(32): c.p(64 + x, 104 + y, EMBER if y < 6 else DARK, 2 if y < 6 else 1)
    c.rect(96, 0, 127, 63, EMBER, 4)                                                         # fins
    for y in range(64):
        for x in range(96, 128): c.p(x, y, EMBER, 4 - (y % 16 == 15) + (y % 16 == 0))
    c.rect(96, 64, 111, 79, DARK, 4); c.rect(112, 64, 127, 79, STEEL, 4); c.rect(96, 80, 111, 95, HULL, 5)
    return c.a

class Mesh:
    def __init__(s): s.q = []
    def quad(s, pts, uvs, nrm=None):
        p = np.array(pts, float) / 16
        if nrm is None: n = np.cross(p[1] - p[0], p[2] - p[0]) + np.cross(p[2] - p[0], p[3] - p[0]); nrm = n / np.linalg.norm(n)
        s.q.append([[round(float(v), 5) for v in (*p[i], uvs[i][0] / S, uvs[i][1] / S, *nrm)] for i in range(4)])
    def ring(s, h0, y0, h1, y1, uv, inner=False):
        """eight flat sides from half width h0 at y0 to h1 at y1; uv = (x, y of the top, width of a side, height)"""
        u, v, w, h = uv; k0 = h0 / math.cos(math.pi / 8); k1 = h1 / math.cos(math.pi / 8)
        for k in range(8):
            a = math.pi / 2 + (k - 3.5) * math.pi / 4 + math.pi / 8; b = a - math.pi / 4          # side 3 looks at +z
            P = lambda r, an, y: (r * math.cos(an), y, r * math.sin(an)); x = u + k * w
            a, b = a * -1 + math.pi, b * -1 + math.pi
            q = [P(k0, a, y0), P(k0, b, y0), P(k1, b, y1), P(k1, a, y1)]; t = [(x, v + h), (x + w, v + h), (x + w, v), (x, v)]
            n = np.cross(np.array(q[1]) - q[0], np.array(q[2]) - q[0]); mid = np.array(q[0]) + q[1]
            if (n[0] * mid[0] + n[2] * mid[2] < 0) != inner: q = q[::-1]; t = t[::-1]
            s.quad(q, t)
    def box(s, a, b, uv, rot=0):
        """box with 16 pixels a block on every side, cut from the picture at uv"""
        x0, y0, z0 = a; x1, y1, z1 = b; u, v = uv; ca, sa = math.cos(rot), math.sin(rot); T = lambda p: (p[0] * ca - p[2] * sa, p[1], p[0] * sa + p[2] * ca)
        t = lambda w, h: [(u, v + h), (u + w, v + h), (u + w, v), (u, v)]; X, Y, Z = x1 - x0, y1 - y0, z1 - z0
        for f, uvs in (([(x0, y0, z1), (x1, y0, z1), (x1, y1, z1), (x0, y1, z1)], t(X, Y)), ([(x1, y0, z0), (x0, y0, z0), (x0, y1, z0), (x1, y1, z0)], t(X, Y)), ([(x1, y0, z1), (x1, y0, z0), (x1, y1, z0), (x1, y1, z1)], t(Z, Y)),
                       ([(x0, y0, z0), (x0, y0, z1), (x0, y1, z1), (x0, y1, z0)], t(Z, Y)), ([(x0, y1, z1), (x1, y1, z1), (x1, y1, z0), (x0, y1, z0)], t(X, Z)), ([(x0, y0, z0), (x1, y0, z0), (x1, y0, z1), (x0, y0, z1)], t(X, Z))):
            s.quad([T(p) for p in f], uvs)

def mesh():
    m = Mesh(); H = SIDE / 2 / math.tan(math.pi / 8)          # 14.5 pixels from the middle to a side
    m.ring(H, 20, H, 92, (0, 0, SIDE, HULL_H)); m.ring(.01, 20, H, 20, (0, 70, SIDE, 2), True)
    y = 92; v = HULL_H + NOSE_H; h0 = H
    for h1, dy in ((12.5, 10), (9.5, 9), (5.5, 8), (2, 5)): m.ring(h0, y, h1, y + dy, (0, v - dy, SIDE, dy)); y += dy; v -= dy; h0 = h1
    m.ring(2, y, .01, y, (0, HULL_H, SIDE, 1)); m.box((-.5, y, -.5), (.5, y + 10, .5), (112, 64))
    m.ring(9, 4, 5, 16, (0, 104, 8, 12)); m.ring(8.5, 4, 4, 16, (64, 104, 4, 12), True); m.ring(5, 16, 5, 20, (0, 104, 8, 4))
    for k in range(4):
        a = math.pi / 4 + k * math.pi / 2
        m.box((13, 36, -1), (17, 48, 1), (96, 0), a); m.box((13, 24, -1), (22, 36, 1), (96, 16), a); m.box((13, 14, -1), (27, 24, 1), (96, 32), a); m.box((20, 3, -1), (29, 14, 1), (96, 48), a)
        m.box((21, 0, -2), (29, 3, 2), (96, 64), a)
    return m

if __name__ == '__main__':
    out = sys.argv[1]; os.makedirs(out + '/textures/entity', exist_ok=True); os.makedirs(out + '/rocket_meshes', exist_ok=True)
    save(texture(), out + '/textures/entity/rocket_t1.png'); json.dump({'quads': mesh().q}, open(out + '/rocket_meshes/rocket_t1.json', 'w'), separators=(',', ':'))
