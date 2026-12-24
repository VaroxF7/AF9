#!/usr/bin/env python3
"""Textures, models, block states, loot tables, names and Dynamic Trees data of the corals in NovigenCorals (own drawings, no copied art).

Run from the repo root: python3 tools/gen_reef_assets.py"""
from sea_art import *

TREES = os.path.join(ROOT, "trees", "novigen")
TREE_LOOT = os.path.join(ROOT, "data", "novigen", "loot_tables", "trees", "branches")
for d in [TREE_LOOT] + [os.path.join(TREES, x) for x in ("families", "species", "soil_properties")]:
    os.makedirs(d, exist_ok=True)

SPECIES = {  # palette from dark to light, English and German name
    "staghorn": (pal("7d5630", "a87a48", "cda46c", "e6c997", "faf0d4"), "Staghorn Coral", "Hirschhornkoralle"),
    "pillar": (pal("4a1254", "762082", "a13dab", "c56bca", "e6b0e6"), "Finger Coral", "Fingerkoralle"),
    "plate": (pal("4d4a24", "706a37", "968e50", "bcb47b", "e6e0b8"), "Table Coral", "Tischkoralle"),
    "rose": (pal("6a1638", "98284f", "c4406a", "df6a8b", "f29aae"), "Rose Coral", "Rosenkoralle"),
    "gold": (pal("86440f", "b9691d", "e2982d", "f6c04d", "fde69c"), "Sea Plume", "Seefeder-Gorgonie"),
    "azure": (pal("173c80", "2459b0", "3a84d8", "6fb5f0", "c5e8fc"), "Azure Coral", "Azurkoralle"),
}


def bark(p, seed):
    """living skin of a branch: soft vertical swells with pale polyps in little groups; tiles both ways, as branches of every thickness are cut out of it"""
    c = Pic(seed)
    for x in range(16):
        for y in range(16):
            swell = 0.5 + 0.5 * math.cos(2 * math.pi * (x / 8.0 + 0.12 * math.sin(2 * math.pi * y / 16.0)))
            c.dot(x, y, p, 0.34 + 0.17 * swell + c.r.uniform(-0.11, 0.11))
    for _ in range(17):
        x, y = c.r.randrange(16), c.r.randrange(16)
        c.dot(x, y, p, 0.93)
        c.dot((x + 1) % 16, y, p, 0.72)
        c.dot(x, (y + 1) % 16, p, 0.24)
    return c.image()


def tip(p, seed):
    """the growing end of a branch: paler than its sides"""
    c = Pic(seed)
    for x in range(16):
        for y in range(16):
            c.dot(x, y, p, 0.80 - 0.035 * math.hypot(x - 7.5, y - 7.5) + c.r.uniform(-0.12, 0.12))
    return c.image()


def twigs(c, p, x, y, length, lean, wide, forks, pale=0.35):
    """a branch with side twigs that turn upwards, pale at its tip"""
    n = int(length)
    for i in range(n):
        at = i / max(1.0, n - 1.0)
        cx = x + lean * at ** 0.8
        v = 0.22 + 0.38 * at + (pale if at > 0.8 else 0.0) + c.r.uniform(-0.07, 0.07)
        for k in range(wide if at < 0.55 else 1):
            c.dot(cx + k, y - i, p, v - 0.18 * k)
        if forks and i > 2 and i % 3 == forks % 3 and at < 0.85:
            side = -1 if (i // 3 + forks) % 2 else 1
            twigs(c, p, cx + side, y - i, 2 + (n - i) * 0.45, side * (1.0 + (n - i) * 0.18), 1, 0, pale)


def antlers(p, seed):
    c = Pic(seed)
    for x, n, lean, wide in ((5, 11, -4.2, 1), (10, 12, 4.0, 1), (6, 14, -1.6, 2), (9, 13, 1.6, 1), (7, 16, 0.3, 2)):
        twigs(c, p, x, 15, n, lean, wide, 1 + c.r.randrange(3))
    return c.image()


def bushy(p, seed):
    """fine twigs under a loose cloud of open polyps"""
    c = Pic(seed)
    for x, n, lean in ((5, 10, -4.0), (10, 10, 4.0), (6, 13, -2.0), (9, 13, 2.2), (7, 14, 0.0)):
        twigs(c, [p[0], p[1], p[2]], x, 15, n, lean, 1, 2, 0.1)
    for _ in range(38):
        a, r = c.r.uniform(math.pi * 1.04, math.pi * 1.96), c.r.uniform(0.35, 1.0)
        x, y = 7.5 + 7.4 * r * math.cos(a), 13.5 + 12.6 * r * math.sin(a)
        v = 0.42 + 0.45 * r + c.r.uniform(-0.12, 0.12)
        c.dot(x, y, p, v)
        c.dot(x + 1, y, p, v - 0.12)
        c.dot(x, y + 1, p, v - 0.2)
        if r > 0.7:
            c.dot(x, y - 1, p, 0.97)
    return c.image()


def fingers(p, seed):
    """a few thick blunt fingers with rounded, paler ends"""
    c = Pic(seed)
    for x, n, lean, wide in ((3, 8, -1.6, 3), (10, 9, 1.8, 3), (4, 12, -0.8, 3), (9, 12, 0.8, 3), (6, 15, 0.2, 4)):
        for i in range(n):
            at = i / (n - 1.0)
            for k in range(wide):
                if i == n - 1 and k in (0, wide - 1):
                    continue
                v = 0.30 + 0.30 * at + (0.30 if i > n - 4 else 0.0) - 0.13 * k + (0.22 if c.r.random() < 0.12 else 0.0) + c.r.uniform(-0.05, 0.05)
                c.dot(x + lean * at + k, 15 - i, p, v)
    return c.image()


def spikes(p, seed):
    """many thin straight fingers"""
    c = Pic(seed)
    for i, (x, n, lean, bend) in enumerate(((3, 8, -2.6, -1.0), (4, 12, -2.6, 0.8), (12, 9, 2.6, 1.0), (11, 12, 2.4, -0.6), (6, 15, -1.4, 0.4), (9, 14, 1.6, 0.6), (7, 16, 0.2, 0.0))):
        c.strand(x, 15, n, lean, p, bend=bend, wide=2 if i in (1, 4, 6) else 1, light=(0.16, 1.0))
    return c.image()


def feather(p, seed):
    """a stalk with fine side arms, all in one plane"""
    c = Pic(seed)
    for i in range(1, 15):
        reach = 6.6 * math.sin(math.pi * min(1.0, (i + 3) / 16.0)) ** 0.7
        for side in (-1, 1):
            for k in range(1, int(reach) + 1):
                if (i + (side > 0)) % 2 == 0:
                    c.dot(7.5 + side * k, 15 - i - k * 0.75, p, 0.36 + 0.09 * k + c.r.uniform(-0.08, 0.08))
    c.strand(7, 15, 16, 0.4, p, wide=2, light=(0.12, 0.7))
    return c.image()


def table_top(p, seed):
    """crowded little cups"""
    im = full(p and "table_coral", p, seed, 60, 1.5)
    r = random.Random(seed)
    for _ in range(26):
        im.putpixel((r.randrange(16), r.randrange(16)), p[4] + (255,))
    return im


def table_tufts(p, seed):
    c = Pic(seed)
    for i in range(8):
        x = 1 + i * 2 + c.r.randrange(2)
        c.strand(x, 15, 2 + c.r.randrange(4), c.r.uniform(-0.8, 0.8), p, light=(0.35, 1.0))
    return c.image()


def sprout(p, seed):
    c = Pic(seed)
    for x, n, lean, wide in ((6, 7, -3.0, 1), (9, 8, 3.0, 1), (7, 11, 0.2, 2)):
        twigs(c, p, x, 15, n, lean, wide, 1)
    return c.image()


def anemone(name, dark, light):
    p = pal(*dark, *light)
    c = Pic(sum(map(ord, name)))
    c.blob(8, 13.6, 3.2, 2.8, p, 0.26)
    for x, n, lean, bend in ((5, 5, -3.2, -1.4), (10, 5, 3.4, 1.4), (5, 8, -2.6, 0.8), (10, 8, 2.8, -0.8), (6, 10, -1.6, -0.8), (9, 10, 1.8, 0.8), (7, 11, -0.4, 0.8), (8, 9, 0.6, 0.4)):
        c.strand(x, 12, n, lean, p, bend=bend, light=(0.35, 0.98))
    save(name, c.image(), sway=1.4)


def fern():
    p = pal("14503f", "1f7355", "3a9b6c", "6cc48c", "aee5b0")
    c = Pic(977)
    for x, n, lean in ((5, 13, -2.4), (10, 14, 2.0), (7, 16, 0.2)):
        for i, (px, py) in enumerate(c.strand(x, 15, n, lean, p, light=(0.15, 0.6))):
            if i > 2 and i % 2 == 0:
                for k in range(1, 2 + (n - i) // 4):
                    c.dot(px - k, py - k * 0.6, p, 0.55 + 0.12 * k)
                    c.dot(px + k, py - k * 0.6, p, 0.45 + 0.12 * k)
    save("reef_fern", c.image(), sway=1.6)


# ------------------------------------------------------------------------------------------------ models

def sheet(frm, to, axis, angle, uv=(0, 0, 16, 16), origin=(8, 0, 8)):
    """an upright picture, turned about its foot"""
    flat = frm[2] == to[2]
    faces = {d: {"uv": list(uv), "texture": "#tuft"} for d in (("north", "south") if flat else ("west", "east"))}
    return box(list(frm), list(to), faces, {"origin": list(origin), "axis": axis, "angle": angle}, shade=False)


def tuft_models(name):
    """a round shrub: a cross and four pictures that lean out of it"""
    tex = {"tuft": t(name), "particle": t(name)}
    model(name, None, tex, {"ambientocclusion": False, "elements": [
        sheet((-1, 0, 8), (17, 16, 8), "y", 45), sheet((-1, 0, 8), (17, 16, 8), "y", -45),
        sheet((0, 0, 7), (16, 15, 7), "x", -22.5), sheet((0, 0, 9), (16, 15, 9), "x", 22.5),
        sheet((7, 0, 0), (7, 15, 16), "z", 22.5), sheet((9, 0, 0), (9, 15, 16), "z", -22.5)]})


FACES = {"up": {}, "down": {"x": 180}, "north": {"x": 90}, "south": {"x": 90, "y": 180}, "west": {"x": 90, "y": 270}, "east": {"x": 90, "y": 90}}


def states(name, per_state):
    write(os.path.join(BS, name + ".json"), {"variants": {k: (v if len(v) > 1 else v[0]) for k, v in per_state.items()}})


def living(name, young=None):
    """living coral only comes off whole with silk touch or shears, as the corals of the game do; else it leaves a young one now and then, as leaves do saplings"""
    whole = {"condition": "minecraft:any_of", "terms": [
        {"condition": "minecraft:match_tool", "predicate": {"items": ["minecraft:shears"]}},
        {"condition": "minecraft:match_tool", "predicate": {"enchantments": [{"enchantment": "minecraft:silk_touch", "levels": {"min": 1}}]}}]}
    entries = [{"type": "minecraft:item", "name": "novigen:" + name, "conditions": [whole]}]
    if young:
        entries.append({"type": "minecraft:item", "name": "novigen:" + young, "conditions": [{"condition": "minecraft:random_chance", "chance": 0.12}]})
    write(os.path.join(LT, name + ".json"), {"type": "minecraft:block", "pools": [{"rolls": 1, "entries": [{"type": "minecraft:alternatives", "children": entries}]}]})


NAMES = {"sea_anemone_magenta": ("Magenta Sea Anemone", "Magenta Seeanemone"), "sea_anemone_teal": ("Teal Sea Anemone", "Türkise Seeanemone"), "reef_fern": ("Reef Fern", "Riff-Farn"),
         "table_coral": ("Table Coral Plate", "Tischkorallen-Platte"), "rooty_coral_rubble": ("Rooted Coral Rubble", "Durchwurzelter Korallenschutt")}
DRAW = {"staghorn": antlers, "pillar": fingers, "rose": bushy, "azure": spikes, "gold": feather}

write(os.path.join(MB, "coral_stem_template.json"), {"textures": {"particle": "#stem"}, "elements": [
    box([3, 0, 3], [13, 16, 13], {d: {"texture": "#stem", "uv": [3, 0, 13, 16]} for d in ("north", "south", "east", "west")}
        | {d: {"texture": "#end", "uv": [3, 3, 13, 13], "cullface": d} for d in ("up", "down")})]})

for i, (name, (p, english, german)) in enumerate(SPECIES.items()):
    block, stem, young, branch = name + "_coral_block", name + "_coral_stem", name + "_coral_sprout", name + "_coral_branch"
    save(block, full(block, p, 500 + i, 44, 2.0))
    save(stem, bark(p, 520 + i))
    save(stem + "_end", tip(p, 540 + i))
    save(young, sprout(p, 560 + i))
    NAMES |= {block: (english + " Block", german + "nblock" if german.endswith("e") else german + "-Block"), stem: (english + " Branch", german + "nast" if german.endswith("e") else german + "-Ast"),
              young: ("Young " + english, "Junge " + german), branch: (english, german)}

    model(block, "minecraft:block/cube_all", {"all": t(block)})
    states(block, {"": [{"model": "novigen:block/" + block}]})
    item(block, of_block="novigen:block/" + block)
    loot(block)

    model(stem, "novigen:block/coral_stem_template", {"stem": t(stem), "end": t(stem + "_end")})
    m = "novigen:block/" + stem
    states(stem, {"axis=y": [{"model": m}], "axis=z": [{"model": m, "x": 90}], "axis=x": [{"model": m, "x": 90, "y": 90}]})
    item(stem, of_block=m)
    loot(stem)

    for age, high in enumerate((6, 9, 12, 15)):
        cross = [box([0.8, 0, 8], [15.2, high, 8], {d: {"uv": [0, 0, 16, high], "texture": "#cross"} for d in ("north", "south")},
                     {"origin": [8, 8, 8], "axis": "y", "angle": a, "rescale": True}, shade=False) for a in (45, -45)]
        model("%s_age%d" % (young, age), None, {"cross": t(young), "particle": t(young)}, {"ambientocclusion": False, "elements": cross})
    states(young, {"age=%d" % a: [{"model": "novigen:block/%s_age%d" % (young, a)}] for a in range(4)})
    item(young, t(young))
    loot(young)

    # the tufts on the branches and rocks
    if name in DRAW:
        tuft = name + "_coral"
        NAMES[tuft] = (english, german)
        save(tuft, DRAW[name](p, 580 + i))
        item(tuft, t(tuft))
        living(tuft, young)
        m = "novigen:block/" + tuft
        if name == "gold":  # flat: "side" stands upright when it is laid on its side
            front = [sheet((-1, 0, 8), (17, 18, 8), "y", 0), sheet((0, 0, 8), (16, 17, 8), "y", 22.5)]
            side = [sheet((8, -1, 0), (8, 16, 16), "x", 45)]  # the side arms sweep upwards
            tex = {"tuft": t(tuft), "particle": t(tuft)}
            model(tuft, None, tex, {"ambientocclusion": False, "elements": front})
            model(tuft + "_side", None, tex, {"ambientocclusion": False, "elements": side})
            states(tuft, {"facing=%s,turned=%s" % (f, str(turned).lower()): [({"model": m} | turn | ({"y": 90} if turned else {})) if f in ("up", "down") else {"model": m + "_side"} | turn]
                          for f, turn in FACES.items() for turned in (False, True)})
        else:
            tuft_models(tuft)
            states(tuft, {"facing=" + f: [{"model": m} | turn] if f not in ("up", "down") else [{"model": m} | turn | ({"y": y} if y else {}) for y in (0, 90, 180, 270)] for f, turn in FACES.items()})

    # the same coral as a tree of Dynamic Trees
    write(os.path.join(BS, branch + ".json"), {"variants": {"": {"model": "novigen:block/" + branch}}})
    skin = {"bark": t(stem), "rings": t(stem + "_end")}
    write(os.path.join(MB, branch + ".json"), {"loader": "dynamictrees:branch", "textures": skin})
    write(os.path.join(MI, branch + ".json"), {"parent": "dynamictrees:item/branch", "textures": skin})
    write(os.path.join(TREES, "families", name + "_coral.json"), {"type": "novigen:coral", "common_species": "novigen:%s_coral" % name, "primitive_log": "novigen:" + stem,
        "generate_stripped_branch": False, "fire_proof": True, "max_branch_radius": 7, "primary_thickness": 3 if name == "pillar" else 1, "secondary_thickness": 4 if name == "pillar" else 2,
        "branch_is_ladder": False})
    write(os.path.join(TREES, "species", name + "_coral.json"), {"type": "novigen:coral", "family": "novigen:%s_coral" % name, "leaves_properties": "dynamictrees:bare",
        "acceptable_soils": ["novigen_reef_like"], "generate_seed": False, "generate_sapling": False, "does_rot": False})
    write(os.path.join(TREE_LOOT, name + "_coral.json"), {"type": "minecraft:block", "pools": [{"rolls": 1, "entries": [{"type": "minecraft:item", "name": "novigen:" + stem,
        "functions": [{"function": "dynamictrees:multiply_logs_count"}, {"function": "minecraft:explosion_decay"}]}]},
        {"rolls": 1, "entries": [{"type": "minecraft:item", "name": "novigen:" + young}], "conditions": [{"condition": "minecraft:random_chance", "chance": 0.75}]}]})

# the plate of the table coral: joined plates run into one another, free sides and corners stay two pixels short, which rounds the rim
P = SPECIES["plate"][0]
save("table_coral", table_top(P, 600))
save("table_coral_rim", full("rim", P[1:4], 601, 40, 1.4))
save("table_coral_tufts", table_tufts(P, 602))
TOP, RIM = "#top", "#rim"


def slab(x0, z0, x1, z1):
    around = {d: {"uv": [x0, 0, x1, 3] if d in ("north", "south") else [z0, 0, z1, 3], "texture": RIM} for d in ("north", "south", "east", "west")}
    return box([x0, 0, z0], [x1, 3, z1], around | {"up": {"uv": [x0, z0, x1, z1], "texture": TOP}, "down": {"uv": [x0, z0, x1, z1], "texture": RIM}})


plate = {"top": t("table_coral"), "rim": t("table_coral_rim"), "particle": t("table_coral")}
model("table_coral", None, plate, {"elements": [slab(2, 2, 14, 14)]})
model("table_coral_side", None, plate, {"elements": [slab(2, 0, 14, 2)]})
model("table_coral_corner", None, plate, {"elements": [slab(14, 0, 16, 2)]})
model("table_coral_tufts", None, {"tuft": t("table_coral_tufts"), "particle": t("table_coral")}, {"ambientocclusion": False, "elements": [
    sheet((1, 3, z), (15, 9, z), "y", 0, (1, 10, 15, 16)) for z in (4, 9, 13)] + [sheet((x, 3, 1), (x, 9, 15), "y", 0, (1, 10, 15, 16)) for x in (3, 8, 12)]})
SIDES = ("north", "east", "south", "west")
parts = [{"apply": {"model": "novigen:block/table_coral"}}, {"apply": [{"model": "novigen:block/table_coral_tufts", "y": y} for y in (0, 90, 180, 270)]}]
for i, d in enumerate(SIDES):
    turn = {"y": 90 * i} if i else {}
    parts.append({"when": {d: "true"}, "apply": {"model": "novigen:block/table_coral_side"} | turn})
    parts.append({"when": {d: "true", SIDES[(i + 1) % 4]: "true"}, "apply": {"model": "novigen:block/table_coral_corner"} | turn})
write(os.path.join(BS, "table_coral.json"), {"multipart": parts})
item("table_coral", of_block="novigen:block/table_coral")
living("table_coral", "plate_coral_sprout")

# what the coral trees stand on
write(os.path.join(TREES, "soil_properties", "coral_rubble.json"), {"primitive_soil": "novigen:coral_rubble", "acceptable_soils": ["novigen_reef_like"]})
write(os.path.join(BS, "rooty_coral_rubble.json"), {"variants": {"": {"model": "novigen:block/coral_rubble"}}})

anemone("sea_anemone_magenta", ("5c1456", "93248a"), ("cf4cba", "f08ad8", "ffd0f2"))
anemone("sea_anemone_teal", ("0f4d52", "177a7c"), ("2fb3ab", "74dccb", "d2fbee"))
fern()
for name in ("sea_anemone_magenta", "sea_anemone_teal", "reef_fern"):
    model(name, "minecraft:block/cross", {"cross": t(name)})
    states(name, {"": [{"model": "novigen:block/" + name}]})
    item(name, t(name))
    loot(name)



def tag(tool, values):
    """adds what is missing to a tool's tag; "?" marks blocks that only exist with Dynamic Trees"""
    path = os.path.join(ROOT, "data", "minecraft", "tags", "blocks", "mineable", tool + ".json")
    data = {"replace": False, "values": []}
    if os.path.exists(path):
        with open(path, encoding="utf-8") as f:
            data = json.load(f)
    there = {v if isinstance(v, str) else v["id"] for v in data["values"]}
    data["values"] += [{"id": v[1:], "required": False} if v[0] == "?" else v for v in values if v.lstrip("?") not in there]
    write(path, data)


branches = ["?novigen:%s_coral_branch" % n for n in SPECIES]
tag("pickaxe", ["novigen:%s_coral_%s" % (n, part) for n in SPECIES for part in ("block", "stem")] + ["novigen:table_coral"] + branches)
tag("axe", branches)
tag("shovel", ["novigen:coral_rubble", "?novigen:rooty_coral_rubble"])

for code, column in (("en_us", 0), ("de_de", 1)):
    path = os.path.join(A, "lang", code + ".json")
    if not os.path.exists(path):
        continue
    with open(path, encoding="utf-8") as f:
        data = json.load(f)
    data.update({"block.novigen." + b: n[column] for b, n in NAMES.items()})
    with open(path, "w", encoding="utf-8", newline="\n") as f:
        json.dump(data, f, indent=2, ensure_ascii=False)
        f.write("\n")
