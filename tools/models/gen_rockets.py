#!/usr/bin/env python3
"""Generates the four AF9 rocket models (.obj/.mtl + 256x256 texture), inspired by the Galaxy Space tier 4-6 rockets
(silhouettes only, all geometry and pixels are our own). Run: python3 -I tools/models/gen_rockets.py <assets/af9 dir>
Units: Blender-style, rocket base at y=0, +y up, like the Galaxy Space models (about 10-15 tall, 3-5 wide)."""
import math, sys, os, random
from PIL import Image, ImageDraw

T = 64  # tile size in px; texture = 4x4 tiles = 256x256
TILES = {n: (i % 4, i // 4) for i, n in enumerate(
    ["white", "grey", "dark", "accent", "accent2", "metal", "nozzle", "fin_a", "fin_b", "stripe", "truss", "glass", "warn", "copper", "flame", "plate"])}

class Mesh:
    def __init__(s): s.v = []; s.vt = []; s.f = []
    def uv(s, tile, u, v):
        tx, ty = TILES[tile]; e = 0.5 / (4 * T)
        U = (tx + min(max(u, 0), 1)) / 4; V = 1 - (ty + min(max(v, 0), 1)) / 4
        return (min(max(U, tx / 4 + e), (tx + 1) / 4 - e), min(max(V, 1 - (ty + 1) / 4 + e), 1 - ty / 4 - e))
    def quad(s, pts, uvs, tile):  # pts counter-clockwise seen from outside
        base = len(s.v); bt = len(s.vt)
        s.v += pts; s.vt += [s.uv(tile, *q) for q in uvs]
        s.f.append(([base + i for i in range(len(pts))], [bt + i for i in range(len(pts))]))
    def lathe(s, prof, segs, tile, cx=0.0, cz=0.0, rot=0.0, vrange=(0, 1)):
        """prof: [(radius, y)...] bottom to top; surface of revolution around the y axis at (cx,cz)."""
        ys = [p[1] for p in prof]; y0, y1 = ys[0], ys[-1]; span = (y1 - y0) or 1
        for i in range(len(prof) - 1):
            (r0, ya), (r1, yb) = prof[i], prof[i + 1]
            va = vrange[0] + (vrange[1] - vrange[0]) * (1 - (ya - y0) / span); vb = vrange[0] + (vrange[1] - vrange[0]) * (1 - (yb - y0) / span)
            for j in range(segs):
                a0 = rot + 2 * math.pi * j / segs; a1 = rot + 2 * math.pi * (j + 1) / segs
                p = lambda r, y, a: (cx + r * math.cos(a), y, cz + r * math.sin(a))
                pts = [p(r0, ya, a1), p(r0, ya, a0), p(r1, yb, a0), p(r1, yb, a1)]
                if r1 == 0: pts = [pts[0], pts[1], pts[2]]
                if r0 == 0: pts = [pts[1], pts[2], pts[3]] if False else [p(r0, ya, a0), p(r1, yb, a0), p(r1, yb, a1)]
                u0, u1 = j / segs, (j + 1) / segs
                uvs = {4: [(u1, va), (u0, va), (u0, vb), (u1, vb)], 3: [(u0 if r0 == 0 else u1, va), (u0, vb), (u1, vb)]}
                q = pts if len(pts) == 4 else pts
                if len(pts) == 3 and r1 == 0: uvs3 = [(u1, va), (u0, va), ((u0 + u1) / 2, vb)]
                elif len(pts) == 3: uvs3 = [((u0 + u1) / 2, va), (u0, vb), (u1, vb)]
                s.quad(q, uvs[4] if len(pts) == 4 else uvs3, tile)
    def disc(s, r, y, segs, tile, cx=0.0, cz=0.0, up=True):
        for j in range(segs):
            a0 = 2 * math.pi * j / segs; a1 = 2 * math.pi * (j + 1) / segs
            c = (cx, y, cz); p0 = (cx + r * math.cos(a0), y, cz + r * math.sin(a0)); p1 = (cx + r * math.cos(a1), y, cz + r * math.sin(a1))
            uc = (0.5, 0.5); u0 = (0.5 + 0.5 * math.cos(a0), 0.5 + 0.5 * math.sin(a0)); u1 = (0.5 + 0.5 * math.cos(a1), 0.5 + 0.5 * math.sin(a1))
            s.quad([c, p1, p0] if up else [c, p0, p1], [uc, u1, u0] if up else [uc, u0, u1], tile)
    def box(s, x0, y0, z0, x1, y1, z1, tile):
        P = lambda x, y, z: (x, y, z)
        faces = [([P(x0,y0,z1),P(x1,y0,z1),P(x1,y1,z1),P(x0,y1,z1)]), ([P(x1,y0,z0),P(x0,y0,z0),P(x0,y1,z0),P(x1,y1,z0)]),
                 ([P(x1,y0,z1),P(x1,y0,z0),P(x1,y1,z0),P(x1,y1,z1)]), ([P(x0,y0,z0),P(x0,y0,z1),P(x0,y1,z1),P(x0,y1,z0)]),
                 ([P(x0,y1,z1),P(x1,y1,z1),P(x1,y1,z0),P(x0,y1,z0)]), ([P(x0,y0,z0),P(x1,y0,z0),P(x1,y0,z1),P(x0,y0,z1)])]
        for f in faces: s.quad(f, [(0, 1), (1, 1), (1, 0), (0, 0)], tile)
    def prism(s, poly, y0, y1, tile, cx=0.0, cz=0.0, ang=0.0):
        """Extruded convex polygon given as [(r,y)] side profile is not needed; poly = [(x,z)] ccw from above, rotated by ang around the y axis."""
        ca, sa = math.cos(ang), math.sin(ang)
        T2 = lambda x, z, y: (cx + x * ca - z * sa, y, cz + x * sa + z * ca)
        n = len(poly)
        for i in range(n):
            a, b = poly[i], poly[(i + 1) % n]
            s.quad([T2(*a, y0), T2(*b, y0), T2(*b, y1), T2(*a, y1)], [(0, 1), (1, 1), (1, 0), (0, 0)], tile)
        top = [T2(*p, y1) for p in poly]; bot = [T2(*p, y0) for p in poly][::-1]
        s.quad(top[::-1], [(0.5, 0.5)] * len(top), tile) if False else None
        for pts in (top[::-1], bot[::-1]):
            s.quad(pts, [((p[0] - cx) * 0.2 + 0.5, (p[2] - cz) * 0.2 + 0.5) for p in pts], tile)
    def fin(s, x_root, y_bot, y_top, x_tip, y_tip_bot, y_tip_top, thick, ang, tile, cx=0.0, cz=0.0):
        """A swept fin in the local x/y plane (x outward), thickness along z, rotated by ang around y."""
        ca, sa = math.cos(ang), math.sin(ang); h = thick / 2
        W = lambda x, y, z: (cx + x * ca - z * sa, y, cz + x * sa + z * ca)
        prof = [(x_root, y_bot), (x_tip, y_tip_bot), (x_tip, y_tip_top), (x_root, y_top)]
        uvp = lambda x, y: ((x - x_root) / max(abs(x_tip - x_root), 1e-6), 1 - (y - y_bot) / max(y_top - y_bot, 1e-6))
        for z, flip in ((h, False), (-h, True)):
            pts = [W(x, y, z) for x, y in prof]; uvs = [uvp(x, y) for x, y in prof]
            if flip: pts, uvs = pts[::-1], uvs[::-1]
            s.quad(pts, uvs, tile)
        for i in range(4):
            (xa, ya), (xb, yb) = prof[i], prof[(i + 1) % 4]
            s.quad([W(xa, ya, -h), W(xb, yb, -h), W(xb, yb, h), W(xa, ya, h)], [(0, 1), (1, 1), (1, 0), (0, 0)], tile) if False else \
                s.quad([W(xa, ya, h), W(xb, yb, h), W(xb, yb, -h), W(xa, ya, -h)], [(0, 1), (1, 1), (1, 0), (0, 0)], "dark")
    def write(s, path, name, tex):
        with open(path + ".mtl", "w") as f:
            f.write(f"# AF9 rocket model, generated by tools/models/gen_rockets.py\nnewmtl hull\nKa 1 1 1\nKd 1 1 1\nmap_Kd af9:textures/model/rockets/{tex}\n")
        def nrm(pts):
            a, b, c = [s.v[i] for i in pts[:3]]
            u = [b[k] - a[k] for k in range(3)]; w = [c[k] - a[k] for k in range(3)]
            n = [u[1]*w[2]-u[2]*w[1], u[2]*w[0]-u[0]*w[2], u[0]*w[1]-u[1]*w[0]]; l = math.sqrt(sum(x*x for x in n)) or 1
            return [x / l for x in n]
        with open(path + ".obj", "w") as f:
            f.write(f"# AF9 rocket model {name}, generated by tools/models/gen_rockets.py\nmtllib {os.path.basename(path)}.mtl\no {name}\nusemtl hull\n")
            for x, y, z in s.v: f.write(f"v {x:.4f} {y:.4f} {z:.4f}\n")
            for u, v in s.vt: f.write(f"vt {u:.5f} {v:.5f}\n")
            ns = [nrm(vi) for vi, _ in s.f]
            for n in ns: f.write(f"vn {n[0]:.4f} {n[1]:.4f} {n[2]:.4f}\n")
            for k, (vi, ti) in enumerate(s.f):
                f.write("f " + " ".join(f"{a+1}/{b+1}/{k+1}" for a, b in zip(vi, ti)) + "\n")
        return len(s.v), len(s.f)

def ogive(r, y0, h, n=6, tip=0.0):
    out = []
    for i in range(n + 1):
        t = i / n; out.append((max(tip, r * math.sqrt(max(0.0, 1 - t ** 1.7))) if i < n else tip, y0 + h * t))
    return out

def bell(rt, rb, y0, h, n=4):
    return [(rt + (rb - rt) * (t / n) ** 1.8, y0 + h * (1 - t / n)) for t in range(n + 1)][::-1]

def engine(m, cx, cz, r, y0, h, segs=12):
    m.lathe([(r * 0.45, y0 + h), (r * 0.5, y0 + h * 0.78), (r * 0.7, y0 + h * 0.45), (r, y0)], segs, "metal", cx, cz)
    m.lathe([(r, y0), (r * 0.82, y0)], segs, "nozzle", cx, cz)
    m.disc(r * 0.82, y0 + 0.02, segs, "nozzle", cx, cz, up=False)

# ---- the four rockets -----------------------------------------------------------------
def r_halcyon():  # Tier 4, slender V2-style needle
    m = Mesh(); S = 16; R = 0.95
    engine(m, 0, 0, 0.62, 0.0, 0.9)
    m.lathe([(0.55, 0.9), (R * 0.9, 1.5), (R, 2.0)], S, "dark")
    m.lathe([(R, 2.0), (R, 5.2)], S, "white")
    m.lathe([(R, 5.2), (R, 5.75)], S, "dark")
    m.lathe([(R, 5.75), (R, 8.3)], S, "white")
    m.lathe([(R, 8.3), (R, 8.45)], S, "accent")
    m.lathe(ogive(R, 8.45, 2.7, 6, 0.1), S, "grey")
    m.lathe([(0.1, 11.15), (0.1, 11.9)], 6, "dark"); m.lathe([(0.1, 11.9), (0.0, 12.3)], 6, "accent")
    for k in range(4):
        a = k * math.pi / 2 + math.pi / 4
        m.fin(R * 0.92, 0.55, 3.8, 2.35, 0.2, 1.1, 0.16, a, "fin_a")
    for k in range(4):  # small pitch vanes near the nose
        m.fin(R * 0.95, 9.0, 9.9, 1.55, 9.2, 9.7, 0.09, k * math.pi / 2, "fin_b")
    return m, "halcyon_t4"

def r_vanguard():  # Tier 4 launch-style: white body, black nose, 4 strap-on boosters
    m = Mesh(); S = 16; R = 1.15
    engine(m, 0, 0, 0.8, 0.0, 1.0)
    m.lathe([(0.7, 1.0), (R, 1.6), (R, 2.0)], S, "dark")
    m.lathe([(R, 2.0), (R, 6.6)], S, "white"); m.lathe([(R, 6.6), (R, 6.85)], S, "warn"); m.lathe([(R, 6.85), (R, 8.7)], S, "white")
    m.lathe([(R, 8.7), (R * 1.04, 8.75), (R * 1.04, 9.0), (R, 9.05)], S, "accent")
    m.lathe(ogive(R, 9.05, 2.0, 5, 0.12), S, "dark")
    m.lathe([(0.12, 11.05), (0.12, 11.6)], 6, "dark"); m.lathe([(0.12, 11.6), (0, 11.9)], 6, "accent")
    for k in range(4):
        a = k * math.pi / 2 + math.pi / 4; bx, bz = 1.95 * math.cos(a), 1.95 * math.sin(a); br = 0.52
        engine(m, bx, bz, br * 0.9, 0.15, 0.6, 10)
        m.lathe([(br * 0.7, 0.75), (br, 1.15), (br, 1.3)], 12, "dark", bx, bz)
        m.lathe([(br, 1.3), (br, 5.1)], 12, "grey", bx, bz)
        m.lathe([(br, 5.1), (br, 5.3)], 12, "accent", bx, bz)
        m.lathe(ogive(br, 5.3, 1.4, 4, 0.0), 12, "dark", bx, bz)
        # strut to the core
        m.prism([(-0.14, 0), (0.14, 0), (0.14, 0.5), (-0.14, 0.5)], 4.5, 4.9, "metal", 0, 0, -a) if False else None
        m.fin(R * 0.98, 4.4, 4.9, 1.95 - br * 0.9, 4.45, 4.85, 0.18, a, "metal")
        m.fin(R * 0.98, 1.6, 2.0, 1.95 - br * 0.9, 1.6, 2.0, 0.18, a, "metal")
    return m, "vanguard_t4"

def r_meridian():  # Tier 5: two stage stack, truss interstage, angular fins
    m = Mesh(); S = 12; R = 1.1
    for k in range(3):
        a = k * 2 * math.pi / 3 + 0.4; engine(m, 0.5 * math.cos(a), 0.5 * math.sin(a), 0.5, 0.0, 0.8, 10)
    m.lathe([(0.9, 0.8), (R * 1.1, 1.5), (R * 1.1, 1.8)], S, "dark")
    m.lathe([(R * 1.1, 1.8), (R * 1.1, 6.0)], S, "grey")
    for y in (2.9, 4.2, 5.4): m.lathe([(R * 1.1, y), (R * 1.15, y + 0.04), (R * 1.15, y + 0.14), (R * 1.1, y + 0.18)], S, "dark")
    m.lathe([(R * 1.1, 6.0), (R * 0.9, 6.3), (R * 0.9, 6.5)], S, "accent")
    # interstage truss
    for k in range(S // 2):
        a = k * 2 * math.pi / (S // 2)
        for sgn in (1, -1):
            m.fin(R * 0.9, 6.5, 7.5, R * 0.9, 6.5, 7.5, 0.0, a, "truss") if False else None
    m.lathe([(R * 0.62, 6.5), (R * 0.62, 7.7)], 8, "truss")
    for k in range(8):
        a = k * math.pi / 4
        m.fin(0.55, 6.5, 7.7, 1.0, 6.5, 7.7, 0.1, a, "truss")
    m.lathe([(R * 0.9, 7.7), (R * 0.9, 7.9)], S, "accent")
    m.lathe([(R * 0.9, 7.9), (R * 0.9, 12.3)], S, "white")
    m.lathe([(R * 0.9, 9.0), (R * 0.93, 9.05), (R * 0.93, 9.45), (R * 0.9, 9.5)], S, "warn")
    m.lathe(ogive(R * 0.9, 12.3, 2.3, 5, 0.1), S, "grey")
    m.lathe([(0.1, 14.6), (0.1, 15.2)], 6, "dark")
    for k in range(4):
        a = k * math.pi / 2 + math.pi / 4
        m.fin(R * 1.05, 1.2, 4.2, 2.65, 0.1, 1.3, 0.2, a, "fin_a")
        m.fin(R * 1.05, 1.2, 1.6, 2.65, 0.05, 0.4, 0.2, a, "accent") if False else None
    return m, "meridian_t5"

def r_titan():  # Tier 6: heavy lifter, 4 big boosters, 5 engines, big fins, escape tower
    m = Mesh(); S = 16; R = 1.25
    for k in range(5):
        if k == 0: cx = cz = 0.0
        else: a = (k - 1) * math.pi / 2; cx, cz = 0.62 * math.cos(a), 0.62 * math.sin(a)
        engine(m, cx, cz, 0.42 if k else 0.5, 0.0, 0.85, 10)
    m.lathe([(1.0, 0.85), (R * 1.05, 1.5), (R * 1.05, 2.0)], S, "dark")
    m.lathe([(R * 1.05, 2.0), (R * 1.05, 7.0)], S, "grey")
    m.lathe([(R * 1.05, 4.5), (R * 1.09, 4.55), (R * 1.09, 4.95), (R * 1.05, 5.0)], S, "warn")
    m.lathe([(R * 1.05, 7.0), (R * 1.05, 7.3)], S, "accent")
    m.lathe([(R * 1.05, 7.3), (R * 1.05, 12.0)], S, "white")
    m.lathe([(R * 1.05, 12.0), (R * 1.09, 12.05), (R * 1.09, 12.2), (R * 1.05, 12.25)], S, "accent")
    m.lathe(ogive(R * 1.05, 12.25, 1.5, 4, 0.55), S, "plate")
    m.lathe([(0.55, 13.75), (0.5, 13.85), (0.5, 14.0)], S, "dark")   # capsule neck
    m.lathe([(0.12, 14.0), (0.12, 15.1)], 6, "dark")                 # escape tower
    m.lathe([(0.12, 15.1), (0, 15.5)], 6, "accent")
    for k in range(4):
        a = k * math.pi / 2 + math.pi / 4; d = 2.25; bx, bz = d * math.cos(a), d * math.sin(a); br = 0.82
        engine(m, bx, bz, br * 0.7, 0.2, 0.75, 12)
        m.lathe([(br * 0.8, 0.95), (br, 1.4), (br, 1.7)], 14, "dark", bx, bz)
        m.lathe([(br, 1.7), (br, 7.9)], 14, "white", bx, bz)
        m.lathe([(br, 5.6), (br * 1.04, 5.65), (br * 1.04, 6.05), (br, 6.1)], 14, "accent2", bx, bz)
        m.lathe([(br, 7.9), (br, 8.1)], 14, "dark", bx, bz)
        m.lathe(ogive(br, 8.1, 1.9, 5, 0.0), 14, "grey", bx, bz)
        m.fin(R * 1.05, 6.4, 7.0, d - br * 0.85, 6.45, 6.95, 0.22, a, "metal")
        m.fin(R * 1.05, 2.0, 2.6, d - br * 0.85, 2.05, 2.55, 0.22, a, "metal")
        m.fin(br * 0.95 + 0.0, 0.8, 3.7, br + 1.0, 0.1, 1.5, 0.2, a, "fin_a", bx, bz) if False else None
    for k in range(4):  # large ground fins, between the boosters
        a = k * math.pi / 2
        m.fin(R * 1.0, 0.9, 4.4, R + 1.9, 0.2, 1.7, 0.24, a, "fin_b")
    return m, "titan_t6"

# ---- textures ---------------------------------------------------------------------------
def tile_img(kind, rng):
    im = Image.new("RGB", (T, T)); d = ImageDraw.Draw(im)
    def fill(c, noise=6):
        for y in range(T):
            for x in range(T):
                n = rng.randint(-noise, noise); im.putpixel((x, y), tuple(max(0, min(255, v + n)) for v in c))
    def panels(seam, step_x=T // 4, step_y=T // 2, rivets=True):
        for x in range(0, T, step_x): d.line([(x, 0), (x, T)], fill=seam)
        for y in range(0, T, step_y): d.line([(0, y), (T, y)], fill=seam)
        if rivets:
            for x in range(0, T, step_x):
                for y in range(0, T, step_y):
                    for dx, dy in ((3, 3), (T // 4 - 4, 3), (3, T // 2 - 4), (T // 4 - 4, T // 2 - 4)):
                        if x + dx < T and y + dy < T: im.putpixel((x + dx, y + dy), tuple(max(0, c - 40) for c in seam[:3]) if False else (110, 114, 122))
    if kind == "white": fill((236, 238, 242)); panels((170, 176, 188)); d.line([(0, T - 1), (T, T - 1)], fill=(150, 156, 168))
    elif kind == "grey": fill((150, 156, 166)); panels((100, 106, 118)); d.rectangle([0, 0, T - 1, 3], fill=(120, 126, 138))
    elif kind == "dark": fill((36, 38, 44), 4); panels((18, 20, 24), rivets=False); d.line([(0, 8), (T, 8)], fill=(60, 64, 72))
    elif kind == "accent": fill((196, 40, 36)); panels((140, 24, 24), T // 4, T // 2, False); d.line([(0, 6), (T, 6)], fill=(235, 90, 70))
    elif kind == "accent2": fill((235, 150, 30)); panels((170, 100, 16), T // 4, T // 2, False)
    elif kind == "metal":
        fill((120, 124, 132)); d.line([(0, 12), (T, 12)], fill=(80, 84, 92)); d.line([(0, 40), (T, 40)], fill=(80, 84, 92))
        for x in range(0, T, 8): d.line([(x, 0), (x, T)], fill=(138, 142, 150))
    elif kind == "nozzle":
        for y in range(T):
            for x in range(T):
                t = y / T; im.putpixel((x, y), (int(255 - 40 * t), int(200 - 150 * t), int(60 - 40 * t)))
        d.ellipse([T // 2 - 14, T // 2 - 14, T // 2 + 14, T // 2 + 14], fill=(255, 245, 200))
    elif kind == "fin_a":
        fill((226, 228, 232)); d.polygon([(0, T), (T, T), (T, T - 22)], fill=(196, 40, 36)); d.line([(0, 4), (T, 4)], fill=(150, 156, 168)); d.line([(T // 2, 0), (T // 2, T)], fill=(190, 196, 206))
    elif kind == "fin_b":
        fill((60, 64, 72)); d.rectangle([0, 0, T - 1, 9], fill=(235, 150, 30)); d.line([(0, 24), (T, 24)], fill=(90, 94, 104)); d.line([(T // 2, 10), (T // 2, T)], fill=(44, 46, 54))
    elif kind == "stripe":
        fill((236, 238, 242))
        for x in range(-T, T, 16): d.polygon([(x, T), (x + 8, T), (x + 8 + T, 0), (x + T, 0)], fill=(30, 30, 34))
    elif kind == "truss":
        fill((70, 74, 84)); d.line([(0, 0), (T, T)], fill=(150, 156, 168), width=3); d.line([(T, 0), (0, T)], fill=(150, 156, 168), width=3)
        d.rectangle([0, 0, T - 1, T - 1], outline=(40, 42, 50), width=3)
    elif kind == "glass":
        fill((60, 140, 190)); d.rectangle([6, 6, T - 7, T - 7], outline=(220, 240, 250), width=2)
    elif kind == "warn":
        fill((240, 200, 40))
        for x in range(-T, T, 16): d.polygon([(x, T), (x + 8, T), (x + 8 + T, 0), (x + T, 0)], fill=(30, 30, 34))
    elif kind == "copper": fill((184, 106, 60)); panels((130, 70, 36))
    elif kind == "flame":
        for y in range(T):
            for x in range(T): t = y / T; im.putpixel((x, y), (255, int(240 - 200 * t), int(120 - 110 * t)))
    elif kind == "plate": fill((104, 108, 120)); panels((70, 74, 84), T // 2, T // 4)
    return im

def make_texture(path, seed):
    rng = random.Random(seed); tex = Image.new("RGB", (4 * T, 4 * T))
    for n, (tx, ty) in TILES.items(): tex.paste(tile_img(n, rng), (tx * T, ty * T))
    tex.save(path)

if __name__ == "__main__":
    root = sys.argv[1]; mdir = os.path.join(root, "models/rocket/af9"); tdir = os.path.join(root, "textures/model/rockets")
    os.makedirs(mdir, exist_ok=True); os.makedirs(tdir, exist_ok=True)
    for i, fn in enumerate((r_halcyon, r_vanguard, r_meridian, r_titan)):
        m, name = fn(); v, f = m.write(os.path.join(mdir, name), name, name + ".png"); make_texture(os.path.join(tdir, name + ".png"), 100 + i)
        print(name, v, "verts", f, "faces")
