#!/usr/bin/env python3
"""The ocean and Arctic biomes of Novigen: colours, animals, features and tags in one place.

Run from the repo root with the game's own data (unpacked "data/minecraft/worldgen/biome" of 1.20.1): python3 tools/gen_sea_biomes.py <folder with data/>
The nine oceans of the game keep their ids (other mods look for them) and get new colours; Breakaway Ocean, Arctic Serene, The Arctic and Arctic Tundra are new.
Sea grass, kelp, corals, floor discs and ice come from Novigen's own passes, so the game's features for them are taken out."""
import json, os, sys

R = os.path.join("novigen", "src", "main", "resources", "data")
GAME = os.path.join(sys.argv[1], "data", "minecraft", "worldgen", "biome")


def write(path, data):
    path = os.path.join(R, path)
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", newline="\n") as f:
        json.dump(data, f, indent=2)
        f.write("\n")


def game(name):
    with open(os.path.join(GAME, name + ".json")) as f:
        return json.load(f)


OWN_PASSES = {"minecraft:" + n for n in (
    "seagrass_warm", "seagrass_normal", "seagrass_cold", "seagrass_deep", "seagrass_deep_cold", "seagrass_deep_warm", "seagrass_simple", "kelp_warm", "kelp_cold",
    "warm_ocean_vegetation", "sea_pickle", "disk_sand", "disk_clay", "disk_gravel", "iceberg_packed", "iceberg_blue", "blue_ice")}
NOT_IN_THE_ICE = OWN_PASSES | {"minecraft:" + n for n in (
    "freeze_top_layer", "trees_water", "trees_snowy", "flower_default", "patch_grass_badlands", "brown_mushroom_normal", "red_mushroom_normal", "patch_sugar_cane",
    "patch_pumpkin", "lake_lava_surface", "spring_water")}


def features(biome, without):
    return [[f for f in step if f not in without] for step in biome["features"]]


def colour(h):
    return int(h, 16)


# ---------------------------------------------------------------------- the seas: water from above, water from inside, sky
# The water from above has the colours the game itself gives its oceans
SEAS = {
    "warm_ocean": ("43d5ee", "0a8fe0", "74baff"),
    "lukewarm_ocean": ("45adf2", "0a7fe0", "76b4ff"),
    "deep_lukewarm_ocean": ("45adf2", "0a7fe0", "76b4ff"),
    "ocean": ("3f76e4", "0868d0", "7ba9ff"),
    "deep_ocean": ("3f76e4", "0868d0", "7ba9ff"),
    "cold_ocean": ("3d57d6", "0550b0", "84a8e0"),
    "deep_cold_ocean": ("3d57d6", "0550b0", "84a8e0"),
    "frozen_ocean": ("3650b4", "0a3f8f", "8bb0e8"),
    "deep_frozen_ocean": ("3650b4", "0a3f8f", "8bb0e8"),
}
FISHY = {  # the game's own animals, on top of the ones in the spawn lists below
    "warm": {"water_creature": [("squid", 6, 2, 4), ("dolphin", 4, 2, 4)], "water_ambient": [("tropical_fish", 30, 8, 8), ("pufferfish", 8, 1, 3)]},
    "lukewarm": {"water_creature": [("squid", 6, 1, 3), ("dolphin", 5, 2, 4)], "water_ambient": [("cod", 10, 3, 6), ("tropical_fish", 20, 6, 8), ("pufferfish", 4, 1, 2)]},
    "ocean": {"water_creature": [("squid", 4, 1, 4), ("dolphin", 4, 2, 5)], "water_ambient": [("cod", 14, 4, 7)]},
    "cold": {"water_creature": [("squid", 4, 1, 4)], "water_ambient": [("cod", 14, 4, 7), ("salmon", 12, 2, 5)]},
    "frozen": {"water_creature": [("squid", 3, 1, 3)], "water_ambient": [("cod", 6, 3, 5), ("salmon", 8, 2, 4)]},
}


def spawners(base, kind, extra=None):
    out = dict(base["spawners"])
    for category, animals in (FISHY[kind] | (extra or {})).items():
        out[category] = [{"type": "minecraft:" + t, "weight": w, "minCount": a, "maxCount": b} for t, w, a, b in animals]
    return out


def effects(base, water, inside, sky, **more):
    return base["effects"] | {"water_color": colour(water), "water_fog_color": colour(inside), "sky_color": colour(sky)} | more


for name, (water, inside, sky) in SEAS.items():
    b = game(name)
    kind = name.replace("deep_", "").replace("_ocean", "")
    frozen = kind == "frozen"
    b["effects"] = effects(b, water, inside, sky)
    b["features"] = features(b, OWN_PASSES | ({"minecraft:freeze_top_layer"} if frozen else set()))
    b["spawners"] = spawners(b, kind)
    write(f"minecraft/worldgen/biome/{name}.json", b)

ICY_LAND = {"creature": [("rabbit", 8, 2, 3), ("fox", 6, 1, 3), ("polar_bear", 3, 1, 2)]}
sea = game("deep_frozen_ocean")
sea.pop("temperature_modifier", None)
sea["creature_spawn_probability"] = 0.035  # herds on the ice here and there, not on every floe
for monster in sea["spawners"]["monster"]:
    if monster["type"] == "minecraft:drowned":
        monster["weight"] = 2  # there is far more dark water here than in the game's own oceans
sea["features"] = features(sea, NOT_IN_THE_ICE)

# Breakaway Ocean: the deep blue water of the game's cold seas between the floes. Temperature 0.0: its snow lies on the ice, but the water stays open (tag novigen:open_sea)
write("novigen/worldgen/biome/breakaway_ocean.json", sea | {
    "temperature": 0.0, "downfall": 0.6, "effects": effects(sea, "3a55c4", "0a3f8f", "88ace4", fog_color=colour("c3d3e6")),
    "spawners": spawners(sea, "frozen", {"creature": [("polar_bear", 2, 1, 2)]})})
# Arctic Serene: the clear, dark water of a still polar sea
write("novigen/worldgen/biome/arctic_serene.json", sea | {
    "temperature": -0.5, "downfall": 0.4, "effects": effects(sea, "2f509c", "0a3580", "8db4ee", fog_color=colour("c8d8ee")),
    "spawners": spawners(sea, "frozen", {"creature": [("polar_bear", 2, 1, 2)]})})

land = game("snowy_plains")
land["features"] = features(land, NOT_IN_THE_ICE)
no_spawns = {k: v for k, v in land["spawners"].items() if k != "creature"}
write("novigen/worldgen/biome/the_arctic.json", land | {
    "temperature": -0.7, "downfall": 0.4, "carvers": {}, "effects": effects(land, "2c4f78", "0f3a63", "8db4ee", fog_color=colour("cbdaee")),
    "spawners": no_spawns | {"creature": [{"type": "minecraft:" + t, "weight": w, "minCount": a, "maxCount": b} for t, w, a, b in (("polar_bear", 2, 1, 2), ("fox", 2, 1, 2))]}})
write("novigen/worldgen/biome/arctic_tundra.json", land | {
    "temperature": 0.16, "downfall": 0.5, "carvers": {},
    "effects": effects(land, "2c4f78", "0f3a63", "8db4ee", fog_color=colour("c6d6ea"), grass_color=colour("7c8250"), foliage_color=colour("7d7c45")),
    "spawners": no_spawns | {"creature": [{"type": "minecraft:" + t, "weight": w, "minCount": a, "maxCount": b} for t, w, a, b in ICY_LAND["creature"]]}})

# ---------------------------------------------------------------------- who lives where
WARM, LUKEWARM = ["minecraft:warm_ocean"], ["minecraft:lukewarm_ocean", "minecraft:deep_lukewarm_ocean"]
OCEAN, COLD = ["minecraft:ocean", "minecraft:deep_ocean"], ["minecraft:cold_ocean", "minecraft:deep_cold_ocean"]
BREAKAWAY, ARCTIC = ["novigen:breakaway_ocean"], ["novigen:arctic_serene", "minecraft:frozen_ocean", "minecraft:deep_frozen_ocean"]
LIFE = {
    "warm": (WARM, [("fusilier", 20, 8, 14), ("manta_ray", 6, 1, 3), ("stingray", 9, 1, 2), ("reef_shark", 6, 1, 2), ("moon_jellyfish", 4, 2, 3)]),
    "lukewarm": (LUKEWARM, [("sardine", 18, 10, 16), ("fusilier", 10, 6, 10), ("stingray", 9, 1, 3), ("manta_ray", 4, 1, 2), ("moon_jellyfish", 9, 2, 5), ("ocean_sunfish", 4, 1, 1),
                            ("reef_shark", 3, 1, 1)]),
    "ocean": (OCEAN, [("sardine", 20, 10, 16), ("humpback_whale", 3, 1, 2), ("blue_shark", 6, 1, 1), ("ocean_sunfish", 5, 1, 1), ("moon_jellyfish", 9, 2, 5), ("spider_crab", 4, 1, 2)]),
    "cold": (COLD, [("sardine", 16, 8, 14), ("lions_mane_jellyfish", 8, 1, 2), ("spider_crab", 9, 1, 3), ("greenland_shark", 4, 1, 1), ("humpback_whale", 3, 1, 2), ("blue_shark", 2, 1, 1),
                    ("crittersandcompanions:dumbo_octopus", 3, 1, 1)]),
    "breakaway": (BREAKAWAY, [("polar_cod", 20, 8, 14), ("beluga", 7, 2, 4), ("narwhal", 3, 1, 3), ("humpback_whale", 2, 1, 1), ("lions_mane_jellyfish", 4, 1, 2), ("spider_crab", 6, 1, 2),
                              ("greenland_shark", 2, 1, 1), ("walrus", 6, 2, 4), ("alexsmobs:orca", 2, 2, 3), ("alexsmobs:seal", 6, 3, 5)]),
    "arctic": (ARCTIC, [("polar_cod", 20, 8, 14), ("narwhal", 7, 2, 4), ("beluga", 5, 2, 3), ("greenland_shark", 4, 1, 1), ("spider_crab", 4, 1, 2), ("walrus", 6, 2, 4),
                        ("alexsmobs:orca", 2, 2, 3), ("alexsmobs:seal", 6, 3, 5)]),
    "tundra": (["novigen:arctic_tundra"], [("walrus", 5, 2, 4), ("alexsmobs:seal", 4, 2, 4)]),
}
for name, (biomes, animals) in LIFE.items():
    write(f"novigen/forge/biome_modifier/sea_life_{name}.json", {"type": "novigen:add_optional_spawns", "biomes": biomes, "spawns": [
        {"type": t if ":" in t else "novigen:" + t, "weight": w, "min": a, "max": b} for t, w, a, b in animals]})

# ---------------------------------------------------------------------- tags
B, S, I, T = "novigen:breakaway_ocean", "novigen:arctic_serene", "novigen:the_arctic", "novigen:arctic_tundra"


def tag(space, name, *values, optional=False):
    """adds to the tag, keeping what other lines of it say"""
    path = f"{space}/tags/worldgen/biome/{name}.json"
    full = os.path.join(R, path)
    data = {"replace": False, "values": []}
    if os.path.exists(full):
        with open(full) as f:
            data = json.load(f)
    have = {v if isinstance(v, str) else v["id"] for v in data["values"]}
    data["values"] += [{"id": v, "required": False} if optional else v for v in values if v not in have]
    write(path, data)


tag("minecraft", "is_overworld", B, S, I, T)
tag("minecraft", "is_ocean", B, S)
tag("minecraft", "is_deep_ocean", S)
tag("minecraft", "has_structure/ocean_ruin_cold", B, S)
tag("minecraft", "has_structure/igloo", I, T)
tag("minecraft", "has_structure/shipwreck_beached", T)
tag("minecraft", "has_structure/mineshaft", I, T)
tag("minecraft", "has_structure/ruined_portal_standard", T)  # none on the ice cap: its red netherrack is the only thing one would see there
tag("minecraft", "has_structure/stronghold", I, T)
tag("minecraft", "polar_bears_spawn_on_alternate_blocks", B, S)
tag("minecraft", "spawns_snow_foxes", I, T)
tag("minecraft", "spawns_white_rabbits", I, T)
tag("minecraft", "spawns_cold_variant_frogs", B, S, I, T)
for name, values in {"is_cold/overworld": (B, S, I, T), "is_snowy": (S, I), "is_water": (B, S), "is_dry/overworld": (I,), "is_wasteland": (I,), "is_sparse/overworld": (I, T),
                     "is_rare": (I, T), "is_icy": (I, T)}.items():
    tag("forge", name, *values)
# Immersive Weathering: icicles last, frost grows and thin ice skins the edges of the floes at night. Its own patches of silt and permafrost are not asked for: the sea
# floor and the tundra are painted with both already, where they belong
tag("immersive_weathering", "icy", B, S, I, T, optional=True)
tag("novigen", "open_sea", B, S, "minecraft:frozen_ocean", "minecraft:deep_frozen_ocean")
