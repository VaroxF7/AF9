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
    def lathe(s, prof, segs, tile, cx=0.0, cz=0.0, rot=0.0, vrange=(0, 1), arc=(0.0, 1.0), band=None, k=None):
        """prof: [(radius, y)...] bottom to top; surface of revolution around the y axis at (cx,cz)."""
        if band:  # constant texel density: cut the profile into pieces of at most `band` height, each mapped to one tile height
            for (r0, ya), (r1, yb) in zip(prof, prof[1:]):
                n = max(1, math.ceil(abs(yb - ya) / band))
                for i in range(n):
                    t0, t1 = i / n, (i + 1) / n
                    pa = (r0 + (r1 - r0) * t0, ya + (yb - ya) * t0); pb = (r0 + (r1 - r0) * t1, ya + (yb - ya) * t1)
                    s.lathe([pa, pb], segs, tile, cx, cz, rot, (0, min(1.0, abs(pb[1] - pa[1]) / band)), arc, None, k)
            return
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
                u0, u1 = (j / segs, (j + 1) / segs) if not k else ((j % k) / k, (j % k) / k + 1 / k)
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
        # closed islands (fin and strut boxes) must be wound outward: flip any with negative signed volume
        par = list(range(len(faces)))
        def find(i):
            while par[i] != i: par[i] = par[par[i]]; i = par[i]
            return i
        emap = {}
        for fi, (nv, _, _) in enumerate(faces):
            for k in range(len(nv)):
                e = tuple(sorted((nv[k], nv[(k + 1) % len(nv)]))); emap.setdefault(e, []).append(fi)
        for fl in emap.values():
            for o in fl[1:]: par[find(o)] = find(fl[0])
        isl = {}
        for fi in range(len(faces)): isl.setdefault(find(fi), []).append(fi)
        for fl in isl.values():
            es = {}
            for fi in fl:
                nv = faces[fi][0]
                for k in range(len(nv)): es[tuple(sorted((nv[k], nv[(k + 1) % len(nv)])))] = es.get(tuple(sorted((nv[k], nv[(k + 1) % len(nv)]))), 0) + 1
            if any(c != 2 for c in es.values()): continue
            vol = 0.0
            for fi in fl:
                nv = faces[fi][0]; p = [vl[i] for i in nv]
                for k in range(1, len(p) - 1):
                    a, b, c = p[0], p[k], p[k + 1]
                    vol += a[0] * (b[1] * c[2] - b[2] * c[1]) - a[1] * (b[0] * c[2] - b[2] * c[0]) + a[2] * (b[0] * c[1] - b[1] * c[0])
            if vol < 0:
                for fi in fl:
                    nv, nt, n = faces[fi]; faces[fi] = (nv[::-1], nt[::-1], [-x for x in n])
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
    m.lathe([(R, 1.8), (R, 3.6)], S, "accent2")                            # orange tail section, as on the real Soyuz
    m.lathe([(R, 3.6), (R, 9.2)], S, "green")                              # grey core stage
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
        m.lathe([(0.34, 7.0), (0.0, 8.9)], 14, "white", bx, bz)                                     # conical cap
        m.lathe([(0.55, 4.0), (0.52, 4.0 + 0.0), (0.5, 4.4)], 14, "accent2", bx, bz) if False else m.lathe([(0.52, 3.9), (0.5, 4.5)], 14, "accent2", bx, bz)  # orange stripe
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
    m.lathe([(R * 0.97, 7.7), (R * 0.97, 13.0)], 10, "steel", arc=(0.25, 0.75), band=1.9, k=5)   # leeward side steel
    m.lathe([(R * 0.97, 7.7), (R * 0.97, 13.0)], 10, "hex", arc=(-0.25, 0.25), band=1.9, k=5)    # windward side tiles
    for y in (9.0, 10.4, 11.7): ring(m, R * 0.97, y, 0.05, S, "steel", bump=0.02)
    nose = ogive(R * 0.97, 13.0, 2.6, 6, 0.12)
    m.lathe(nose, 10, "steel", arc=(0.25, 0.75), band=1.9, k=5); m.lathe(nose, 10, "hex", arc=(-0.25, 0.25), band=1.9, k=5)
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

def smooth_noise(rng, cell=8):
    """Low-frequency value noise in [0,1], T x T, so tone drifts in soft clusters instead of per-pixel static."""
    n = T // cell + 2; g = [[rng.random() for _ in range(n)] for _ in range(n)]
    out = [[0.0] * T for _ in range(T)]
    for y in range(T):
        for x in range(T):
            gx, gy = x / cell, y / cell; ix, iy = int(gx), int(gy); fx, fy = gx - ix, gy - iy
            a = g[iy][ix] * (1 - fx) + g[iy][ix + 1] * fx; b = g[iy + 1][ix] * (1 - fx) + g[iy + 1][ix + 1] * fx
            out[y][x] = a * (1 - fy) + b * fy
    return out

RAMP = (0.2, 0.45, 0.64, 0.82, 1.0, 1.16)

def ramp_colors(base):
    """Pixel-art ramp: shadows shift towards cool purple, highlights towards warm yellow (hue shifting)."""
    out = []
    for f in RAMP:
        c = [v * f for v in base]
        if f < 1: t = (1 - f) * 0.35; c = [c[i] * (1 - t) + (30, 36, 70)[i] * t * 0.9 for i in range(3)]
        elif f > 1: t = (f - 1) * 1.0; c = [c[i] * (1 - t) + (255, 238, 190)[i] * t for i in range(3)]
        out.append(tuple(max(0, min(255, int(v))) for v in c))
    return out

def quantize(im, base):
    """Snap every pixel to the 6-step ramp of its material: no gradients, no blur, a limited palette like a hand-drawn texture."""
    cols = ramp_colors(base); lb = sum(base) / 3 or 1; px = im.load()
    for y in range(T):
        for x in range(T):
            r = (sum(px[x, y]) / 3) / lb
            px[x, y] = cols[min(range(len(RAMP)), key=lambda i: abs(RAMP[i] - r))]
    return im

def plated(base, cols, rows, rng, tone=6, noise=3, bolts=True, grime=True, hatch=False, stencil=False, snap=True):
    """Industrial painted/bare steel in pixel-art style: big plates with one-pixel bevelled seams, 3 px bolt domes lit from the top left,
    soft clustered tone drift, run-off streaks, a few clustered chips and scratches. Quantised to a 6-colour hue-shifted ramp."""
    im = Image.new("RGB", (T, T)); px = im.load(); clamp = lambda v: max(0, min(255, int(v)))
    cw, rh = T // cols, T // rows; sn = smooth_noise(rng)
    for r in range(rows):
        for c in range(cols):
            k = rng.uniform(-tone, tone)
            for y in range(r * rh, (r + 1) * rh):
                for x in range(c * cw, (c + 1) * cw):
                    e = 0
                    if y == r * rh or x == c * cw: e = 18
                    if y == (r + 1) * rh - 1 or x == (c + 1) * cw - 1: e = -40
                    px[x, y] = tuple(clamp(b + k + (sn[y][x] - 0.5) * noise * 5 + e) for b in base)
    if grime:
        for r in range(rows):
            for _ in range(2):
                x0 = rng.randrange(4, T - 4); y0 = r * rh + 2; ln = rng.randrange(8, rh)
                for i in range(ln):
                    if y0 + i < T:
                        f = 1 - 0.2 * (1 - i / ln); px[x0, y0 + i] = tuple(clamp(v * f) for v in px[x0, y0 + i])
    if bolts:
        for r in range(rows):
            for c in range(cols):
                for bx, by in ((c * cw + 5, r * rh + 5), ((c + 1) * cw - 6, r * rh + 5), (c * cw + 5, (r + 1) * rh - 6), ((c + 1) * cw - 6, (r + 1) * rh - 6)):
                    for dx in range(-1, 2):
                        for dy in range(-1, 2):
                            x, y = bx + dx, by + dy
                            if 0 <= x < T and 0 <= y < T:
                                f = 0.45 if (dx + dy) >= 1 else (1.25 if (dx + dy) <= -1 else 0.8)
                                px[x, y] = tuple(clamp(v * f) for v in px[x, y])
                    for i in range(2, 5):
                        if by + 1 + i < T: px[bx, by + 1 + i] = tuple(clamp(v * 0.86) for v in px[bx, by + 1 + i])
    d = ImageDraw.Draw(im)
    if hatch:  # inspection hatch: dark outline, lit inner bevel and four screws
        x0, y0, x1, y1 = 14, 12, 14 + 22, 12 + 15
        d.rectangle([x0, y0, x1, y1], outline=tuple(clamp(v * 0.45) for v in base)); d.line([(x0 + 1, y0 + 1), (x1 - 1, y0 + 1)], fill=tuple(clamp(v * 1.2) for v in base))
        for sx, sy in ((x0 + 3, y0 + 3), (x1 - 3, y0 + 3), (x0 + 3, y1 - 3), (x1 - 3, y1 - 3)): px[sx, sy] = tuple(clamp(v * 0.45) for v in base)
        d.rectangle([x0 + 8, y0 + 6, x1 - 8, y0 + 8], fill=tuple(clamp(v * 0.5) for v in base))
    if stencil:  # stencilled marking: a row of dashes and an arrow
        col = tuple(clamp(v * 1.35 + 30) for v in base)
        for i in range(4): d.rectangle([8 + i * 8, T - 22, 12 + i * 8, T - 20], fill=col)
        d.polygon([(8, T - 14), (16, T - 14), (12, T - 8)], fill=col)
    for _ in range(4):  # scratches
        x, y = rng.randrange(T - 10), rng.randrange(T); ln = rng.randrange(4, 9); dx, dy = rng.choice([(1, 0), (1, 1), (1, -1)])
        for i in range(ln):
            xx, yy = x + dx * i, y + dy * i
            if 0 <= xx < T and 0 <= yy < T: px[xx, yy] = tuple(clamp(v * 1.2 + 6) for v in px[xx, yy])
    for _ in range(7):  # paint chips as 2 px blobs near the seams and bottoms
        x, y = rng.randrange(T - 3), rng.choice([rng.randrange(T), T - rng.randrange(1, 12)])
        for dx, dy in ((0, 0), (1, 0), (0, 1)):
            if y + dy < T: px[x + dx, y + dy] = tuple(clamp(v * 0.55) for v in px[x + dx, y + dy])
    return quantize(im, base) if snap else im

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
    if kind == "white": return plated((176, 178, 176), 2, 2, rng, tone=7, noise=3, hatch=True)
    elif kind == "grey": return plated((82, 88, 98), 2, 2, rng, tone=6, stencil=True)
    elif kind == "dark": return plated((46, 48, 54), 2, 2, rng, tone=4)
    elif kind == "accent": return plated((186, 56, 36), 2, 2, rng, tone=5)
    elif kind == "accent2": return plated((222, 146, 30), 2, 2, rng, tone=5)
    elif kind == "metal":
        fill((120, 124, 132)); d.line([(0, 12), (T, 12)], fill=(80, 84, 92)); d.line([(0, 40), (T, 40)], fill=(80, 84, 92))
        for x in range(0, T, 8): d.line([(x, 0), (x, T)], fill=(138, 142, 150))
    elif kind == "nozzle":
        for y in range(T):
            for x in range(T):
                t = y / T; im.putpixel((x, y), (int(255 - 40 * t), int(200 - 150 * t), int(60 - 40 * t)))
        d.ellipse([T // 2 - 14, T // 2 - 14, T // 2 + 14, T // 2 + 14], fill=(255, 245, 200))
    elif kind == "fin_a":
        im = plated((170, 172, 170), 1, 2, rng); d = ImageDraw.Draw(im)
        for y in range(T - 24, T):
            for x in range(0, T):
                if x >= (T - 1) * (1 - (y - (T - 24)) / 23) * 0 + (T - 1 - (y - (T - 24)) * (T / 24)) * 0 + 0 and x >= (T - 1) - (y - (T - 24)) * 2.6:
                    q = im.getpixel((x, y)); im.putpixel((x, y), (int(q[0] * 0.9), int(q[1] * 0.26), int(q[2] * 0.2)))
        return im
    elif kind == "fin_b":
        im = plated((58, 62, 70), 1, 2, rng, tone=4); d = ImageDraw.Draw(im)
        for x in range(-T, T, 16): d.polygon([(x, 10), (x + 8, 10), (x + 8 + 10, 0), (x + 10, 0)], fill=(226, 150, 30))
        return im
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
        im = plated((186, 188, 186), 2, 2, rng, bolts=False, tone=8); cw, ch = T // 4, T // 2
        for cx in range(4):
            for cy in range(2):
                if (cx + cy) % 2 == 0:
                    for y in range(cy * ch, (cy + 1) * ch):
                        for x in range(cx * cw, (cx + 1) * cw):
                            q = im.getpixel((x, y)); im.putpixel((x, y), tuple(int(v * 0.12) for v in q))
        return im
    elif kind == "steel":  # polished stainless: brushed horizontal grain, soft vertical reflection bands, no panel grid
        for y in range(T):
            row = rng.uniform(-4, 4)
            for x in range(T):
                u = x / T
                refl = 14 * math.cos(2 * math.pi * u * 2) + 7 * math.cos(2 * math.pi * u * 3 + 1.2)
                v = 156 + refl + row + rng.uniform(-2, 2)
                im.putpixel((x, y), (int(v), int(v + 4), int(v + 10)))
    elif kind == "foam":
        fill((214, 108, 40), 14)
        for _ in range(90): im.putpixel((rng.randrange(T), rng.randrange(T)), (170, 78, 26))
        d.line([(0, 0), (T, 0)], fill=(160, 74, 26)); d.line([(0, 32), (T, 32)], fill=(170, 80, 30))
    elif kind == "green": return plated((124, 130, 128), 2, 2, rng, tone=6)
    elif kind == "hex":  # black heat-shield tiles, 16 px cells with a lighter grout line
        fill((24, 24, 28), 3)
        for y in range(0, T, 16):
            for x in range(0, T, 16):
                d.rectangle([x, y, x + 14, y + 14], outline=(52, 52, 60)); d.rectangle([x + 2, y + 2, x + 12, y + 12], fill=(30 + rng.randrange(6), 30 + rng.randrange(6), 36))
                d.point((x + 3, y + 3), fill=(70, 70, 80))
    elif kind == "plate": return plated((118, 122, 132), 2, 3, rng)
    return im

PANELLED = set()  # unused now, plated() does the panel variation
_OLD = {"white", "grey", "green", "roll", "foam", "accent", "accent2", "plate", "metal", "dark", "fin_a", "fin_b"}
SOOTED = {"white", "grey", "green", "roll", "foam", "plate", "metal", "fin_a"}

def finish(im, kind, rng):
    """Baked shading: per-panel tone variation, top-to-bottom light falloff, soot near the bottom edge, bevel highlight and shadow."""
    px = im.load()
    if kind in PANELLED:
        for py0 in range(0, T, T // 2):
            for px0 in range(0, T, T // 4):
                k = rng.uniform(-4, 4)
                for y in range(py0, py0 + T // 2):
                    for x in range(px0, px0 + T // 4):
                        r, g, b = px[x, y]; px[x, y] = (max(0, min(255, int(r + k))), max(0, min(255, int(g + k))), max(0, min(255, int(b + k))))
    for y in range(T):
        light = 1.06 - 0.16 * (y / T)
        soot = max(0.0, (y - T * 0.78) / (T * 0.22)) * 0.2 if kind in SOOTED else 0.0
        for x in range(T):
            r, g, b = px[x, y]
            if kind not in ("nozzle", "flame", "glass"):
                r, g, b = r * light, g * light, b * light
            if soot:
                n = 1 - soot * (0.6 + 0.4 * rng.random()); r, g, b = r * n, g * n * 0.97, b * n * 0.93
            px[x, y] = (max(0, min(255, int(r))), max(0, min(255, int(g))), max(0, min(255, int(b))))
    if False:
        for x in range(0, T, T // 4):  # soft seam shadow just right of each panel edge
            for y in range(T):
                r, g, b = px[x, y]; px[x, y] = (int(r * 0.8), int(g * 0.8), int(b * 0.8))
                if x + 1 < T:
                    r, g, b = px[x + 1, y]; px[x + 1, y] = (min(255, int(r * 1.07)), min(255, int(g * 1.07)), min(255, int(b * 1.07)))
    return im

FLAT = "--detailed" not in sys.argv

def make_texture(path, seed):
    rng = random.Random(seed); tex = Image.new("RGB", (NX * T, NY * T))
    for n, (tx, ty) in TILES.items():
        im = tile_img(n, rng)
        if FLAT:  # untextured: one flat colour per material tile (pass --detailed for the plated pixel-art textures)
            px = list(im.get_flattened_data()) if hasattr(im, "get_flattened_data") else list(im.getdata()); c = tuple(sum(p[i] for p in px) // len(px) for i in range(3))
            if n == "roll": c = (232, 232, 236)
            if n == "fin_a": c = (206, 208, 206)
            if n == "fin_b": c = (62, 66, 74)
            im = Image.new("RGB", (T, T), c)
        else: im = finish(im, n, rng)
        tex.paste(im, (tx * T, ty * T))
    tex.save(path)

if __name__ == "__main__":
    root = [a for a in sys.argv[1:] if not a.startswith('--')][0]; mdir = os.path.join(root, "models/rocket/af9"); tdir = os.path.join(root, "textures/model/rockets")
    os.makedirs(mdir, exist_ok=True); os.makedirs(tdir, exist_ok=True)
    for i, fn in enumerate((r_pencil, r_cluster, r_saturn, r_ship)):
        m, name = fn(); v, f = m.write(os.path.join(mdir, name), name, name + ".png"); make_texture(os.path.join(tdir, name + ".png"), 100 + i)
        print(name, v, "verts", f, "faces")
