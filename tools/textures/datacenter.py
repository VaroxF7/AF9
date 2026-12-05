#!/usr/bin/env python3
"""Data center art (docs/datacenter.md): original pixel art, drawn here, not taken from any mod.

Writes into af9-core/src/main/resources/assets/af9: the rack's block textures, the four module faces (also used by the rack's
screen), the Evaporation Tower's casing, louvre and deck textures, the controller overlays of the Coolant Distribution Unit and the
Evaporation Tower, the item icons of the modules, and the block models (the racks' open fronts, the tower's 3D louvre and deck).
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
def rack_textures():
    side = Image.new("RGBA", (16, 16), (42, 45, 51, 255))
    d = ImageDraw.Draw(side)
    d.rectangle([0, 0, 15, 15], outline=(26, 28, 32, 255))
    d.rectangle([1, 1, 14, 14], outline=(58, 62, 70, 255))
    for x, y in ((3, 3), (12, 3), (3, 12), (12, 12)):
        d.point((x, y), fill=(120, 126, 136, 255))
    noise(side, 4, 1)
    save(side, "block", "server_rack_side.png")

    inside = Image.new("RGBA", (16, 16), (16, 18, 22, 255))
    d = ImageDraw.Draw(inside)
    for i in range(0, 16, 4):
        d.line([(i, 0), (i, 15)], fill=(24, 27, 32, 255))
        d.line([(0, i), (15, i)], fill=(24, 27, 32, 255))
    save(inside, "block", "server_rack_inside.png")

    back = Image.new("RGBA", (16, 16), (34, 37, 42, 255))
    d = ImageDraw.Draw(back)
    d.rectangle([0, 0, 15, 15], outline=(22, 24, 28, 255))
    for y in range(2, 14, 2):
        d.line([(2, y), (13, y)], fill=(12, 13, 15, 255))
    noise(back, 3, 2)
    save(back, "block", "server_rack_back.png")

    top = Image.new("RGBA", (16, 16), (46, 49, 56, 255))
    d = ImageDraw.Draw(top)
    d.rectangle([0, 0, 15, 15], outline=(26, 28, 32, 255))
    for x in range(3, 13, 2):
        d.line([(x, 3), (x, 12)], fill=(24, 26, 30, 255))
    save(top, "block", "server_rack_top.png")


# ---- module faces: 96 x 32, three to one --------------------------------------------------------------------------
def module_base(accent):
    img = Image.new("RGBA", (96, 32), (38, 41, 47, 255))
    d = ImageDraw.Draw(img)
    d.rectangle([0, 0, 95, 31], outline=(20, 22, 26, 255))
    d.rectangle([1, 1, 94, 30], outline=(70, 75, 84, 255))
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


def interface():
    img, d = module_base("i")
    for i in range(6):
        x0 = 8 + i * 13
        d.rectangle([x0, 10, x0 + 9, 20], fill=(10, 11, 13, 255), outline=(96, 102, 112, 255))
        d.rectangle([x0 + 2, 12, x0 + 7, 15], fill=(28, 30, 35, 255))
        d.point((x0 + 4, 18), fill=(74, 222, 128, 255) if i % 3 != 2 else (255, 193, 7, 255))
    d.rectangle([8, 24, 70, 26], fill=(26, 28, 33, 255))
    d.rectangle([84, 4, 90, 6], fill=(74, 222, 128, 255))
    return img


def modules():
    faces = {"computing_module": computing(), "badge_module": badge(), "hosting_module": hosting(),
             "interface_module": interface()}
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


# ---- Evaporation Tower --------------------------------------------------------------------------------------------
def tower_textures():
    cas = Image.new("RGBA", (16, 16), (186, 191, 199, 255))
    d = ImageDraw.Draw(cas)
    d.rectangle([0, 0, 15, 15], outline=(120, 126, 136, 255))
    d.line([(0, 5), (15, 5)], fill=(52, 56, 64, 255))
    d.line([(0, 10), (15, 10)], fill=(52, 56, 64, 255))
    d.line([(0, 6), (15, 6)], fill=(222, 226, 232, 255))
    d.line([(0, 11), (15, 11)], fill=(222, 226, 232, 255))
    for x, y in ((2, 2), (13, 2), (2, 13), (13, 13)):
        d.point((x, y), fill=(96, 102, 112, 255))
    noise(cas, 3, 11)
    save(cas, "block", "evaporation_casing.png")

    vent = Image.new("RGBA", (16, 16), (28, 30, 35, 255))
    d = ImageDraw.Draw(vent)
    for y in (3, 7, 11):
        d.rectangle([1, y, 14, y + 1], fill=(232, 236, 242, 255))
        d.line([(1, y + 2), (14, y + 2)], fill=(90, 96, 106, 255))
    d.rectangle([0, 0, 15, 15], outline=(70, 75, 84, 255))
    save(vent, "block", "evaporation_vent.png")

    deck = Image.new("RGBA", (16, 16), (44, 47, 54, 255))
    d = ImageDraw.Draw(deck)
    d.rectangle([0, 0, 15, 15], outline=(26, 28, 32, 255))
    for i in range(2, 15, 3):
        d.line([(i, 1), (i, 14)], fill=(36, 38, 44, 255))
    noise(deck, 4, 5)
    save(deck, "block", "evaporation_deck.png")

    rail = Image.new("RGBA", (16, 16), (250, 204, 21, 255))
    d = ImageDraw.Draw(rail)
    d.rectangle([0, 0, 15, 15], outline=(190, 150, 8, 255))
    save(rail, "block", "evaporation_rail.png")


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


def rack_model(name, bottom, top):
    """The rack's open front: rails left and right, plates, a backplate set back (north is the front)."""
    y0, y1 = (0 if bottom else -1), (16 if top else 17)
    els = [
        box([0, 0, 0], [1, 16, 16], "#side"),
        box([15, 0, 0], [16, 16, 16], "#side"),
        box([1, 1, 8], [15, 15, 16], "#inside", ("north",)),
        {"from": [1, 1, 8], "to": [15, 15, 16], "faces": {"south": face("#back")}},
    ]
    if bottom:
        els.append(box([1, 0, 0], [15, 1, 16], "#side"))
    else:
        els.append({"from": [1, 0, 0], "to": [15, 0.01, 16], "faces": {"up": face("#inside")}})
    if top:
        els.append(box([1, 15, 0], [15, 16, 16], "#top"))
    write_json("models/block/%s.json" % name, {
        "parent": "minecraft:block/block",
        "textures": {"side": "af9:block/server_rack_side", "inside": "af9:block/server_rack_inside",
                     "back": "af9:block/server_rack_back", "top": "af9:block/server_rack_top",
                     "particle": "af9:block/server_rack_side"},
        "elements": els,
    })


def tower_models():
    cube = {"parent": "minecraft:block/cube_all", "textures": {"all": "af9:block/evaporation_casing"}}
    write_json("models/block/evaporation_casing.json", cube)
    # louvres: a dark core and three white slats on each of the four sides, standing out a pixel
    els = [box([0, 0, 0], [16, 16, 16], "#vent")]
    for y in (3, 7, 11):
        els.append({"from": [0, y, -0.5], "to": [16, y + 2, 0], "faces": {"north": face("#vent", (0, 3, 16, 5)),
                                                                          "up": face("#vent", (0, 3, 16, 5))}})
        els.append({"from": [0, y, 16], "to": [16, y + 2, 16.5], "faces": {"south": face("#vent", (0, 3, 16, 5)),
                                                                           "up": face("#vent", (0, 3, 16, 5))}})
        els.append({"from": [-0.5, y, 0], "to": [0, y + 2, 16], "faces": {"west": face("#vent", (0, 3, 16, 5)),
                                                                          "up": face("#vent", (0, 3, 16, 5))}})
        els.append({"from": [16, y, 0], "to": [16.5, y + 2, 16], "faces": {"east": face("#vent", (0, 3, 16, 5)),
                                                                           "up": face("#vent", (0, 3, 16, 5))}})
    write_json("models/block/evaporation_vent.json", {
        "parent": "minecraft:block/block",
        "textures": {"vent": "af9:block/evaporation_vent", "particle": "af9:block/evaporation_vent"}, "elements": els})
    # deck: the roof plate, a post at every corner and a yellow rail between them
    els = [box([0, 0, 0], [16, 14, 16], "#deck", ("down", "north", "south", "west", "east")),
           box([0, 14, 0], [16, 16, 16], "#deck", ("up",))]
    for x in (0, 14):
        for z in (0, 14):
            els.append(box([x, 16, z], [x + 2, 26, z + 2], "#rail"))
    for (a, b) in (((2, 16, 0), (14, 26, 2)),):
        pass
    els.append(box([2, 24, 0], [14, 26, 1], "#rail"))
    els.append(box([2, 24, 15], [14, 26, 16], "#rail"))
    els.append(box([0, 24, 2], [1, 26, 14], "#rail"))
    els.append(box([15, 24, 2], [16, 26, 14], "#rail"))
    write_json("models/block/evaporation_deck.json", {
        "parent": "minecraft:block/block",
        "textures": {"deck": "af9:block/evaporation_deck", "rail": "af9:block/evaporation_rail",
                     "particle": "af9:block/evaporation_deck"}, "elements": els})


def blocks_and_items():
    for name in ("evaporation_casing", "evaporation_vent", "evaporation_deck"):
        write_json("blockstates/%s.json" % name, {"variants": {"": {"model": "af9:block/" + name}}})
        write_json("models/item/%s.json" % name, {"parent": "af9:block/" + name})
        write_json("../../data/af9/loot_tables/blocks/%s.json" % name, {
            "type": "minecraft:block", "pools": [{"rolls": 1, "entries": [{"type": "minecraft:item", "name": "af9:" + name}],
                                                  "conditions": [{"condition": "minecraft:survives_explosion"}]}]})
    write_json("blockstates/server_rack_top.json", {"variants": {"": {"model": "af9:block/server_rack_top"}}})
    write_json("../../data/af9/loot_tables/blocks/server_rack_top.json", {"type": "minecraft:block", "pools": []})
    for name in ("computing_module", "badge_module", "hosting_module", "interface_module"):
        write_json("models/item/%s.json" % name, {"parent": "minecraft:item/generated",
                                                  "textures": {"layer0": "af9:item/" + name}})


if __name__ == "__main__":
    rack_textures()
    modules()
    tower_textures()
    overlay("coolant_distribution_unit", (96, 200, 255), (60, 170, 255))
    overlay("evaporation_tower", (180, 230, 255), (120, 210, 255))
    rack_model("server_rack", True, True)
    rack_model("tall_server_rack", True, False)
    rack_model("server_rack_top", False, True)
    tower_models()
    blocks_and_items()
    print("done")
