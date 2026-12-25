#!/usr/bin/env python3
"""Textures and models of the weeds that float on the water: sargassum (golden tufts that hang down under a leafy mat) and the roots of the duckweed. Own drawings.

Run from the repo root: python3 tools/gen_float_assets.py"""
from sea_art import *

WEED = pal("22200f", "38351a", "565020", "7a6f29", "a09238", "c9ba5a")
ROOT_GREEN = pal("2f4a1e", "45692a", "6a9440", "a5c477")


def leaf(c, p, x, y, side, v):
    """a small blade beside a stem, with its toothed edge"""
    for k, (dx, dy) in enumerate(((1, 0), (2, 0), (2, 1), (3, 1))):
        c.dot(x + side * dx, y + dy, p, v + 0.10 * (k % 2) - 0.05 * k)


def mat(seed, dense):
    """the leaves on the water, seen from above and from below, with gaps for the light"""
    c = Pic(seed)
    for _ in range(dense):
        x, y, v = c.r.randrange(16), c.r.randrange(16), c.r.uniform(0.18, 0.80)
        if c.r.random() < 0.5:
            cells = ((0, 0), (1, 0), (2, 0), (1, 1)) if c.r.random() < 0.5 else ((0, 0), (1, 0), (2, 1), (3, 1))
        else:
            cells = ((0, 0), (0, 1), (0, 2), (1, 1)) if c.r.random() < 0.5 else ((0, 0), (0, 1), (1, 2), (1, 3))
        for k, (dx, dy) in enumerate(cells):
            c.dot((x + dx) % 16, (y + dy) % 16, WEED, v + 0.07 * k)
    for _ in range(dense // 9):  # the little floats
        c.dot(c.r.randrange(16), c.r.randrange(16), WEED, 0.98)
    return c.image()


def whorl(seed, reach):
    """a ring of leaves round the stem, seen from below"""
    c = Pic(seed)
    for k in range(9):
        a = k * 2 * math.pi / 9 + c.r.uniform(-0.2, 0.2)
        n = reach * c.r.uniform(0.75, 1.0)
        for i in range(int(n)):
            x, y = 7.5 + i * math.cos(a), 7.5 + i * math.sin(a)
            c.dot(x, y, WEED, 0.24 + 0.52 * i / n + c.r.uniform(-0.08, 0.08))
            if i > 1 and i % 2 == 0:
                c.dot(x - math.sin(a), y + math.cos(a), WEED, 0.62)
                c.dot(x + math.sin(a), y - math.cos(a), WEED, 0.40)
    return c.image()


def tuft(seed, length, stems):
    """a bush that hangs down from the upper edge, widest under the mat"""
    c = Pic(seed)
    for k in range(stems):
        u = (k + 0.5) / stems * 2 - 1  # -1 to 1 across
        n = int(length * (1 - 0.42 * abs(u)) * c.r.uniform(0.86, 1.0))
        x0, x1 = 7.5 + u * 3.2, 7.5 + u * 6.6
        for i in range(n):
            t = i / max(1, n - 1)
            x = x0 + (x1 - x0) * math.sin(t * 2.4) + 0.5 * math.sin(i * 1.1 + k)
            c.dot(x, i, WEED, 0.20 + 0.42 * t + c.r.uniform(-0.06, 0.06))
            if i % 2 == k % 2:
                leaf(c, WEED, int(x), i, -1 if (i // 2 + k) % 2 else 1, 0.40 + 0.38 * t + c.r.uniform(-0.08, 0.08))
            if c.r.random() < 0.10:
                c.dot(x + c.r.choice((-1, 1)), i + 1, WEED, 0.98)
    return c.image()


def roots(seed):
    c = Pic(seed)
    for x in range(1, 16, 2):
        n = c.r.randrange(3, 8)
        for i in range(n):
            c.dot(x + (1 if i > 3 and x % 4 == 1 else 0), i, ROOT_GREEN, 0.80 - 0.60 * i / n)
    return c.image()


def flat(y, tex, size=16.0, shade=False, at=(0, 0)):
    lo, hi = 8 - size / 2, 8 + size / 2
    return box([lo + at[0], y, lo + at[1]], [hi + at[0], y, hi + at[1]], {d: {"uv": [0, 0, 16, 16], "texture": tex} for d in ("up", "down")}, shade=shade)


def cross(top, bottom, tex, at=(0, 0)):
    """two upright pictures that cross, from `top` down to `bottom`, `at` pixels beside the middle of the block"""
    uv, x, z = [0, 0, 16, top - bottom], at[0], at[1]
    spin = {"origin": [8 + x, 0, 8 + z], "axis": "y", "angle": 45}
    return [box([x, bottom, 8 + z], [16 + x, top, 8 + z], {d: {"uv": uv, "texture": tex} for d in ("north", "south")}, spin, shade=False),
            box([8 + x, bottom, z], [8 + x, top, 16 + z], {d: {"uv": uv, "texture": tex} for d in ("east", "west")}, spin, shade=False)]


def bush(name, mat, tuft, ring, length, at, rings):
    """a mat with a bush under it that hangs `at` pixels beside the middle, so that no rows show"""
    parts = [flat(0.25, "#mat"), flat(-2.4, "#mat", at=(at[1], -at[0]))] + cross(-1.9, -length, "#tuft", at) + [flat(y, "#ring", size, at=at) for y, size in rings]
    model(name, None, {"mat": t("sargassum_mat_%d" % mat), "ring": t("sargassum_whorl_%d" % ring), "tuft": t(tuft), "particle": t("sargassum_mat_0")}, {"ambientocclusion": False, "elements": parts})


for i in range(3):
    save("sargassum_mat_%d" % i, mat(4200 + i, 34 - 5 * i))
for i in range(2):
    save("sargassum_whorl_%d" % i, whorl(4210 + i, 8 - i))
save("sargassum_long", tuft(4221, 16, 7), sway=1.6, hang=True)
save("sargassum_long_2", tuft(4227, 15, 6), sway=1.6, hang=True)
save("sargassum_short", tuft(4223, 9, 6), sway=1.0, hang=True)
save("duckweed_roots", roots(4230))

# The surface of the water lies at -1.8: all but the upper mat hangs below it. That one lies as high as a lily pad, inside the block, because the far terrain of
# Noviux draws only what is inside; without it the weed would be missing there.
for i in range(2):
    model("sargassum_flat_%d" % i, None, {"mat": t("sargassum_mat_%d" % (i + 1)), "particle": t("sargassum_mat_0")}, {"ambientocclusion": False, "elements": [flat(0.25, "#mat")]})
SHORT, LONG = [], []
for i, at in enumerate(((-3, 2), (4, 3), (1, -5))):
    SHORT.append("sargassum_short_%d" % i)
    bush(SHORT[-1], 1 + i % 2, "sargassum_short", 1, 11.9, at, ((-5.0, 13),))
for i, at in enumerate(((-4, 1), (3, 4), (0, -2), (5, -3))):
    LONG.append("sargassum_long_%d" % i)
    bush(LONG[-1], i % 3, "sargassum_long" if i % 2 else "sargassum_long_2", i % 2, 16.0, at, ((-4.8 - 0.4 * i, 15), (-9.4 + 0.5 * i, 11)))
turned = lambda *names: [{"model": "novigen:block/" + n} | ({"y": y} if y else {}) for n in names for y in (0, 90, 180, 270)]
write(os.path.join(BS, "sargassum.json"), {"variants": {"length=0": turned("sargassum_flat_0", "sargassum_flat_1"), "length=1": turned(*SHORT), "length=2": turned(*LONG)}})
item("sargassum", t("sargassum_whorl_0"))
loot("sargassum")

with open(os.path.join(MB, "duckweed.json"), "w", newline="\n") as f:  # its pad as before, with short roots in the water under it
    pad = {"from": [0, 0.25, 0], "to": [16, 0.25, 16], "faces": {"up": {"uv": [16, 0, 0, 16], "texture": "#pad"}, "down": {"uv": [16, 16, 0, 0], "texture": "#pad"}}}
    json.dump({"parent": "novigen:block/floating_pad", "textures": {"pad": "novigen:block/duckweed", "roots": t("duckweed_roots")}, "elements": [pad] + cross(0.2, -7.8, "#roots")}, f, indent=2)
    f.write("\n")

for code, name in (("en_us", "Sargassum"), ("de_de", "Golftang")):
    path = os.path.join(A, "lang", code + ".json")
    with open(path, encoding="utf-8") as f:
        data = json.load(f)
    data["block.novigen.sargassum"] = name
    with open(path, "w", encoding="utf-8", newline="\n") as f:
        json.dump(data, f, indent=2, ensure_ascii=False)
        f.write("\n")
