#!/usr/bin/env python3
"""Data center art (docs/datacenter.md): original pixel art, drawn here, not taken from any mod.

Writes into af9-core/src/main/resources/assets/af9: the rack's block textures, the four module faces (also used by the rack's
screen), the controller overlay of the Evaporation Tower, the item icons of the modules, and
the block models of the rack (single, and the lower / upper half of a tall rack: two racks stacked). The Evaporation Tower itself
is built of GregTech's own casings, it has no blocks or models of its own.
Run: python3 tools/textures/datacenter.py   (needs Pillow)
"""
import json
import os
import random

from PIL import Image, ImageDraw

ROOT = os.path.join(os.path.dirname(__file__), "..", "..", "af9-core", "src", "main", "resources", "assets", "af9")
TEX = os.path.join(ROOT, "textures")
MODELS = os.path.join(ROOT, "models")


def save(img, *path):
    full = os.path.join(TEX, *path)
    os.makedirs(os.path.dirname(full), exist_ok=True)
    img.save(full)


def write_json(path, data):
    full = os.path.join(ROOT, path)
    os.makedirs(os.path.dirname(full), exist_ok=True)
    with open(full, "w") as f:
        json.dump(data, f, indent=2)
        f.write("\n")


def noise(img, amount, seed):
    rnd = random.Random(seed)
    px = img.load()
    for x in range(img.width):
        for y in range(img.height):
            r, g, b, a = px[x, y]
            d = rnd.randint(-amount, amount)
            px[x, y] = (max(0, min(255, r + d)), max(0, min(255, g + d)), max(0, min(255, b + d)), a)


# ---- rack block textures ------------------------------------------------------------------------------------------
# Connected textures: every outside texture of the rack exists with its frame left out on the edges where the rack touches the
# next one (a tall rack's halves, racks side by side). `open_edges` is a string of t, b, l, r (texture top, bottom, left, right).
def frame(d, colour, inset, open_edges):
    """The frame line `inset` pixels in from each edge that is not open."""
    lo, hi = inset, 15 - inset
    if "t" not in open_edges:
        d.line([(lo, lo), (hi, lo)], fill=colour)
    if "b" not in open_edges:
        d.line([(lo, hi), (hi, hi)], fill=colour)
    if "l" not in open_edges:
        d.line([(lo, lo), (lo, hi)], fill=colour)
    if "r" not in open_edges:
        d.line([(hi, lo), (hi, hi)], fill=colour)


def rack_side(open_edges=""):
    side = Image.new("RGBA", (16, 16), (52, 56, 64, 255))
    d = ImageDraw.Draw(side)
    frame(d, (26, 28, 32, 255), 0, open_edges)
    frame(d, (86, 92, 103, 255), 1, open_edges)
    for x, y in ((3, 3), (12, 3), (3, 12), (12, 12)):
        d.point((x, y), fill=(120, 126, 136, 255))
    noise(side, 4, 1)
    return side


def rack_back(open_edges=""):
    back = Image.new("RGBA", (16, 16), (46, 50, 58, 255))
    d = ImageDraw.Draw(back)
    frame(d, (22, 24, 28, 255), 0, open_edges)
    x0 = 0 if "l" in open_edges else 2
    x1 = 15 if "r" in open_edges else 13
    for y in range(2, 14, 2):
        d.line([(x0, y), (x1, y)], fill=(28, 30, 35, 255))
    noise(back, 3, 2)
    return back


def rack_top(open_edges=""):
    top = Image.new("RGBA", (16, 16), (54, 58, 66, 255))
    d = ImageDraw.Draw(top)
    frame(d, (26, 28, 32, 255), 0, open_edges)
    for x in range(3, 13, 2):
        d.line([(x, 3), (x, 12)], fill=(24, 26, 30, 255))
    return top


def masks(letters):
    out = [""]
    for letter in letters:
        out += [m + letter for m in out]
    return out


def rack_textures():
    save(rack_side(), "block", "server_rack_side.png")
    for m in masks("tb"):
        if m:
            save(rack_side(m), "block", "server_rack_side_%s.png" % m)
    inside = Image.new("RGBA", (16, 16), (28, 31, 38, 255))
    d = ImageDraw.Draw(inside)
    for i in range(0, 16, 4):
        d.line([(i, 0), (i, 15)], fill=(40, 44, 52, 255))
        d.line([(0, i), (15, i)], fill=(40, 44, 52, 255))
    save(inside, "block", "server_rack_inside.png")
    save(rack_back(), "block", "server_rack_back.png")
    for m in masks("lrtb"):
        if m:
            save(rack_back(m), "block", "server_rack_back_%s.png" % m)
    save(rack_top(), "block", "server_rack_top.png")
    for m in masks("lr"):
        if m:
            save(rack_top(m), "block", "server_rack_top_%s.png" % m)


# ---- module faces: 96 x 32, three to one --------------------------------------------------------------------------
def module_base(accent):
    img = Image.new("RGBA", (96, 32), (50, 54, 62, 255))
    d = ImageDraw.Draw(img)
    d.rectangle([0, 0, 95, 31], outline=(20, 22, 26, 255))
    d.rectangle([1, 1, 94, 30], outline=(100, 107, 118, 255))
    for x, y in ((3, 3), (92, 3), (3, 28), (92, 28)):
        d.rectangle([x - 1, y - 1, x, y], fill=(130, 136, 146, 255))
    noise(img, 3, hash(accent) & 0xFFFF)
    return img, ImageDraw.Draw(img)


def computing():
    img, d = module_base("c")
    d.rectangle([8, 5, 63, 26], fill=(72, 36, 140, 255), outline=(30, 14, 60, 255))
    rnd = random.Random(7)
    colors = [(255, 191, 64), (74, 222, 128), (96, 165, 250), (248, 113, 113), (255, 255, 255), (74, 222, 128)]
    for cx in range(4):
        for cy in range(3):
            x0, y0 = 10 + cx * 13, 7 + cy * 6
            d.rectangle([x0, y0, x0 + 11, y0 + 4], outline=(96, 54, 170, 255))
            if rnd.random() < 0.6:
                d.rectangle([x0 + 2, y0 + 1, x0 + 4, y0 + 2], fill=rnd.choice(colors))
    for y in range(8, 25, 3):
        d.line([(70, y), (88, y)], fill=(16, 17, 20, 255))
    d.rectangle([84, 4, 90, 6], fill=(74, 222, 128, 255))
    return img


def badge():
    img, d = module_base("b")
    d.rectangle([8, 8, 40, 24], fill=(20, 22, 26, 255), outline=(90, 96, 106, 255))
    d.rectangle([12, 13, 36, 19], fill=(14, 15, 18, 255))
    d.rectangle([10, 10, 38, 11], fill=(255, 193, 7, 255))  # the card in the slot
    d.rectangle([50, 8, 86, 24], fill=(18, 40, 62, 255), outline=(60, 120, 170, 255))
    d.rectangle([54, 12, 70, 14], fill=(250, 204, 21, 255))
    d.rectangle([54, 17, 80, 18], fill=(96, 165, 250, 255))
    d.rectangle([54, 20, 66, 21], fill=(96, 165, 250, 255))
    d.rectangle([84, 4, 90, 6], fill=(74, 222, 128, 255))
    return img


def hosting():
    img, d = module_base("h")
    for i, y in enumerate((6, 17)):
        d.rectangle([8, y, 52, y + 8], fill=(14, 15, 18, 255), outline=(90, 96, 106, 255))
        d.rectangle([12, y + 3, 40, y + 5], fill=(30, 33, 38, 255))
        d.rectangle([44, y + 3, 48, y + 5], fill=(41, 182, 246, 255) if i == 0 else (74, 222, 128, 255))
    d.rectangle([60, 6, 88, 25], fill=(16, 52, 84, 255), outline=(41, 182, 246, 255))
    d.rectangle([64, 10, 84, 12], fill=(125, 211, 252, 255))
    d.rectangle([64, 15, 78, 16], fill=(56, 140, 200, 255))
    d.rectangle([64, 19, 74, 20], fill=(56, 140, 200, 255))
    d.rectangle([84, 4, 90, 6], fill=(74, 222, 128, 255))
    return img


def storage():
    """A drive bay: ten upright cell slots side by side. The renderer slides the inserted cells in as vertical bars in the colour
    of the cell, with a status light below each slot (see ServerRackRender.drawCells)."""
    img, d = module_base("s")
    for k in range(10):
        x0 = 8 + k * 7
        d.rectangle([x0 - 1, 5, x0 + 5, 29], fill=(26, 28, 33, 255))  # the frame of the slot
        d.rectangle([x0, 6, x0 + 4, 24], fill=(10, 11, 13, 255), outline=(78, 84, 94, 255))
        d.rectangle([x0 + 1, 26, x0 + 3, 28], fill=(16, 17, 20, 255))  # the socket of the status light
    d.rectangle([84, 4, 90, 6], fill=(74, 222, 128, 255))
    return img


def network():
    """Network ports with link lights and an antenna plate."""
    img, d = module_base("n")
    for i in range(4):
        x0 = 8 + i * 14
        d.rectangle([x0, 9, x0 + 10, 21], fill=(10, 11, 13, 255), outline=(96, 102, 112, 255))
        d.rectangle([x0 + 2, 11, x0 + 8, 16], fill=(28, 30, 35, 255))
        d.rectangle([x0 + 3, 18, x0 + 4, 19], fill=(102, 187, 106, 255))
        d.rectangle([x0 + 6, 18, x0 + 7, 19], fill=(255, 193, 7, 255) if i % 2 else (102, 187, 106, 255))
    d.rectangle([68, 8, 88, 24], fill=(18, 48, 30, 255), outline=(102, 187, 106, 255))
    d.line([(72, 20), (78, 12)], fill=(165, 214, 167, 255))
    d.line([(78, 12), (84, 20)], fill=(165, 214, 167, 255))
    d.rectangle([76, 20, 80, 21], fill=(165, 214, 167, 255))
    d.rectangle([84, 4, 90, 6], fill=(74, 222, 128, 255))
    return img


def coprocessing(chips=4, tint=(255, 112, 67)):
    """A row of small chips on a heat spreader with a fan grille: more steps at once."""
    img, d = module_base("p")
    for i in range(chips):
        x0 = 8 + i * 15
        d.rectangle([x0, 8, x0 + 11, 24], fill=(14, 15, 18, 255), outline=tuple(c * 2 // 3 for c in tint) + (255,))
        d.rectangle([x0 + 3, 12, x0 + 8, 20], fill=tint + (255,), outline=tuple(c // 2 for c in tint) + (255,))
        d.rectangle([x0 + 5, 14, x0 + 6, 18], fill=(255, 204, 128, 255))
    for y in range(8, 25, 3):
        d.line([(70, y), (88, y)], fill=(16, 17, 20, 255))
    d.rectangle([84, 4, 90, 6], fill=(74, 222, 128, 255))
    return img


def modules():
    faces = {"computing_module": computing(), "badge_module": badge(), "hosting_module": hosting(),
             "storage_bay_module": storage(), "network_module": network(),
             "co_processing_module": coprocessing(3, (255, 112, 67)),
             "co_processing_module_iv": coprocessing(4, (66, 165, 245)),
             "co_processing_module_uv": coprocessing(4, (186, 104, 200))}
    for name, face in faces.items():
        save(face, "entity", "rack", name + ".png")
        icon = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
        small = face.resize((16, 5), Image.NEAREST)
        # a slim box in perspective: the face, a top and a dark side
        d = ImageDraw.Draw(icon)
        d.polygon([(1, 5), (13, 5), (15, 3), (3, 3)], fill=(86, 92, 102, 255))
        icon.paste(small, (1, 5))
        d = ImageDraw.Draw(icon)
        d.rectangle([1, 10, 13, 12], fill=(24, 26, 30, 255))
        d.polygon([(13, 5), (15, 3), (15, 8), (13, 10)], fill=(30, 33, 38, 255))
        save(icon, "item", name + ".png")


def overlay(directory, window, glow):
    """Front of a controller: a window with a screen (and a door for the tower)."""
    for active in (False, True):
        img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
        d = ImageDraw.Draw(img)
        d.rectangle([3, 3, 12, 8], fill=(14, 16, 20, 255), outline=(150, 156, 166, 255))
        d.rectangle([4, 4, 11, 7], fill=(window if active else (24, 40, 46)) + (255,))
        d.rectangle([4, 11, 6, 12], fill=((74, 222, 128) if active else (160, 50, 50)) + (255,))
        d.rectangle([8, 11, 11, 11], fill=(90, 96, 106, 255))
        save(img, "block", "multiblock", directory, "overlay_front_active.png" if active else "overlay_front.png")
        em = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
        de = ImageDraw.Draw(em)
        de.rectangle([4, 4, 11, 7], fill=(glow if active else (24, 60, 70)) + (255,))
        de.rectangle([4, 11, 6, 12], fill=((74, 222, 128) if active else (160, 50, 50)) + (255,))
        save(em, "block", "multiblock", directory,
             "overlay_front_active_emissive.png" if active else "overlay_front_emissive.png")


# ---- models --------------------------------------------------------------------------------------------------------
def face(texture, uv=(0, 0, 16, 16), cull=None):
    f = {"uv": list(uv), "texture": texture}
    if cull:
        f["cullface"] = cull
    return f


def box(frm, to, tex, faces=("down", "up", "north", "south", "west", "east")):
    return {"from": frm, "to": to, "faces": {f: face(tex) for f in faces}}


def rack_model(name, stack, west, east):
    """The rack's open front: rails left and right, plates, a backplate set back (north is the front). `stack` is single, lower or
    upper: a side without its plate is open to the rack stacked there, so the two halves of a tall rack form one cabinet.
    `west` / `east`: a rack touches this one on that model side. The outside textures lose their frame on every edge that joins."""
    bottom = stack != "upper"
    top = stack != "lower"
    lo, hi = (1 if bottom else 0), (15 if top else 16)
    side_mask = {"single": "", "lower": "t", "upper": "b"}[stack]
    top_mask = ("l" if west else "") + ("r" if east else "")
    back_mask = ("l" if west else "") + ("r" if east else "") + side_mask
    side_tex = "af9:block/server_rack_side" + ("_" + side_mask if side_mask else "")
    top_tex = "af9:block/server_rack_top" + ("_" + top_mask if top_mask else "")
    back_tex = "af9:block/server_rack_back" + ("_" + "".join(sorted(back_mask, key="lrtb".index)) if back_mask else "")
    els = [
        {"from": [0, 0, 0], "to": [1, 16, 16],
         "faces": {f: face("#sideEnd" if f == "west" else "#side") for f in ("down", "up", "north", "south", "west", "east")}},
        {"from": [15, 0, 0], "to": [16, 16, 16],
         "faces": {f: face("#sideEnd" if f == "east" else "#side") for f in ("down", "up", "north", "south", "west", "east")}},
        box([1, lo, 8], [15, hi, 16], "#inside", ("north",)),
        {"from": [1, lo, 8], "to": [15, hi, 16], "faces": {"south": face("#backPanel")}},
    ]
    if bottom:
        els.append(box([1, 0, 0], [15, 1, 16], "#side"))
    if top:
        els.append({"from": [1, 15, 0], "to": [15, 16, 16],
                    "faces": {f: face("#topUp" if f == "up" else "#top") for f in
                              ("down", "up", "north", "south", "west", "east")}})
    write_json("models/block/%s.json" % name, {
        "parent": "minecraft:block/block",
        "textures": {"side": "af9:block/server_rack_side", "sideEnd": side_tex, "inside": "af9:block/server_rack_inside",
                     "back": "af9:block/server_rack_back", "backPanel": back_tex, "top": "af9:block/server_rack_top",
                     "topUp": top_tex, "particle": "af9:block/server_rack_side"},
        "elements": els,
    })


def rack_models():
    for stack in ("single", "lower", "upper"):
        for west in (False, True):
            for east in (False, True):
                name = "server_rack" + ("" if stack == "single" else "_" + stack)
                if west or east:
                    name += "_" + ("w" if west else "") + ("e" if east else "")
                rack_model(name, stack, west, east)


def blocks_and_items():
    for name in ("computing_module", "badge_module", "hosting_module", "storage_bay_module", "network_module",
                 "co_processing_module", "co_processing_module_iv", "co_processing_module_uv"):
        write_json("models/item/%s.json" % name, {"parent": "minecraft:item/generated",
                                                  "textures": {"layer0": "af9:item/" + name}})


if __name__ == "__main__":
    rack_textures()
    modules()
    overlay("evaporation_tower", (180, 230, 255), (120, 210, 255))
    rack_models()
    blocks_and_items()
    print("done")
