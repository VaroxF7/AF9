#!/usr/bin/env python3
"""Models and textures of the sea animals in novigen.entity.NovigenSeaAnimals (own designs after the real animals, no copied art).

Run from the repo root: python3 tools/gen_sea_animals.py [preview.png]
One source for both: every animal is a handful of boxes on named bones, written as assets/novigen/sea_models/<id>.json for SeaAnimalModel, and a texture painted from the
place of every pixel on the body, so colours run on across the boxes. Units are pixels of the model, y up, the head towards -z, (0, 0, 0) the middle of the animal."""
import json, math, os, random, sys
from PIL import Image, ImageDraw

A = os.path.join("novigen", "src", "main", "resources", "assets", "novigen")
MODELS, TEX = os.path.join(A, "sea_models"), os.path.join(A, "textures", "entity", "sea")
os.makedirs(MODELS, exist_ok=True)
os.makedirs(TEX, exist_ok=True)


def pal(*c):
    return [tuple(int(h[i:i + 2], 16) for i in (0, 2, 4)) for h in c]


def hash3(x, y, z, s=0):
    h = (int(x) * 374761393 + int(y) * 668265263 + int(z) * 2147483647 + s * 1274126177) & 0xffffffff
    h = ((h ^ (h >> 13)) * 1274126177) & 0xffffffff
    return ((h ^ (h >> 16)) & 0xffff) / 65535.0


def noise(x, y, z, size, s=0):
    """smooth value noise 0..1"""
    x, y, z = x / size, y / size, z / size
    fx, fy, fz = math.floor(x), math.floor(y), math.floor(z)
    dx, dy, dz = x - fx, y - fy, z - fz
    dx, dy, dz = (d * d * (3 - 2 * d) for d in (dx, dy, dz))
    v = 0.0
    for i in range(8):
        a, b, c = i & 1, i >> 1 & 1, i >> 2
        v += hash3(fx + a, fy + b, fz + c, s) * (dx if a else 1 - dx) * (dy if b else 1 - dy) * (dz if c else 1 - dz)
    return v


class Animal:
    """`skin(part, x, y, z, n)` gives the colour (r, g, b[, a]) or None at a point of the body; n is the way the face looks"""

    def __init__(self, name, texture=64):
        self.name, self.size = name, texture
        self.bones, self.order, self.cubes = {}, [], []

    def bone(self, name, pivot, parent=None, rot=(0, 0, 0)):
        self.bones[name] = {"parent": parent, "pivot": pivot, "rot": rot}
        self.order.append(name)
        return name

    def box(self, bone, x, y, z, w, h, d, part=None, grow=0.0):
        """the low corner and the size"""
        self.cubes.append({"bone": bone, "at": (x, y, z), "size": (w, h, d), "part": part or bone, "grow": grow})

    def pack(self):
        items = sorted(self.cubes, key=lambda c: -(c["size"][2] + c["size"][1]))
        x = y = row = 0
        W = self.size
        for c in items:
            w, h, d = c["size"]
            cw, ch = 2 * (w + d), d + h
            if x + cw > W:
                x, y, row = 0, y + row, 0
            c["uv"] = (x, y)
            x += cw
            row = max(row, ch)
        self.height = 16
        while self.height < y + row:
            self.height *= 2
        assert max(2 * (c["size"][0] + c["size"][2]) for c in items) <= W, self.name

    def faces(self, c):
        """(texture x, texture y, point, normal) of every pixel of a box"""
        (x, y, z), (w, h, d), (u, v) = c["at"], c["size"], c["uv"]
        for i in range(w):
            for k in range(d):
                yield u + d + i, v + k, (x + i + 0.5, y + h, z + d - k - 0.5), (0, 1, 0)
                yield u + d + w + i, v + k, (x + i + 0.5, y, z + d - k - 0.5), (0, -1, 0)
        for j in range(h):
            yy = y + h - j - 0.5
            for k in range(d):
                yield u + k, v + d + j, (x, yy, z + d - k - 0.5), (-1, 0, 0)
                yield u + d + w + k, v + d + j, (x + w, yy, z + k + 0.5), (1, 0, 0)
            for i in range(w):
                yield u + d + i, v + d + j, (x + i + 0.5, yy, z), (0, 0, -1)
                yield u + d + w + d + i, v + d + j, (x + w - i - 0.5, yy, z + d), (0, 0, 1)

    def paint(self, skin, file=None):
        im = Image.new("RGBA", (self.size, self.height), (0, 0, 0, 0))
        for c in self.cubes:
            for tx, ty, p, n in self.faces(c):
                col = skin(c["part"], p[0], p[1], p[2], n)
                if col is not None:
                    im.putpixel((tx, ty), tuple(col) + ((255,) if len(col) == 3 else ()))
        im.save(os.path.join(TEX, (file or self.name) + ".png"))
        return im

    def write(self):
        """into the game's space: y down, and the pivots relative to the parent bone"""
        out = []
        for n in self.order:
            b = self.bones[n]
            px, py, pz = b["pivot"]
            qx, qy, qz = self.bones[b["parent"]]["pivot"] if b["parent"] else (0, 0, 0)
            rx, ry, rz = b["rot"]
            cubes = []
            for c in self.cubes:
                if c["bone"] == n:
                    (x, y, z), (w, h, d) = c["at"], c["size"]
                    cubes.append({"at": [x - px, -(y + h) + py, z - pz], "size": [w, h, d], "uv": list(c["uv"])} | ({"grow": c["grow"]} if c["grow"] else {}))
            out.append({"name": n} | ({"parent": b["parent"]} if b["parent"] else {}) | {"pivot": [px - qx, -(py - qy), pz - qz]}
                       | ({"rotation": [-rx, ry, -rz]} if any(b["rot"]) else {}) | {"cubes": cubes})
        with open(os.path.join(MODELS, self.name + ".json"), "w", newline="\n") as f:
            f.write(json.dumps({"texture": [self.size, self.height], "bones": out}, indent=1) + "\n")

    # -------------------------------------------------------------------------------- preview

    def view(self, im, yaw=-35, pitch=20, scale=6, size=(360, 260), back=(40, 84, 108)):
        """a plain picture without the game"""
        def matrix(name):
            m = [[1, 0, 0, 0], [0, 1, 0, 0], [0, 0, 1, 0]]
            chain = []
            while name:
                chain.append(name)
                name = self.bones[name]["parent"]
            for n in reversed(chain):
                b = self.bones[n]
                m = mul(m, move(b["pivot"]))
                rx, ry, rz = b["rot"]
                m = mul(m, rotz(rz))
                m = mul(m, roty(ry))
                m = mul(m, rotx(rx))
                m = mul(m, move([-v for v in b["pivot"]]))
            return m
        cam = mul(rotx(-pitch), roty(yaw))
        quads = []
        for c in self.cubes:
            m = mul(cam, matrix(c["bone"]))
            for tx, ty, p, n in self.faces(c):
                col = im.getpixel((tx, ty))
                if col[3] == 0:
                    continue
                N = vec(m, n)
                if N[2] > 0.001 and col[3] == 255 and min(c["size"]) > 0:
                    continue
                a = (1, 0, 0) if n[0] == 0 else (0, 1, 0)
                b = (0, 0, 1) if n[2] == 0 else (0, 1, 0)
                pts = [apply(m, [p[i] + a[i] * s + b[i] * t for i in range(3)]) for s, t in ((-.5, -.5), (.5, -.5), (.5, .5), (-.5, .5))]
                light = 0.72 + 0.28 * max(0, N[1]) + 0.10 * -N[2]
                quads.append((sum(q[2] for q in pts), [(size[0] / 2 + q[0] * scale, size[1] / 2 - q[1] * scale) for q in pts], tuple(min(255, int(v * light)) for v in col[:3]) + (col[3],)))
        pic = Image.new("RGB", size, back)
        d = ImageDraw.Draw(pic, "RGBA")
        for _, q, col in sorted(quads, key=lambda t: -t[0]):
            d.polygon(q, fill=col)
        return pic


def mul(a, b):
    return [[sum(a[i][k] * b[k][j] for k in range(3)) + (a[i][3] if j == 3 else 0) for j in range(4)] for i in range(3)]


def move(p):
    return [[1, 0, 0, p[0]], [0, 1, 0, p[1]], [0, 0, 1, p[2]]]


def rotx(a):
    c, s = math.cos(math.radians(a)), math.sin(math.radians(a))
    return [[1, 0, 0, 0], [0, c, -s, 0], [0, s, c, 0]]


def roty(a):
    c, s = math.cos(math.radians(a)), math.sin(math.radians(a))
    return [[c, 0, s, 0], [0, 1, 0, 0], [-s, 0, c, 0]]


def rotz(a):
    c, s = math.cos(math.radians(a)), math.sin(math.radians(a))
    return [[c, -s, 0, 0], [s, c, 0, 0], [0, 0, 1, 0]]


def apply(m, p):
    return [m[i][0] * p[0] + m[i][1] * p[1] + m[i][2] * p[2] + m[i][3] for i in range(3)]


def vec(m, p):
    return [m[i][0] * p[0] + m[i][1] * p[1] + m[i][2] * p[2] for i in range(3)]


def shade(p, v):
    return p[max(0, min(len(p) - 1, int(v * len(p))))]


def eye(x, y, z, n, at, r=0.75, white=None):
    """the pixel of an eye on the side of a head"""
    if abs(n[0]) and abs(y - at[1]) < r and abs(z - at[2]) < r:
        return (14, 14, 18)
    if white and abs(n[0]) and abs(y - at[1]) < r + 1 and abs(z - at[2]) < r + 1:
        return white
    return None


PICTURES = []


def done(a, skin, file=None, **view):
    im = a.paint(skin, file)
    a.write()
    PICTURES.append((file or a.name, a.view(im, **view), a.view(im, yaw=-90, pitch=0, scale=view.get("scale", 6))))


# ================================================================================================ small fish

def fish(name, length, high, wide, skin, forked=True, scale=9):
    a = Animal(name, 32)
    a.bone("body", (0, 0, 0))
    half = length // 2
    a.box("body", -wide / 2, -high / 2, -half + 2, wide, high, length - 5)
    a.box("body", -wide / 2, -high / 2 + 0.5 if high > 3 else -high / 2, -half - 1, wide, high - (1 if high > 3 else 0), 3, "head")
    a.bone("tail", (0, 0, half - 3), "body")
    a.box("tail", -0.5, -high / 2 + 0.5 if high > 3 else -high / 2, half - 3, 1, max(2, high - 1), 2, "stem")
    a.box("tail", 0, -high / 2 - 1, half - 1, 0, high + 2, 3, "fluke")
    a.box("body", 0, high / 2, -1, 0, 2, 4, "dorsal")
    a.box("body", 0, -high / 2 - 1, 1, 0, 1, 3, "anal")
    a.bone("fin_right", (-wide / 2, -0.5, -half + 3), "body", (0, 0, -40))
    a.box("fin_right", -wide / 2 - 2, -0.5, -half + 3, 2, 0, 2, "fin")
    a.bone("fin_left", (wide / 2, -0.5, -half + 3), "body", (0, 0, 40))
    a.box("fin_left", wide / 2, -0.5, -half + 3, 2, 0, 2, "fin")
    a.pack()

    def paint(part, x, y, z, n):
        if part == "fluke" and forked and abs(y) < 0.9 and z > half + 0.8:
            return None
        if part == "head":
            e = eye(x, y, z, n, (0, 0, -half + 0.5), 0.6)
            if e:
                return e
        return skin(part, x, y, z, n)

    done(a, paint, scale=scale)


SARDINE_BACK, SILVER = pal("1f3a4a", "2c5064", "3f6b7d", "57889a"), pal("8f9ea6", "b1bec4", "cfd9dc", "e9f0f0")


def sardine(part, x, y, z, n):
    h = hash3(x * 2, y * 2, z * 2, 5)
    if part in ("fluke", "dorsal", "anal", "fin"):
        return shade(SARDINE_BACK, 0.35 + 0.4 * h)
    if y > 0.9 or n[1] > 0:
        return shade(SARDINE_BACK, 0.25 + 0.5 * h)
    if 0 < y < 1 and int(z) % 3 == 0:
        return shade(SARDINE_BACK, 0.3)
    return shade(SILVER, 0.45 + 0.25 * y + 0.35 * h)


fish("sardine", 11, 3, 2, sardine)

FUS_BLUE, FUS_YELLOW = pal("1f5fae", "2f7ccb", "4b9ae0", "78bdf0"), pal("c79a1c", "e3b92c", "f5d653", "fbe98c")


def fusilier(part, x, y, z, n):
    h = hash3(x * 2, y * 2, z * 2, 6)
    if part in ("fluke", "stem") or y > 1.2 + z * -0.25 and z > -2 and part != "fin" or part == "dorsal":
        return shade(FUS_YELLOW, 0.4 + 0.5 * h)
    if y < -0.9:
        return shade(FUS_BLUE, 0.75 + 0.25 * h)
    return shade(FUS_BLUE, 0.3 + 0.4 * h)


fish("fusilier", 12, 4, 2, fusilier)

POLAR, PALE = pal("4d4a3c", "656251", "807c67", "9b977f"), pal("a9a896", "c5c5b6", "dcddd1", "eff0e8")


def polar_cod(part, x, y, z, n):
    h = noise(x, y, z, 1.6, 7)
    if part in ("fluke", "dorsal", "anal", "fin"):
        return shade(POLAR, 0.1 + 0.5 * h)
    return shade(POLAR, 0.2 + 0.8 * h) if y > 0.4 or n[1] > 0 else shade(PALE, 0.35 + 0.6 * h)


fish("polar_cod", 13, 3, 2, polar_cod, forked=False)

# ================================================================================================ rays

SLATE = pal("121a22", "1a2630", "25343f", "324450", "435763")
BELLY = pal("a3aeb1", "c2cbcc", "dbe1e0", "f0f3f1")


def manta():
    a = Animal("manta_ray", 128)
    a.bone("body", (0, 0, 0))
    a.box("body", -5, -2, -8, 10, 4, 15)
    a.box("body", -4, -1.5, -10, 8, 3, 2, "face")
    a.box("body", -3, -1, 7, 6, 2, 3, "rump")
    a.box("body", 0, 1, 6, 0, 3, 3, "dorsal")
    for s, side in ((-1, "right"), (1, "left")):
        a.bone("wing_" + side, (5 * s, 0, 0), "body")
        a.box("wing_" + side, -14 if s < 0 else 5, -1, -7, 9, 2, 12, "wing")
        a.bone("tip_" + side, (14 * s, 0, 0), "wing_" + side)
        a.box("tip_" + side, -23 if s < 0 else 14, -0.5, -5, 9, 1, 8, "tip")
        a.bone("horn_" + side, (3.5 * s, 0, -9), "body", (0, 8 * s, 0))
        a.box("horn_" + side, -5 if s < 0 else 3, -1.5, -14, 2, 3, 5, "horn")
    a.bone("tail", (0, 0, 10), "body")
    a.box("tail", -0.5, -0.5, 10, 1, 1, 14, "tail")
    a.pack()

    def skin(part, x, y, z, n):
        ax, h = abs(x), noise(x, 0, z, 2.2, 3)
        if part == "tip":  # swept back to a point
            t = (ax - 14) / 9.0
            if z < -5 + 7.5 * t ** 1.4 or z > 3 + 2.0 * t:
                return None
        if part == "wing":
            t = (ax - 5) / 9.0
            if z < -7 + 2.2 * t ** 1.5 or z > 5 - 2.0 * t:
                return None
        if part == "dorsal" and z - 6 < y - 1:
            return None
        if n[1] < 0 and part not in ("tail", "horn"):
            if part == "body" and 1.4 < ax < 4 and z < -1 and int(z + 20) % 2 == 0:
                return shade(SLATE, 0.6)  # gills
            edge = part == "tip" and ax > 20 or part != "body" and z > 2.6
            return shade(SLATE, 0.8) if edge else shade(BELLY, 0.45 + 0.5 * h)
        if part == "face" and n[2] < 0:
            return shade(SLATE, 0.0) if abs(y) < 0.9 else shade(SLATE, 0.5)  # the wide mouth
        if part in ("face",):
            e = eye(x, y, z, n, (0, 0.5, -8.6), 0.6)
            if e:
                return e
        if n[1] > 0 and part in ("body", "wing") and -5.5 + ax * 0.32 < z < -2.0 + ax * 0.10 and 1.5 < ax < 11:
            return shade(BELLY, 0.15 + 0.5 * h)  # the pale shoulders
        return shade(SLATE, 0.15 + 0.75 * h)

    done(a, skin, scale=5, pitch=35)


manta()

SANDY = pal("6d5b3c", "88734c", "a38c60", "bda678", "d3bf94")
RAY_BLUE = pal("2b7fb8", "4aa6d8", "7fcbec")


def stingray():
    a = Animal("stingray", 64)
    a.bone("body", (0, 0, 0))
    a.box("body", -4, -1, -6, 8, 2, 12)
    a.box("body", -2, 1, -4, 4, 1, 5, "hump")
    for s, side in ((-1, "right"), (1, "left")):
        a.bone("wing_" + side, (4 * s, 0, 0), "body")
        a.box("wing_" + side, -8 if s < 0 else 4, -0.5, -6, 4, 1, 11, "wing")
        a.bone("tip_" + side, (8 * s, 0, 0), "wing_" + side)
        a.box("tip_" + side, -10 if s < 0 else 8, 0, -4, 2, 0, 7, "tip")
    a.bone("tail", (0, 0, 6), "body")
    a.box("tail", -0.5, -0.5, 6, 1, 1, 13, "tail")
    a.box("tail", 0, 0.5, 13, 0, 1, 5, "sting")
    a.pack()

    def skin(part, x, y, z, n):
        ax, h = abs(x), noise(x, 0, z, 2.0, 9)
        if part in ("wing", "tip", "body") and (ax / 10.2) ** 2 + ((z + 0.5) / 7.2) ** 2 > 1.0:
            return None
        if n[1] < 0 and part != "tail":
            return shade(BELLY, 0.4 + 0.5 * h)
        if part == "hump":
            e = eye(x, y, z, n, (0, 1.5, -2.5), 0.6)
            if e:
                return e
        if part in ("tail", "sting"):
            return shade(RAY_BLUE, 0.4) if n[0] and y > 0 else shade(SANDY, 0.2 + 0.4 * h)
        if n[1] > 0 and hash3(int(x * 0.5 + 40), 1, int(z * 0.5 + 40), 4) > 0.62 and int(ax) % 2 == 0 and int(z + 40) % 2 == 0:
            return shade(RAY_BLUE, 0.3 + 0.6 * h)
        return shade(SANDY, 0.15 + 0.8 * h)

    done(a, skin, scale=8, pitch=40)


stingray()

# ================================================================================================ jellyfish

MOON = pal("9fb4cf", "bccbe0", "d8e1ef", "f2f5fb")
RINGS = pal("8f6fae", "b492cc", "d6b9e4")


def jelly(name, bell, rim, arms, size):
    """a bell in two steps, frilled arms under its middle and fine tentacles round the hem"""
    a = Animal(name, size)
    r = 6
    a.bone("bell", (0, 0, 0))
    a.box("bell", -r + 2, 3, -r + 2, 2 * r - 4, 2, 2 * r - 4, "crown")
    a.box("bell", -r, 0, -r, 2 * r, 3, 2 * r, "bell")
    a.bone("hem", (0, 0, 0), "bell")
    for i, (x, z) in enumerate(((-r + 1, 0), (r - 1, 0), (0, -r + 1), (0, r - 1))):
        a.bone("tentacle_%d" % i, (x, 0, z), "hem")
        if x:
            a.box("tentacle_%d" % i, x, -rim, -r + 1, 0, rim, 2 * r - 2, "tentacle")
        else:
            a.box("tentacle_%d" % i, -r + 1, -rim, z, 2 * r - 2, rim, 0, "tentacle")
    for i, turn in enumerate((45, -45)):
        a.bone("arm_%d" % i, (0, 0, 0), "bell", (0, turn, 0))
        a.box("arm_%d" % i, -3, -arms, 0, 6, arms, 0, "arm")
    a.pack()
    return a


def moon_jelly():
    a = jelly("moon_jellyfish", 6, 5, 7, 64)

    def skin(part, x, y, z, n):
        d = math.hypot(x, z)
        if part == "tentacle":
            k = x if abs(x) < 4.9 else z
            return shade(MOON, 0.7) + (120,) if hash3(k + 20, 0, 0, 3) > 0.35 and -y < 2 + 3.5 * hash3(k + 20, 1, 0, 3) else None
        if part == "arm":
            return shade(MOON, 0.5 + 0.5 * hash3(x + 9, y + 20, 0, 1)) + (170,) if abs(x) < 2.6 + 0.8 * math.sin(y * 1.6) - (-y) * 0.16 else None
        if n[1] > 0 and part == "crown":
            for qx, qz in ((-1.7, -1.7), (1.7, -1.7), (-1.7, 1.7), (1.7, 1.7)):  # the four rings
                e = math.hypot(x - qx, z - qz)
                if 0.6 < e < 1.65:
                    return shade(RINGS, 0.3 + 0.5 * hash3(x + 9, 0, z + 9)) + (220,)
        ray = 0.18 if int(math.degrees(math.atan2(z, x)) / 11.25) % 2 else 0.0
        return shade(MOON, 0.35 + 0.05 * d + ray + (0.25 if y < 0.9 else 0.0)) + (135 if part == "bell" else 120,)

    done(a, skin, scale=11, pitch=25)


def lions_mane():
    a = jelly("lions_mane_jellyfish", 6, 26, 16, 64)
    red, hair = pal("6e1f12", "94321b", "ba4c29", "d8733f", "eda263"), pal("a4522a", "c97a45", "e6a873", "f5d0a2")

    def skin(part, x, y, z, n):
        if part == "tentacle":
            k = x if abs(x) < 4.9 else z
            return shade(hair, 0.3 + 0.5 * hash3(k + 20, 2, 0)) + (190,) if hash3(k + 20, 0, 0, 8) > 0.30 and -y < 9 + 17 * hash3(k + 20, 1, 0, 8) else None
        if part == "arm":
            return shade(red, 0.35 + 0.6 * noise(x, y, 0, 1.7)) + (235,) if abs(x) < 3.0 + 0.7 * math.sin(y * 1.1) - (-y) * 0.09 else None
        ray = 0.14 if int(math.degrees(math.atan2(z, x)) / 22.5) % 2 else 0.0
        return shade(red, 0.30 + 0.07 * math.hypot(x, z) * (1 if n[1] else 0.5) + ray + 0.2 * noise(x, y, z, 2)) + (225,)

    done(a, skin, scale=7, pitch=15)


moon_jelly()
lions_mane()

# ================================================================================================ ocean sunfish

MOLA = pal("4b555c", "616d74", "7a878d", "96a2a6", "b3bdbf", "ccd4d3")


def sunfish():
    a = Animal("ocean_sunfish", 128)
    a.bone("body", (0, 0, 0))
    a.box("body", -3, -9, -7, 6, 18, 15)
    a.box("body", -2.5, -6, -11, 5, 12, 4, "head")
    a.box("body", -1.5, -3, -13, 3, 5, 2, "mouth")
    a.bone("clavus", (0, 0, 8), "body")
    a.box("clavus", -1, -9, 8, 2, 18, 3, "clavus")
    a.bone("fin_top", (0, 8, 5), "body")
    a.box("fin_top", -0.5, 8, 2, 1, 15, 6, "fin_top")
    a.bone("fin_bottom", (0, -8, 5), "body")
    a.box("fin_bottom", -0.5, -23, 2, 1, 15, 6, "fin_bottom")
    for s, side in ((-1, "right"), (1, "left")):
        a.bone("fin_" + side, (3 * s, -1, -4), "body", (0, 35 * s, 0))
        a.box("fin_" + side, 3 * s, -3, -4, 0, 4, 4, "fin")
    a.pack()

    def skin(part, x, y, z, n):
        h = noise(x, y, z, 2.6, 12)
        if part in ("fin_top", "fin_bottom"):
            t = (abs(y) - 8) / 15.0
            if z < 2 + 3.6 * t or z > 8 - 0.4 * (1 - t):
                return None
            return shade(MOLA, 0.10 + 0.30 * h)
        if part == "clavus":
            if z > 10 + 0.9 * math.sin(y * 1.1):
                return None
            return shade(MOLA, 0.12 + 0.35 * h)
        if part == "fin":
            return shade(MOLA, 0.15 + 0.3 * h)
        if part == "head":
            e = eye(x, y, z, n, (0, 1.5, -9.5), 0.6, shade(MOLA, 0.95))
            if e:
                return e
        if part == "body" and abs(y) > 8 and (z < -5 or z > 7) or part == "body" and z < -6 and abs(y) > 7:
            return shade(MOLA, 0.30)
        if part == "mouth" and n[2] < 0 and -2 < y < 0.5:
            return shade(MOLA, 0.0)
        return shade(MOLA, 0.42 - 0.018 * y + 0.55 * (h - 0.4) - (0.14 if y > 5 else 0.0))

    done(a, skin, scale=6)


sunfish()

# ================================================================================================ sharks

def shark(name, back, belly, pattern=None, tips=None, blunt=False, pectoral=9):
    a = Animal(name, 128)
    a.bone("body", (0, 0, 0))
    a.box("body", -3.5, -4, -8, 7, 8, 13)
    a.bone("head", (0, 0, -8), "body")
    a.box("head", -3, -3, -14, 6, 6, 6, "head")
    a.box("head", -2.5 if blunt else -2, -1, -18, 5 if blunt else 4, 4 if blunt else 3, 4, "snout")
    a.bone("dorsal", (0, 4, 0), "body")
    a.box("dorsal", -0.5, 4, -2, 1, 4 if blunt else 6, 5, "dorsal")
    for s, side in ((-1, "right"), (1, "left")):
        a.bone("fin_" + side, (3 * s, -3, -5), "body", (0, 0, 20 * s * -1))
        a.box("fin_" + side, -3 - pectoral if s < 0 else 3, -3.5, -6, pectoral, 1, 5, "fin")
    a.bone("tail", (0, 0, 5), "body")
    a.box("tail", -2.5, -3, 5, 5, 6, 9, "rear")
    a.box("tail", -0.5, 3, 9, 1, 2, 3, "dorsal2")
    a.bone("tail2", (0, 0, 14), "tail")
    a.box("tail2", -1.5, -1.5, 14, 3, 3, 7, "stem")
    a.bone("fluke", (0, 0, 20), "tail2")
    a.box("fluke", -0.5, -1, 19, 1, 10, 6, "upper")
    a.box("fluke", -0.5, -6, 19, 1, 5, 4, "lower")
    a.pack()

    def skin(part, x, y, z, n):
        h = noise(x, y, z, 2.4, 21)
        if part == "dorsal":
            t = (y - 4) / (4.0 if blunt else 6.0)
            if z < -2 + 3.4 * t or z > 3 - 0.8 * (1 - t) + 0.4:
                return None
            return tips if tips and t > 0.55 else shade(back, 0.2 + 0.4 * h)
        if part == "dorsal2":
            return None if z < 9 + (y - 3) else shade(back, 0.2 + 0.4 * h)
        if part == "upper":
            t = (y + 1) / 10.0
            if z < 19 + 4.0 * t or z > 22.2 + 3.2 * t:
                return None
            return tips if tips and t > 0.8 else shade(back, 0.2 + 0.4 * h)
        if part == "lower":
            t = (-1 - y) / 5.0
            if z < 19 + 2.0 * t or z > 23 - 0.6 * t:
                return None
            return tips if tips and t > 0.5 else shade(back, 0.3 + 0.4 * h)
        if part == "fin":
            t = (abs(x) - 3) / pectoral
            if z < -6 + 3.6 * t or z > -1 - 0.4 * t:
                return None
            if n[1] < 0:
                return tips if tips and t > 0.75 else shade(belly, 0.6 + 0.3 * h)
            return tips if tips and t > 0.8 else shade(back, 0.25 + 0.5 * h)
        if part == "head":
            e = eye(x, y, z, n, (0, 0.9, -12.4), 0.6)
            if e:
                return e
            if y < -1.2 and y > -2.3 and z < -10 and n[1] == 0:
                return shade(back, 0.0)  # the mouth
        if part == "body" and n[0] and -7.6 < z < -4 and int(z * 1.0 + 20) % 2 == 0 and -2.5 < y < 1.2:
            return shade(back, 0.05)  # gill slits
        line = 0.0 + 0.7 * math.sin(z * 0.5) + (0.8 if part in ("rear", "stem") else 0.0) * -1
        if n[1] < 0 or y < line - 0.6 and n[1] == 0:
            return shade(belly, 0.45 + 0.5 * h)
        c = pattern(x, y, z) if pattern else None
        return c or shade(back, 0.30 + 0.05 * y + 0.55 * (h - 0.35))

    done(a, skin, scale=6)


shark("reef_shark", pal("5a564a", "716c5d", "888272", "a09a88", "b5b09e"), pal("bdb9ab", "d3d0c4", "e6e4da", "f5f4ee"), tips=(28, 26, 26))
shark("blue_shark", pal("1b3563", "25477f", "335c9b", "4675b5", "6392cb"), pal("b4c1cc", "cfd8de", "e5eaec", "f7f9f8"), pectoral=12)


def mottled(x, y, z):
    v = noise(x, y, z, 1.6, 33)
    return (112, 107, 98) if v > 0.74 else (44, 42, 40) if v < 0.2 else None


shark("greenland_shark", pal("38352f", "48443c", "5a554b", "6c675b", "7f796c"), pal("5f5a50", "716b60", "837d70", "958f81"), pattern=mottled, blunt=True, pectoral=7)

# ================================================================================================ whales

HUMP, WHITE = pal("161c22", "1f272f", "2b353e", "3a4650", "4d5a64"), pal("b3bcbe", "cdd4d4", "e2e7e5", "f5f7f4")


def humpback():
    a = Animal("humpback_whale", 256)
    a.bone("body", (0, 0, 0))
    a.box("body", -12, -12, -14, 24, 22, 28)
    a.bone("head", (0, 0, -14), "body")
    a.box("head", -10, -2, -40, 20, 10, 26, "head")
    a.box("head", -8, 0, -46, 16, 6, 6, "nose")
    a.bone("jaw", (0, -4, -14), "head")
    a.box("jaw", -11, -11, -42, 22, 9, 28, "jaw")
    a.box("body", -10, -10, 14, 20, 18, 16, "belly")
    a.box("body", -1.5, 8, 16, 3, 3, 6, "dorsal")
    a.bone("tail", (0, 0, 30), "body")
    a.box("tail", -7, -7, 30, 14, 13, 16, "rear")
    a.bone("tail2", (0, 0, 46), "tail")
    a.box("tail2", -4, -4, 46, 8, 8, 12, "stem")
    a.bone("fluke", (0, 0, 58), "tail2")
    for s, side in ((-1, "right"), (1, "left")):
        a.box("fluke", -20 if s < 0 else 0, -1, 55, 20, 2, 12, "fluke")
        a.bone("fin_" + side, (12 * s, -8, -8), "body", (0, 0, -25 * s))
        a.box("fin_" + side, -38 if s < 0 else 12, -9, -12, 26, 2, 8, "fin")
    a.pack()

    def skin(part, x, y, z, n):
        ax, h = abs(x), noise(x, y, z, 3.4, 41)
        if part == "fluke":
            t = ax / 20.0
            if z < 55 + 9 * t ** 1.3 or z > 65 + 2 * t - 3.0 * (1 - t) * (1 if ax < 3 else 0.3) + 0.8 * math.sin(ax * 1.2):
                return None
            if n[1] < 0 and h > 0.42 and t < 0.85:
                return shade(WHITE, 0.3 + 0.6 * h)  # every whale has its own pattern under the flukes
            return shade(HUMP, 0.15 + 0.6 * h)
        if part == "fin":
            t = (ax - 12) / 26.0
            if z < -12 + 3.0 * t ** 2 + 0.7 * math.sin(ax * 0.9) or z > -4 - 2.4 * t:
                return None
            return shade(WHITE, 0.35 + 0.6 * h) if n[1] < 0 or h + t * 0.25 > 0.45 else shade(HUMP, 0.3 + 0.5 * h)
        if part == "dorsal":
            return None if z < 16 + (y - 8) * 1.5 else shade(HUMP, 0.1 + 0.4 * h)
        if part in ("jaw", "body", "belly") and y < (-3.4 if part == "jaw" else -7.0):
            if part != "belly" and int(ax + 0.5) % 3 == 0 and n[1] < 0 or n[0] and int(-y) % 3 == 0 and part == "jaw":
                return shade(HUMP, 0.6)  # the pleats of the throat
            return shade(WHITE, 0.25 + 0.7 * h) if h > 0.3 else shade(HUMP, 0.75)
        if part in ("head", "nose", "jaw") and (int(ax) % 5 == 2 and int(z + 100) % 6 == 0) and (n[1] > 0 or part == "jaw" and n[0]):
            return shade(HUMP, 1.0)  # knobs, each with a hair
        if part == "head":
            e = eye(x, y, z, n, (0, -1.4, -18), 0.9, shade(HUMP, 0.95))
            if e:
                return e
            if y < -1 and n[1] == 0:
                return shade(HUMP, 0.0)
            if n[1] > 0 and 0.4 < ax < 2 and -22 < z < -18:
                return shade(HUMP, 0.0)  # the blowhole
        if h > 0.80 and y > -4:
            return shade(HUMP, 0.95)
        return shade(HUMP, 0.18 + 0.75 * (h - 0.1) * (0.7 + 0.02 * y))

    done(a, skin, scale=2.6, size=(420, 260))


humpback()


def small_whale(name, palette, skin_extra, tusk):
    a = Animal(name, 128)
    a.bone("body", (0, 0, 0))
    a.box("body", -5.5, -5.5, -8, 11, 11, 16)
    a.bone("head", (0, 0, -8), "body")
    a.box("head", -4.5, -4.5, -14, 9, 8, 6, "head")
    a.box("head", -3.5, -1, -17, 7, 5, 4, "melon")
    a.box("head", -2.5, -3.5, -18, 5, 2, 4, "beak")
    if tusk:
        a.box("head", -2, -1.9, -46, 1, 1, 28, "tusk")
    a.box("body", -4.5, -4.5, 8, 9, 9, 9, "rear")
    a.box("body", -0.5, 5, -2, 1, 1, 10, "ridge")
    a.bone("tail", (0, 0, 17), "body")
    a.box("tail", -3, -3, 17, 6, 6, 8, "stem")
    a.bone("fluke", (0, 0, 25), "tail")
    a.box("fluke", -8, -0.5, 24, 16, 1, 7, "fluke")
    for s, side in ((-1, "right"), (1, "left")):
        a.bone("fin_" + side, (5 * s, -4, -5), "body", (0, 0, -35 * s))
        a.box("fin_" + side, -11 if s < 0 else 5, -4.5, -7, 6, 1, 5, "fin")
    a.pack()

    def skin(part, x, y, z, n):
        ax, h = abs(x), noise(x, y, z, 2.4, 51)
        if part == "fluke" and (z < 24 + 4 * (ax / 8.0) ** 1.5 or z > 30.6 - (1.6 if ax < 1.2 else 0) - 0.02 * ax * ax):
            return None
        if part == "fin" and (z < -7 + 2.0 * (ax - 5) / 6.0 or z > -2 - 1.0 * (ax - 5) / 6.0):
            return None
        if part == "tusk":
            return (232, 224, 200) if int(z + 100) % 3 else (196, 184, 152)
        if part == "head":
            e = eye(x, y, z, n, (0, -0.6, -12), 0.6)
            if e:
                return e
        if part == "beak" and n[1] == 0 and y > -2.4:
            return shade(palette, 0.05)
        return skin_extra(part, x, y, z, n, h)

    done(a, skin, scale=5 if not tusk else 4, size=(420, 260))


BELUGA = pal("b9c6c9", "cfdadb", "e1e9e8", "eef3f1", "fafcfa")
small_whale("beluga", BELUGA, lambda part, x, y, z, n, h: shade(BELUGA, 0.42 + 0.03 * y + 0.5 * h - (0.25 if part == "ridge" else 0)), False)
NARWHAL, NARBELLY = pal("23292d", "343c41", "4a5459", "667176", "879296"), pal("a9b3b3", "c5cecc", "dde4e1", "f0f4f1")


def narwhal(part, x, y, z, n, h):
    v = noise(x, y, z, 1.5, 61)
    if y < -2.5 or n[1] < 0:
        return shade(NARWHAL, 0.8) if v > 0.72 else shade(NARBELLY, 0.3 + 0.6 * h)
    if y < 2 and v > 0.45 + 0.09 * y or v > 0.72:
        return shade(NARBELLY, 0.1 + 0.5 * h)
    return shade(NARWHAL, 0.15 + 0.6 * h)


small_whale("narwhal", NARWHAL, narwhal, True)

# ================================================================================================ spider crab

CRAB = pal("7c2a14", "a03c1b", "c25527", "dd7640", "f0a06c")
JOINT = pal("cdb28c", "e4d0b0", "f4e9d4")


def crab():
    a = Animal("spider_crab", 64)
    a.bone("body", (0, 0, 0))
    a.box("body", -4, -2, -4, 8, 4, 9)
    a.box("body", -3, -1, -6, 6, 3, 2, "face")
    a.box("body", -2, 2, -2, 4, 1, 5, "bump")
    a.box("body", -2.5, 0.5, -8, 1, 1, 2, "stalk")
    a.box("body", 1.5, 0.5, -8, 1, 1, 2, "stalk")
    for s, side in ((-1, "right"), (1, "left")):
        for i, (z, yaw) in enumerate(((-2.5, 32), (-0.5, 10), (1.5, -12), (3.5, -34))):
            leg = "leg_%s_%d" % (side, i)
            a.bone(leg, (4 * s, 0, z), "body", (0, yaw * s, 28 * s))
            a.box(leg, -14 if s < 0 else 4, -0.5, z - 0.5, 10, 1, 1, "thigh")
            a.bone(leg + "_low", (14 * s, 0, z), leg, (0, 0, -78 * s))
            a.box(leg + "_low", -27 if s < 0 else 14, -0.5, z - 0.5, 13, 1, 1, "shin")
        arm = "claw_" + side
        a.bone(arm, (3 * s, 0, -4), "body", (0, 62 * s, 6 * s))
        a.box(arm, -10 if s < 0 else 3, -0.5, -4.5, 7, 1, 1, "thigh")
        a.bone(arm + "_low", (10 * s, 0, -4), arm, (0, 40 * s, -18 * s))
        a.box(arm + "_low", -17 if s < 0 else 10, -1, -5, 7, 2, 2, "claw")
    a.pack()

    def skin(part, x, y, z, n):
        ax, h = abs(x), noise(x, y, z, 1.7, 71)
        if part == "stalk":
            return (16, 16, 20) if z < -7 else shade(CRAB, 0.5)
        if part == "shin" and (ax > 24.5 or int(ax) % 6 == 2) or part == "thigh" and int(ax) % 5 == 4:
            return shade(JOINT, 0.3 + 0.6 * h)
        if part == "claw" and ax > 14.4 and abs(z + 4) < 0.6 and n[1]:
            return shade(CRAB, 0.0)
        if n[1] < 0 or part == "body" and y < -1:
            return shade(JOINT, 0.1 + 0.7 * h)
        if part in ("body", "bump") and hash3(int(x + 20), int(y + 9), int(z + 20), 7) > 0.86:
            return shade(CRAB, 0.95)
        return shade(CRAB, 0.12 + 0.75 * h)

    done(a, skin, scale=5, pitch=25)


crab()

# ================================================================================================ walrus

HIDE = pal("4b2f22", "62402f", "7b533e", "936852", "ab8069", "c09a83")
IVORY = pal("bfae8a", "d9cba9", "ede3c9")


def walrus():
    a = Animal("walrus", 128)
    a.bone("body", (0, 0, 2))
    a.box("body", -8, -7, -8, 16, 15, 17)
    a.bone("head", (0, 5, -8), "body")
    a.box("head", -5, 1, -16, 10, 9, 9, "head")
    a.box("head", -4.5, 1, -19, 9, 5, 3, "muzzle")
    a.box("head", -3.5, -7, -18, 1, 8, 1, "tusk")
    a.box("head", 2.5, -7, -18, 1, 8, 1, "tusk")
    a.box("body", -6, 4, -11, 12, 5, 3, "neck")
    a.bone("rear", (0, -2, 9), "body")
    a.box("rear", -6, -7, 9, 12, 11, 10, "rear")
    for s, side in ((-1, "right"), (1, "left")):
        a.bone("fin_" + side, (7 * s, -4, -4), "body", (0, 0, 0))
        a.box("fin_" + side, -11 if s < 0 else 7, -7, -6, 4, 2, 7, "fin")
        a.bone("foot_" + side, (3 * s, -6, 18), "rear", (0, 14 * s, 0))
        a.box("foot_" + side, -6 if s < 0 else 1, -7, 18, 5, 1, 8, "foot")
    a.pack()

    def skin(part, x, y, z, n):
        ax, h = abs(x), noise(x, y, z, 2.2, 81)
        if part == "tusk":
            return shade(IVORY, 0.4 + 0.6 * hash3(x + 9, y + 9, z))
        if part == "muzzle":
            if n[2] < 0 and y > 4.4 and ax < 1.6 and y < 5.6:
                return (30, 20, 18)
            if hash3(int(x * 2 + 40), int(y * 2 + 40), int(z * 2 + 60), 2) > 0.62 and y < 4.5 and n[1] <= 0:
                return shade(IVORY, 0.8)  # whiskers
            return shade(HIDE, 0.6 + 0.3 * h)
        if part == "head":
            e = eye(x, y, z, n, (0, 6.5, -14.5), 0.6)
            if e:
                return e
        if part in ("fin", "foot"):
            return shade(HIDE, 0.0 + 0.4 * h)
        fold = 0.20 if part in ("body", "neck") and int(z * 0.5 + 0.35 * y + 60) % 3 == 0 else 0.0
        return shade(HIDE, 0.38 + 0.022 * y + 0.7 * (h - 0.4) - fold)

    done(a, skin, scale=6)


walrus()

# ================================================================================================ names, eggs and drops

NAMES = {"fusilier": ("Fusilier", "Füsilier"), "sardine": ("Sardine", "Sardine"), "polar_cod": ("Polar Cod", "Polardorsch"), "manta_ray": ("Manta Ray", "Mantarochen"),
         "stingray": ("Stingray", "Stechrochen"), "reef_shark": ("Reef Shark", "Riffhai"), "moon_jellyfish": ("Moon Jellyfish", "Ohrenqualle"),
         "ocean_sunfish": ("Ocean Sunfish", "Mondfisch"), "blue_shark": ("Blue Shark", "Blauhai"), "humpback_whale": ("Humpback Whale", "Buckelwal"),
         "lions_mane_jellyfish": ("Lion's Mane Jellyfish", "Feuerqualle"), "spider_crab": ("Spider Crab", "Seespinne"), "greenland_shark": ("Greenland Shark", "Grönlandhai"),
         "beluga": ("Beluga", "Beluga"), "narwhal": ("Narwhal", "Narwal"), "walrus": ("Walrus", "Walross")}
DROPS = {"fusilier": "tropical_fish", "sardine": "cod", "polar_cod": "cod", "moon_jellyfish": "slime_ball", "lions_mane_jellyfish": "slime_ball"}
DATA = os.path.join("novigen", "src", "main", "resources", "data", "novigen", "loot_tables", "entities")
os.makedirs(DATA, exist_ok=True)
assert set(NAMES) == {p[0] for p in PICTURES}
for n in NAMES:
    with open(os.path.join(A, "models", "item", n + "_spawn_egg.json"), "w", newline="\n") as f:
        f.write('{\n  "parent": "minecraft:item/template_spawn_egg"\n}\n')
    drop = [{"rolls": 1, "entries": [{"type": "minecraft:item", "name": "minecraft:" + DROPS[n]}]}] if n in DROPS else []
    with open(os.path.join(DATA, n + ".json"), "w", newline="\n") as f:
        f.write(json.dumps({"type": "minecraft:entity", "pools": drop}, indent=2) + "\n")
for code, column, egg in (("en_us", 0, "%s Spawn Egg"), ("de_de", 1, "Spawn-Ei (%s)")):
    path = os.path.join(A, "lang", code + ".json")
    with open(path, encoding="utf-8") as f:
        data = json.load(f)
    for n, name in NAMES.items():
        data["entity.novigen." + n] = name[column]
        data["item.novigen." + n + "_spawn_egg"] = egg % name[column]
    with open(path, "w", encoding="utf-8", newline="\n") as f:
        json.dump(data, f, indent=2, ensure_ascii=False)
        f.write("\n")

# ================================================================================================ preview

if len(sys.argv) > 1:
    w = max(p[1].size[0] for p in PICTURES) + max(p[2].size[0] for p in PICTURES)
    rows = (len(PICTURES) + 1) // 2
    sheet = Image.new("RGB", (w * 2, rows * 262), (20, 40, 52))
    d = ImageDraw.Draw(sheet)
    for i, (n, p, q) in enumerate(PICTURES):
        x, y = (i % 2) * w, i // 2 * 262
        sheet.paste(p, (x, y))
        sheet.paste(q, (x + p.size[0], y))
        d.text((x + 6, y + 4), n, fill=(255, 255, 255))
    sheet.save(sys.argv[1])
