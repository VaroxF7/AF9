#!/usr/bin/env python3
"""Models, block states and drops of the layers of the sea floor that plants grow out of (novigen.block.PlantedLayerBlock).

A tall plant keeps its place and has its foot in the sand; a short one is lifted, so that it is not buried. The pictures are those of the plants themselves.
Run from the repo root: python3 tools/gen_planted_layers.py"""
import copy
import json
import os

ROOT = "novigen/src/main/resources/"
MODELS = ROOT + "assets/novigen/models/block/"
STATES = ROOT + "assets/novigen/blockstates/"
LOOT = ROOT + "data/novigen/loot_tables/blocks/"
GROUNDS = ("sand", "gravel")
SHORT = ("seagrass", "eelgrass", "red_seagrass", "sugar_kelp", "sea_pen", "starfish")
KELP = {"kelp": "minecraft:kelp", "golden_kelp": "novigen:golden_kelp", "giant_kelp": "novigen:giant_kelp"}
GRASS = {"seagrass": "minecraft:seagrass", "tall_seagrass": "minecraft:seagrass", "eelgrass": "novigen:eelgrass", "tall_eelgrass": "novigen:eelgrass"}


def write(path, data):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w") as f:
        f.write(json.dumps(data, indent=2) + "\n")


def plane(a, b, sides, turn=None):
    uv = [0, 0, 16, 16]
    e = {"from": a, "to": b, "shade": False, "faces": {s: {"uv": uv, "texture": "#plant"} for s in sides}}
    if turn:
        e["rotation"] = {"origin": [8, 8, 8], "axis": "y", "angle": turn, "rescale": True}
    return e


def cross():
    return [plane([0.8, 0, 8], [15.2, 16, 8], ("north", "south"), 45), plane([8, 0, 0.8], [8, 16, 15.2], ("west", "east"), 45)]


def fence():
    """four upright planes, two each way"""
    return [plane([0, 0, z], [16, 16, z], ("north", "south")) for z in (4, 12)] + [plane([x, 0, 0], [x, 16, 16], ("west", "east")) for x in (4, 12)]


def lifted(elements, by):
    out = copy.deepcopy(elements)
    for e in out:
        for end in ("from", "to"):
            e[end][1] += by
        if "rotation" in e:
            e["rotation"]["origin"][1] += by
    return out


def lift_of(plant, layers):
    """in sixteenths; grass in steps of a quarter block, its foot at most an eighth deep in the sand"""
    return layers * 2 if plant == "starfish" else layers * 2 // 4 * 4


def cutout(name):
    """a plant of the game with the render type its own block has; returns the model's name"""
    write(MODELS + "planted/" + name + ".json", {"parent": "minecraft:block/" + name, "render_type": "minecraft:cutout"})
    return {"model": "novigen:block/planted/" + name}


def variants(plant):
    """the models a plant is drawn with by its own block state"""
    if plant == "seagrass":
        return [cutout("seagrass")]
    v = json.load(open(STATES + plant + ".json"))["variants"][""]
    return v if isinstance(v, list) else [v]


def lift_model(model, plant, by):
    """a copy of a model higher up; returns its name"""
    if by == 0:
        return model
    name = model.split("/")[-1]
    out = f"{name}_up_{by}"
    if plant == "seagrass":
        data = {"ambientocclusion": False, "render_type": "minecraft:cutout", "textures": {"plant": "minecraft:block/seagrass", "particle": "minecraft:block/seagrass"},
                "elements": lifted(fence(), by)}
    else:
        data = json.load(open(MODELS + name + ".json"))
        if data.get("parent") == "minecraft:block/cross":
            picture = data["textures"]["cross"]
            data = {"ambientocclusion": False, "render_type": "minecraft:cutout", "textures": {"plant": picture, "particle": picture}, "elements": lifted(cross(), by)}
        else:
            data["elements"] = lifted(data["elements"], by)
    write(MODELS + "planted/" + out + ".json", data)
    return "novigen:block/planted/" + out


def item(name):
    return {"type": "minecraft:item", "name": name}


def when(block, plant):
    return {"condition": "minecraft:block_state_property", "block": block, "properties": {"plant": plant}}


SHEARS = {"condition": "minecraft:match_tool", "predicate": {"items": ["minecraft:shears"]}}

for ground in GROUNDS:
    block = f"novigen:planted_{ground}_layer"
    parts = [{"when": {"layers": str(n)}, "apply": {"model": f"novigen:block/{ground}_layer_{n}"}} for n in range(1, 9)]
    for plant in SHORT:
        by_lift = {}
        for n in range(1, 9):
            by_lift.setdefault(lift_of(plant, n), []).append(str(n))
        for by, layers in by_lift.items():
            apply = [dict(v, model=lift_model(v["model"], plant, by)) for v in variants(plant)]
            parts.append({"when": {"plant": plant, "layers": "|".join(layers)}, "apply": apply if len(apply) > 1 else apply[0]})
    parts.append({"when": {"plant": "tall_seagrass"}, "apply": cutout("tall_seagrass_bottom")})
    parts.append({"when": {"plant": "tall_eelgrass"}, "apply": {"model": "novigen:block/tall_eelgrass_bottom"}})
    parts.append({"when": {"plant": "kelp"}, "apply": cutout("kelp_plant")})
    for plant in ("golden_kelp", "giant_kelp"):
        v = variants(plant + "_plant")
        parts.append({"when": {"plant": plant}, "apply": v if len(v) > 1 else v[0]})
    write(STATES + f"planted_{ground}_layer.json", {"multipart": parts})
    drops = [dict(item(d), conditions=[when(block, p), SHEARS]) for p, d in GRASS.items() if d.startswith("minecraft")]
    drops += [dict(item(d), conditions=[when(block, p)]) for p, d in GRASS.items() if d.startswith("novigen")]
    drops += [dict(item("novigen:" + p), conditions=[when(block, p)]) for p in SHORT if p not in GRASS]
    drops += [dict(item(d), conditions=[when(block, p)]) for p, d in KELP.items()]
    write(LOOT + f"planted_{ground}_layer.json", {"type": "minecraft:block", "pools": [{"rolls": 1, "entries": [{"type": "minecraft:alternatives", "children": drops}],
                                                                                        "conditions": [{"condition": "minecraft:survives_explosion"}]}]})

write(STATES + "tall_seagrass_top.json", {"variants": {"": cutout("tall_seagrass_top")}})
write(STATES + "tall_eelgrass_top.json", {"variants": {"": {"model": "novigen:block/tall_eelgrass_top"}}})
write(LOOT + "tall_seagrass_top.json", {"type": "minecraft:block", "pools": [{"rolls": 1, "entries": [item("minecraft:seagrass")], "conditions": [SHEARS]}]})
write(LOOT + "tall_eelgrass_top.json", {"type": "minecraft:block", "pools": [{"rolls": 1, "entries": [item("novigen:eelgrass")], "conditions": [{"condition": "minecraft:survives_explosion"}]}]})
