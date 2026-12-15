#!/usr/bin/env python3
"""Generates the four AF9 rocket models (.obj/.mtl + 256x320 texture), based on real layouts: V-2 pencil, Soyuz cluster, Saturn V stack, Starship stack
(silhouettes only, all geometry and pixels are our own). Run: python3 -I tools/models/gen_rockets.py <assets/af9 dir>
Units: Blender-style, rocket base at y=0, +y up, like the Galaxy Space models (about 10-15 tall, 3-5 wide)."""
import math, sys, os, random
from PIL import Image, ImageDraw

T = 64  # tile size in px; texture = 4 x 5 tiles = 256x320
NX, NY = 4, 5
TILES = {n: (i % NX, i // NX) for i, n in enumerate(
    ["white", "grey", "dark", "accent", "accent2", "metal", "nozzle", "fin_a", "fin_b", "roll", "truss", "steel", "warn", "foam", "green", "plate", "hex", "glass", "copper", "flame"])}

class Mesh:
    def __init__(s): s.v = []; s.vt = []; s.f = []
    def uv(s, tile, u, v):
        tx, ty = TILES[tile]; e = 0.5 / (NX * T)
        U = (tx + min(max(u, 0), 1)) / NX; V = 1 - (ty + min(max(v, 0), 1)) / NY
        return (min(max(U, tx / NX + e), (tx + 1) / NX - e), min(max(V, 1 - (ty + 1) / NY + e), 1 - ty / NY - e))
    def quad(s, pts, uvs, tile):  # pts counter-clockwise seen from outside
        base = len(s.v); bt = len(s.vt)
        s.v += pts; s.vt += [s.uv(tile, *q) for q in uvs]
        s.f.append(([base + i for i in range(len(pts))], [bt + i for i in range(len(pts))]))
    def lathe(s, prof, segs, tile, cx=0.0, cz=0.0, rot=0.0, vrange=(0, 1), arc=(0.0, 1.0)):
        """prof: [(radius, y)...] bottom to top; surface of revolution around the y axis at (cx,cz)."""
        ys = [p[1] for p in prof]; y0, y1 = ys[0], ys[-1]; span = (y1 - y0) or 1
        for i in range(len(prof) - 1):
            (r0, ya), (r1, yb) = prof[i], prof[i + 1]
            va = vrange[0] + (vrange[1] - vrange[0]) * (1 - (ya - y0) / span); vb = vrange[0] + (vrange[1] - vrange[0]) * (1 - (yb - y0) / span)
            for j in range(segs):
                fa = lambda k: arc[0] + (arc[1] - arc[0]) * k / segs
                a0 = rot + 2 * math.pi * fa(j); a1 = rot + 2 * math.pi * fa(j + 1)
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
    def fin(s, x_root, y_bot, y_top, x_tip, y_tip_bot, y_tip_top, thick, ang, tile, cx=0.0, cz=0.0, edge="dark"):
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
                s.quad([W(xa, ya, h), W(xb, yb, h), W(xb, yb, -h), W(xa, ya, -h)], [(0, 1), (1, 1), (1, 0), (0, 0)], edge)
    def write(s, path, name, tex):
        with open(path + ".mtl", "w") as f:
            f.write(f"# AF9 rocket model, generated by tools/models/gen_rockets.py\nnewmtl hull\nKa 1 1 1\nKd 1 1 1\nmap_Kd af9:textures/model/rockets/{tex}\n")
        def nrm(pts):
            a, b, c = [s.v[i] for i in pts[:3]]
            u = [b[k] - a[k] for k in range(3)]; w = [c[k] - a[k] for k in range(3)]
            n = [u[1]*w[2]-u[2]*w[1], u[2]*w[0]-u[0]*w[2], u[0]*w[1]-u[1]*w[0]]; l = math.sqrt(sum(x*x for x in n)) or 1
            return [x / l for x in n]
        vmap = {}; vl = []; tmap = {}; tl = []
        def vid(i):
            k = tuple(round(c, 4) for c in s.v[i])
            if k not in vmap: vmap[k] = len(vl); vl.append(k)
            return vmap[k]
        def tid(i):
            k = tuple(round(c, 5) for c in s.vt[i])
            if k not in tmap: tmap[k] = len(tl); tl.append(k)
            return tmap[k]
        faces = []
        for vi, ti in s.f:
            nv = [vid(i) for i in vi]
            if len(set(nv)) < 3: continue
            faces.append((nv, [tid(i) for i in ti], nrm(vi)))
        nmap = {}; nl = []
        for _, _, n in faces:
            k = tuple(round(c, 3) for c in n)
            if k not in nmap: nmap[k] = len(nl); nl.append(k)
        with open(path + ".obj", "w") as f:
            f.write(f"# AF9 rocket model {name}, generated by tools/models/gen_rockets.py\nmtllib {os.path.basename(path)}.mtl\no {name}\nusemtl hull\n")
            for x, y, z in vl: f.write(f"v {x:.4f} {y:.4f} {z:.4f}\n")
            for u, v in tl: f.write(f"vt {u:.5f} {v:.5f}\n")
            for n in nl: f.write(f"vn {n[0]:.3f} {n[1]:.3f} {n[2]:.3f}\n")
            for nv, nt, n in faces:
                ni = nmap[tuple(round(c, 3) for c in n)]
                f.write("f " + " ".join(f"{a+1}/{b+1}/{ni+1}" for a, b in zip(nv, nt)) + "\n")
        s.v = vl; s.f = faces
        return len(vl), len(faces)

def ogive(r, y0, h, n=6, tip=0.0):
    out = []
    for i in range(n + 1):
        t = i / n; out.append((max(tip, r * math.sqrt(max(0.0, 1 - t ** 1.7))) if i < n else tip, y0 + h * t))
    return out

def bell(rt, rb, y0, h, n=4):
    return [(rt + (rb - rt) * (t / n) ** 1.8, y0 + h * (1 - t / n)) for t in range(n + 1)][::-1]

def engine(m, cx, cz, r, y0, h, segs=10):
    m.lathe([(r * 0.45, y0 + h), (r * 0.5, y0 + h * 0.78), (r * 0.7, y0 + h * 0.45), (r, y0)], segs, "metal", cx, cz)
    m.lathe([(r, y0), (r * 0.82, y0)], segs, "nozzle", cx, cz)
    m.disc(r * 0.82, y0 + 0.02, segs, "nozzle", cx, cz, up=False)

# ---- the four rockets -----------------------------------------------------------------
# Four different real-world layouts: V-2 pencil, Soyuz cluster, Saturn V stack, Starship stack.
def ogive(r, y0, h, n=6, tip=0.0):
    out = []
    for i in range(n + 1):
        t = i / n; out.append((max(tip, r * math.sqrt(max(0.0, 1 - t ** 1.7))) if i < n else tip, y0 + h * t))
    return out

def engine(m, cx, cz, r, y0, h, segs=10):
    m.lathe([(r * 0.45, y0 + h), (r * 0.5, y0 + h * 0.78), (r * 0.7, y0 + h * 0.45), (r, y0)], segs, "metal", cx, cz)
    m.disc(r * 0.8, y0 + 0.02, segs, "nozzle", cx, cz, up=False)
    m.lathe([(r, y0), (r * 0.8, y0 + 0.02)], segs, "nozzle", cx, cz)

def ring(m, r, y, h, segs, tile, cx=0.0, cz=0.0, bump=0.04):
    m.lathe([(r, y), (r + bump, y + 0.02), (r + bump, y + h - 0.02), (r, y + h)], segs, tile, cx, cz)

def r_pencil():  # Tier 4: V-2 style single-stage needle, L/D about 9, black/white roll pattern
    m = Mesh(); S = 16; R = 0.9
    engine(m, 0, 0, 0.55, 0.15, 0.9)
    for k in range(4):  # graphite jet vanes in the exhaust
        a = k * math.pi / 2
        m.fin(0.15, 0.0, 0.7, 0.62, 0.0, 0.55, 0.06, a, "dark")
    m.lathe([(0.5, 1.05), (R * 0.85, 1.5), (R, 2.2)], S, "dark")           # tail section
    m.lathe([(R, 2.2), (R, 4.4)], S, "roll")
    m.lathe([(R, 4.4), (R, 4.55)], S, "accent")
    m.lathe([(R, 4.55), (R, 7.6)], S, "white")
    ring(m, R, 6.0, 0.14, S, "dark")
    m.lathe([(R, 7.6), (R, 7.75)], S, "accent")
    m.lathe(ogive(R, 7.75, 3.0, 7, 0.08), S, "roll")
    m.lathe([(0.08, 10.75), (0.0, 11.1)], 6, "accent")
    for k in range(4):  # big swept tail fins, sharp trapezoids
        a = k * math.pi / 2 + math.pi / 4
        m.fin(R * 0.95, 0.9, 4.1, 2.15, 0.7, 1.9, 0.14, a, "fin_a")
    return m, "pencil_t4"

def r_cluster():  # Tier 5: Soyuz-style, 4 tapered strap-ons around a core, escape tower
    m = Mesh(); S = 16; R = 0.78
    for k in range(4):
        a = k * math.pi / 2 + math.pi / 4; engine(m, 0.34 * math.cos(a), 0.34 * math.sin(a), 0.3, 0.1, 0.7, 10)
    m.lathe([(0.55, 0.8), (R * 0.9, 1.2), (R, 1.8)], S, "dark")
    m.lathe([(R, 1.8), (R, 9.2)], S, "green")                              # core stage
    ring(m, R, 4.6, 0.12, S, "dark"); ring(m, R, 7.4, 0.12, S, "dark")
    m.lathe([(R, 9.2), (R * 0.92, 9.4), (R * 0.92, 9.7)], S, "truss")      # interstage
    m.lathe([(R * 0.92, 9.7), (R * 0.92, 11.0)], S, "green")               # third stage
    m.lathe([(R * 0.92, 11.0), (R, 11.3), (R * 1.18, 11.7), (R * 1.18, 12.7)], S, "white")  # payload shroud
    m.lathe(ogive(R * 1.18, 12.7, 1.5, 5, 0.22), S, "white")
    m.lathe([(0.22, 14.2), (0.1, 14.4), (0.1, 15.2)], 8, "metal")          # escape tower
    m.lathe([(0.1, 15.2), (0.0, 15.5)], 6, "accent")
    for k in range(4):
        a = k * math.pi / 2; m.fin(0.1, 14.5, 14.95, 0.5, 14.5, 14.7, 0.05, a, "accent")
    for k in range(4):
        a = k * math.pi / 2 + math.pi / 4; d = 1.3; bx, bz = d * math.cos(a), d * math.sin(a)
        engine(m, bx, bz, 0.42, 0.1, 0.8, 12)
        m.lathe([(0.34, 0.9), (0.62, 1.4), (0.62, 1.9)], 14, "dark", bx, bz)
        m.lathe([(0.62, 1.9), (0.5, 4.4), (0.34, 7.0)], 14, "white", bx, bz)                        # tapered booster
        m.lathe([(0.34, 7.0), (0.0, 8.9)], 14, "accent2", bx, bz)                                   # conical cap
        m.fin(R * 0.98, 8.2, 8.9, d - 0.05, 8.2, 8.6, 0.12, a, "metal")                              # forward strut
        m.fin(R * 0.98, 3.2, 3.8, d - 0.45, 3.1, 3.6, 0.12, a, "metal")                              # aft strut
    for k in range(4):  # small stabiliser flares at the core base
        a = k * math.pi / 2; m.fin(R, 1.3, 2.4, R + 0.55, 1.1, 1.6, 0.1, a, "fin_b")
    return m, "cluster_t5"

def r_saturn():  # Tier 6: Saturn V style three-stage stack, black/white, launch escape tower, 5 engines
    m = Mesh(); S = 16; R = 1.0
    for k in range(5):
        if k == 0: cx = cz = 0.0
        else: a = (k - 1) * math.pi / 2 + math.pi / 4; cx, cz = 0.56 * math.cos(a), 0.56 * math.sin(a)
        engine(m, cx, cz, 0.36 if k else 0.42, 0.0, 0.75, 8)
    m.lathe([(0.9, 0.7), (R, 1.1), (R, 1.3)], S, "dark")
    m.lathe([(R, 1.3), (R, 3.4)], S, "white")                                  # S-IC first stage
    m.lathe([(R, 3.4), (R, 5.0)], S, "roll")                                   # roll pattern
    m.lathe([(R, 5.0), (R, 5.8)], S, "white")
    m.lathe([(R, 5.8), (R * 0.97, 5.9), (R * 0.97, 6.3), (R, 6.4)], S, "dark")  # interstage
    m.lathe([(R, 6.4), (R, 10.2)], S, "white")                                 # S-II second stage
    ring(m, R, 8.2, 0.07, S, "grey", bump=0.03)
    m.lathe([(R, 10.2), (R * 0.9, 10.45), (R * 0.72, 10.8), (R * 0.66, 11.0)], S, "dark")  # adapter to S-IVB
    m.lathe([(R * 0.66, 11.0), (R * 0.66, 12.5)], S, "white")                  # S-IVB third stage
    m.lathe([(R * 0.66, 12.5), (R * 0.68, 12.55), (R * 0.68, 12.75), (R * 0.66, 12.8)], S, "roll")  # instrument unit
    m.lathe([(R * 0.62, 12.8), (R * 0.62, 13.7)], S, "plate")                  # service module
    m.lathe([(R * 0.62, 13.7), (R * 0.3, 14.55), (R * 0.22, 14.75)], S, "metal")  # command module
    m.lathe([(0.22, 14.75), (0.17, 14.85), (0.17, 15.9)], 8, "dark")           # launch escape tower
    m.lathe([(0.17, 15.9), (0.0, 16.4)], 8, "accent")
    m.lathe([(0.3, 14.9), (0.3, 15.25), (0.0, 15.3)], 8, "metal") if False else None
    for k in range(4):  # F-1 fin shrouds on the first stage, black
        a = k * math.pi / 2 + math.pi / 4
        m.fin(R * 0.98, 0.6, 3.6, 2.05, 0.5, 1.7, 0.2, a, "dark", edge="dark")
    for k in range(4):  # escape motor canards
        a = k * math.pi / 2; m.fin(0.15, 15.0, 15.5, 0.55, 15.0, 15.25, 0.05, a, "accent", edge="accent")
    return m, "saturn_t6"

def r_ship():  # Tier 7: Starship-style, stainless booster + ship, grid fins, flaps, hex-tile windward side
    m = Mesh(); S = 20; R = 1.25
    for k in range(10):  # booster engine ring + centre
        a = k * 2 * math.pi / 10; engine(m, 0.82 * math.cos(a), 0.82 * math.sin(a), 0.2, 0.0, 0.5, 8)
    for k in range(3):
        a = k * 2 * math.pi / 3; engine(m, 0.3 * math.cos(a), 0.3 * math.sin(a), 0.2, 0.0, 0.5, 8)
    m.lathe([(R * 0.92, 0.5), (R, 0.7), (R, 1.0)], S, "dark")
    m.lathe([(R, 1.0), (R, 6.9)], S, "steel")
    for y in (2.2, 3.6, 5.0, 6.2): ring(m, R, y, 0.05, S, "steel", bump=0.02)
    for k in range(4):  # grid fins
        a = k * math.pi / 2 + math.pi / 4
        m.fin(R * 0.98, 5.9, 6.65, R + 0.7, 5.95, 6.6, 0.1, a, "truss")
    for k in range(4):  # landing legs / chines
        a = k * math.pi / 2; m.fin(R * 0.98, 0.9, 2.1, R + 0.4, 0.6, 1.2, 0.12, a, "dark")
    m.lathe([(R, 6.9), (R * 0.97, 7.0), (R * 0.97, 7.35), (R, 7.45)], S, "dark")       # hot-stage ring
    for k in range(6):
        a = k * math.pi / 3; engine(m, 0.5 * math.cos(a), 0.5 * math.sin(a), 0.22, 7.45, 0.5, 8)
    m.lathe([(R * 0.97, 7.45), (R * 0.97, 7.7)], S, "dark")
    m.lathe([(R * 0.97, 7.7), (R * 0.97, 13.0)], S, "steel", arc=(0.5, 1.5))               # leeward side steel
    m.lathe([(R * 0.97, 7.7), (R * 0.97, 13.0)], S, "hex", arc=(-0.5, 0.5))                # windward side tiles
    for y in (9.0, 10.4, 11.7): ring(m, R * 0.97, y, 0.05, S, "steel", bump=0.02)
    nose = ogive(R * 0.97, 13.0, 2.6, 6, 0.12)
    m.lathe(nose, S, "steel", arc=(0.5, 1.5)); m.lathe(nose, S, "hex", arc=(-0.5, 0.5))
    m.lathe([(0.12, 15.6), (0.0, 15.75)], 6, "accent")
    for sz, y0, ln, w in ((1, 7.9, 1.9, 0.85), (-1, 7.9, 1.9, 0.85)):  # aft flaps
        for sgn in (1, -1):
            pass
    for k, ang in enumerate((math.pi / 4, 3 * math.pi / 4, 5 * math.pi / 4, 7 * math.pi / 4)):
        pass
    for ang, aft in ((math.pi / 2, True), (-math.pi / 2, True)):   # two large aft flaps
        m.fin(R * 0.95, 7.9, 9.9, R + 1.1, 8.1, 9.1, 0.16, ang, "hex")
    for ang in (math.pi / 2, -math.pi / 2):                         # two small forward flaps
        m.fin(R * 0.9, 12.3, 13.2, R + 0.55, 12.4, 13.0, 0.12, ang + 0.0, "steel") if False else None
    for ang in (0.0, math.pi):
        m.fin(R * 0.9, 12.3, 13.1, R + 0.38, 12.4, 12.9, 0.1, ang, "steel")
    return m, "ship_t7"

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
    elif kind == "roll":
        fill((240, 240, 244), 2)
        cw, ch = T // 4, T // 2
        for cx in range(4):
            for cy in range(2):
                if (cx + cy) % 2 == 0: d.rectangle([cx * cw, cy * ch, (cx + 1) * cw - 1, (cy + 1) * ch - 1], fill=(24, 24, 28))
    elif kind == "steel":
        fill((176, 182, 190), 5)
        for y in range(0, T, 16):
            d.line([(0, y), (T, y)], fill=(112, 118, 128)); d.line([(0, y + 1), (T, y + 1)], fill=(206, 212, 220))
        for x in range(8, T, 21): d.line([(x, 0), (x, T)], fill=(150, 156, 166))
    elif kind == "foam":
        fill((214, 108, 40), 14)
        for _ in range(90): im.putpixel((rng.randrange(T), rng.randrange(T)), (170, 78, 26))
        d.line([(0, 0), (T, 0)], fill=(160, 74, 26)); d.line([(0, 32), (T, 32)], fill=(170, 80, 30))
    elif kind == "green":
        fill((96, 116, 100), 5); panels((62, 78, 68)); d.line([(0, 10), (T, 10)], fill=(140, 160, 142))
    elif kind == "hex":
        fill((28, 28, 32), 3)
        for y in range(0, T, 8):
            for x in range((y // 8 % 2) * 4, T, 8): d.rectangle([x, y, x + 6, y + 6], outline=(58, 58, 66))
    elif kind == "plate": fill((104, 108, 120)); panels((70, 74, 84), T // 2, T // 4)
    return im

PANELLED = {"white", "grey", "green", "steel", "roll", "foam", "accent", "accent2", "plate", "metal", "dark", "fin_a", "fin_b"}
SOOTED = {"white", "grey", "green", "steel", "roll", "foam", "plate", "metal", "fin_a"}

def finish(im, kind, rng):
    """Baked shading: per-panel tone variation, top-to-bottom light falloff, soot near the bottom edge, bevel highlight and shadow."""
    px = im.load()
    if kind in PANELLED:
        for py0 in range(0, T, T // 2):
            for px0 in range(0, T, T // 4):
                k = rng.uniform(-9, 9)
                for y in range(py0, py0 + T // 2):
                    for x in range(px0, px0 + T // 4):
                        r, g, b = px[x, y]; px[x, y] = (max(0, min(255, int(r + k))), max(0, min(255, int(g + k))), max(0, min(255, int(b + k))))
    for y in range(T):
        light = 1.06 - 0.16 * (y / T)
        soot = max(0.0, (y - T * 0.78) / (T * 0.22)) * 0.12 if kind in SOOTED else 0.0
        for x in range(T):
            r, g, b = px[x, y]
            if kind not in ("nozzle", "flame", "glass"):
                r, g, b = r * light, g * light, b * light
            if soot:
                n = 1 - soot * (0.6 + 0.4 * rng.random()); r, g, b = r * n, g * n * 0.97, b * n * 0.93
            px[x, y] = (max(0, min(255, int(r))), max(0, min(255, int(g))), max(0, min(255, int(b))))
    if kind in PANELLED and kind not in ("dark",):
        d = ImageDraw.Draw(im)
        for x in range(0, T, T // 4):  # soft seam shadow just right of each panel edge
            for y in range(T):
                r, g, b = px[x, y]; px[x, y] = (int(r * 0.8), int(g * 0.8), int(b * 0.8))
                if x + 1 < T:
                    r, g, b = px[x + 1, y]; px[x + 1, y] = (min(255, int(r * 1.07)), min(255, int(g * 1.07)), min(255, int(b * 1.07)))
    return im

def make_texture(path, seed):
    rng = random.Random(seed); tex = Image.new("RGB", (NX * T, NY * T))
    for n, (tx, ty) in TILES.items(): tex.paste(finish(tile_img(n, rng), n, rng), (tx * T, ty * T))
    tex.save(path)

if __name__ == "__main__":
    root = sys.argv[1]; mdir = os.path.join(root, "models/rocket/af9"); tdir = os.path.join(root, "textures/model/rockets")
    os.makedirs(mdir, exist_ok=True); os.makedirs(tdir, exist_ok=True)
    for i, fn in enumerate((r_pencil, r_cluster, r_saturn, r_ship)):
        m, name = fn(); v, f = m.write(os.path.join(mdir, name), name, name + ".png"); make_texture(os.path.join(tdir, name + ".png"), 100 + i)
        print(name, v, "verts", f, "faces")
