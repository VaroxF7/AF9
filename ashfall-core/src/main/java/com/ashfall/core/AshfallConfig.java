package com.ashfall.core;

import com.ashfall.core.ai.MobTweaks;

import net.neoforged.neoforge.common.ModConfigSpec;

import java.util.List;

/**
 * Ashfall Core settings, {@code config/ashfall-common.toml}.
 */
public final class AshfallConfig {

    public static final ModConfigSpec SPEC;
    /** Whether wafers and chips of creative-mode players contaminate too (spectators never). */
    public static final ModConfigSpec.BooleanValue CONTAMINATE_IN_CREATIVE;
    /** Gravity (1 = Earth) inside the magnetic field of a running Orbital Lithography Station. */
    public static final ModConfigSpec.DoubleValue FIELD_GRAVITY;
    /** Whether the Photolithography Line and Scanner need Air Conditioning Hatches for their heat load. */
    public static final ModConfigSpec.BooleanValue LITHO_AIR_COOLING;
    /** Whether players get a warning above the hotbar near radioactive material. */
    public static final ModConfigSpec.BooleanValue RADIATION_HINTS;

    /** Whether a player who joins a world for the first time gets the starter kit. */
    public static final ModConfigSpec.BooleanValue STARTER_KIT;

    /** Snow below trees: in chunks as they are generated, and while it snows. */
    public static final ModConfigSpec.BooleanValue SNOW_IN_NEW_CHUNKS;
    public static final ModConfigSpec.BooleanValue SNOW_WHILE_SNOWING;
    /** Biomes (their ids) without snow below trees. */
    public static final ModConfigSpec.ConfigValue<List<? extends String>> SNOW_EXCLUDED_BIOMES;

    /** Mobs turn their heads with a table instead of the exact angle, except these (their ids). */
    /** Behaviours taken away from mobs, as mob=goal. */
    public static final ModConfigSpec.ConfigValue<List<? extends String>> MOB_REMOVED_GOALS;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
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
                "hazmat suit. Ashfall adds the warning: near radioactive material (in the inventory, dropped, as ore",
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
        builder.comment("Snow on the ground below trees in cold biomes (was the mod Snow Under Trees).").push("snowUnderTrees");
        SNOW_IN_NEW_CHUNKS = builder.comment("Lay it when a chunk is generated. Changes apply after a restart.").define("inNewChunks", true);
        SNOW_WHILE_SNOWING = builder.comment("Lay it while it snows.").define("whileSnowing", true);
        SNOW_EXCLUDED_BIOMES = builder.comment("Biomes without it, for example \"minecraft:snowy_taiga\" (the F3 screen shows the biome you are in).")
                .defineListAllowEmpty("excludedBiomes", List.of(), o -> o instanceof String);
        builder.pop();
        builder.comment("Mobs that cost the server less (was the mod AI Improvements).").push("mobs");
        MOB_REMOVED_GOALS = builder.comment("Behaviours to take away from mobs, as \"mob=goal\", for example \"minecraft:squid=SquidFleeGoal\", or \"*=RandomLookAroundGoal\" for every mob.",
                        "Empty: mobs behave as always.")
                .defineListAllowEmpty("removedGoals", List.of(), MobTweaks::isGoalEntry);
        builder.pop();
        SPEC = builder.build();
    }

    private AshfallConfig() {}
}
