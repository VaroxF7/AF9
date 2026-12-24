"""The drawing and model kit that gen_sea_assets.py and gen_reef_assets.py share: palettes, a brush in shades, swaying strips, block models, loot tables."""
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
