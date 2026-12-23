package com.af9.core;

import com.af9.core.ai.MobTweaks;

import net.minecraftforge.common.ForgeConfigSpec;

import java.util.List;

/**
 * AF9 Core settings, {@code config/af9-common.toml}.
 */
public final class AF9Config {

    public static final ForgeConfigSpec SPEC;
    /** Whether wafers and chips of creative-mode players contaminate too (spectators never). */
    public static final ForgeConfigSpec.BooleanValue CONTAMINATE_IN_CREATIVE;
    /** Gravity (1 = Earth) inside the magnetic field of a running Orbital Lithography Station. */
    public static final ForgeConfigSpec.DoubleValue FIELD_GRAVITY;
    /** Whether the Photolithography Line and Scanner need Air Conditioning Hatches for their heat load. */
    public static final ForgeConfigSpec.BooleanValue LITHO_AIR_COOLING;
    /** Whether players get a warning above the hotbar near radioactive material. */
    public static final ForgeConfigSpec.BooleanValue RADIATION_HINTS;

    /** Whether a player who joins a world for the first time gets the starter kit. */
    public static final ForgeConfigSpec.BooleanValue STARTER_KIT;

    /** Fuel Loader: tank size (millibuckets), millibuckets per tick into a vehicle or a container, range in blocks. */
    public static final ForgeConfigSpec.IntValue FUEL_LOADER_CAPACITY;
    public static final ForgeConfigSpec.IntValue FUEL_LOADER_TRANSFER;
    public static final ForgeConfigSpec.IntValue FUEL_LOADER_RANGE;

    /** Cargo Rocket: the tier of Ad Astra's rockets it counts as (reach and fuel), tank size in millibuckets. */
    public static final ForgeConfigSpec.IntValue CARGO_ROCKET_TIER;
    public static final ForgeConfigSpec.IntValue CARGO_ROCKET_FUEL;
    /** Cargo Loader: tank size in millibuckets, items moved into the rocket per second. */
    public static final ForgeConfigSpec.IntValue CARGO_LOADER_TANK;
    public static final ForgeConfigSpec.IntValue CARGO_LOADER_ITEMS;
    public static final ForgeConfigSpec.BooleanValue CARGO_LAUNCH_ON_SELECT;

    /** Snow below trees: in chunks as they are generated, and while it snows. */
    public static final ForgeConfigSpec.BooleanValue SNOW_IN_NEW_CHUNKS;
    public static final ForgeConfigSpec.BooleanValue SNOW_WHILE_SNOWING;
    /** Biomes (their ids) without snow below trees. */
    public static final ForgeConfigSpec.ConfigValue<List<? extends String>> SNOW_EXCLUDED_BIOMES;

    /** Mobs turn their heads with a table instead of the exact angle, except these (their ids). */
    public static final ForgeConfigSpec.BooleanValue MOB_FAST_LOOK;
    public static final ForgeConfigSpec.ConfigValue<List<? extends String>> MOB_FAST_LOOK_EXCLUDED;
    /** Behaviours taken away from mobs, as mob=goal. */
    public static final ForgeConfigSpec.ConfigValue<List<? extends String>> MOB_REMOVED_GOALS;

    static {
        ForgeConfigSpec.Builder builder = new ForgeConfigSpec.Builder();
        builder.comment("Wafers and chips in a player's inventory turn into contaminated ones (unless the player wears",
                "gloves or stands in a clean Cleanroom).").push("contamination");
        CONTAMINATE_IN_CREATIVE = builder
                .comment("Also contaminate the wafers and chips of players in creative mode (spectators never).")
                .define("includeCreative", true);
        builder.pop();
        builder.comment("The magnetic field of the Orbital Lithography Station: while it is switched on and powered,",
                "everything on the station (and up to 4 blocks above its deck) falls with this gravity instead of",
                "floating in orbit (needs Ad Astra).")
                .push("orbitalField");
        FIELD_GRAVITY = builder
                .comment("Gravity inside the field, 1.0 = Earth (jumps about 1.25 blocks high).",
                        "It only raises gravity, never lowers it.")
                .defineInRange("gravity", 1.0, 0.0, 4.0);
        builder.pop();
        builder.comment("The Photolithography Line and Scanner are built as clean rooms and cool with air: a print puts",
                "heat into the chamber and the Air Conditioning Hatches in the structure have to remove it (the",
                "Orbital Lithography Station cools with supercooled fluids instead).")
                .push("lithography");
        LITHO_AIR_COOLING = builder
                .comment("The Line and the Scanner need Air Conditioning Hatches for the heat load of the print.")
                .define("airCooling", true);
        builder.pop();
        builder.comment("Radiation: GregTech's hazard system poisons players that carry radioactive material without a",
                "hazmat suit. AF9 adds the warning: near radioactive material (in the inventory, dropped, as ore",
                "blocks close by) a message above the hotbar says how strong it is.")
                .push("radiation");
        RADIATION_HINTS = builder
                .comment("Warn above the hotbar when radioactive material is near.")
                .define("hints", true);
        builder.pop();
        builder.comment("Starter kit: a player who joins a world for the first time gets a charged HV prospector, a steel",
                "mining hammer, the Forgotten Hat (worn), the starter guide book and 0 to 23 dried kelp.")
                .push("starterKit");
        STARTER_KIT = builder
                .comment("Give the starter kit on the first join.")
                .define("onFirstJoin", true);
        builder.pop();
        builder.comment("The Fuel Loader (needs Ad Astra) fills rockets and rovers inside its working area with fuel.")
                .push("fuelLoader");
        FUEL_LOADER_CAPACITY = builder.comment("Tank size in millibuckets.")
                .defineInRange("capacity", 16000, 1000, 1_000_000);
        FUEL_LOADER_TRANSFER = builder.comment("Millibuckets per tick moved into a vehicle or out of a container.")
                .defineInRange("transfer", 250, 1, 100_000);
        FUEL_LOADER_RANGE = builder.comment("Working range in blocks to each side (half of it up). Doubled from 2 to 4; this is a new key, so an old config's range = 2 no longer applies.")
                .defineInRange("workingRange", 4, 1, 32);
        builder.pop();
        builder.comment("The Cargo Rocket (needs Ad Astra): a rocket without a seat that flies cargo from launch pad to launch pad.")
                .push("cargoRocket");
        CARGO_ROCKET_TIER = builder.comment("The tier of Ad Astra's rockets it counts as: which planets it reaches and which fuel it takes.")
                .defineInRange("tier", 2, 1, 4);
        CARGO_ROCKET_FUEL = builder.comment("Fuel tank size in millibuckets (Ad Astra's own rockets hold 3000).")
                .defineInRange("fuelCapacity", 16000, 3000, 1_000_000);
        CARGO_LOADER_TANK = builder.comment("Cargo Loader fuel tank size in millibuckets.")
                .defineInRange("loaderTank", 16000, 1000, 1_000_000);
        CARGO_LOADER_ITEMS = builder.comment("Items the Cargo Loader moves into the rocket on its pad each time it works, which is four times a second.")
                .defineInRange("loaderItemsPerPass", 256, 1, 4096);
        CARGO_LAUNCH_ON_SELECT = builder.comment("Picking a destination in the Cargo Loader launches the rocket at once when the flight is possible. "
                + "When false, the Launch button has to be pressed as well.").define("launchOnSelect", true);
        builder.pop();
        builder.comment("Snow on the ground below trees in cold biomes (was the mod Snow Under Trees).").push("snowUnderTrees");
        SNOW_IN_NEW_CHUNKS = builder.comment("Lay it when a chunk is generated. Changes apply after a restart.").define("inNewChunks", true);
        SNOW_WHILE_SNOWING = builder.comment("Lay it while it snows.").define("whileSnowing", true);
        SNOW_EXCLUDED_BIOMES = builder.comment("Biomes without it, for example \"minecraft:snowy_taiga\" (the F3 screen shows the biome you are in).")
                .defineListAllowEmpty("excludedBiomes", List.of(), o -> o instanceof String);
        builder.pop();
        builder.comment("Mobs that cost the server less (was the mod AI Improvements).").push("mobs");
        MOB_FAST_LOOK = builder.comment("Mobs look up the angle they turn their head to in a table. Mobs with a head control of their own keep it.")
                .define("fastHeadTurning", true);
        MOB_FAST_LOOK_EXCLUDED = builder.comment("Mobs that keep vanilla's way, for example \"minecraft:cow\".")
                .defineListAllowEmpty("fastHeadTurningExcluded", List.of(), o -> o instanceof String);
        MOB_REMOVED_GOALS = builder.comment("Behaviours to take away from mobs, as \"mob=goal\", for example \"minecraft:squid=SquidFleeGoal\", or \"*=RandomLookAroundGoal\" for every mob.",
                        "Empty: mobs behave as always.")
                .defineListAllowEmpty("removedGoals", List.of(), MobTweaks::isGoalEntry);
        builder.pop();
        SPEC = builder.build();
    }

    private AF9Config() {}
}
