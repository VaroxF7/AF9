package com.ashfall.core.startup;

import com.ashfall.core.AshfallCore;

import com.gregtechceu.gtceu.api.blockentity.BlockEntityCreationInfo;
import com.gregtechceu.gtceu.GTCEu;
import com.gregtechceu.gtceu.api.GTValues;
import com.ashfall.core.registry.AshfallRegistrate;
import com.gregtechceu.gtceu.api.registry.registrate.entry.MachineEntry;
import com.gregtechceu.gtceu.api.machine.MachineDefinition;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.ashfall.core.pattern.FactoryBlockPattern;
import com.gregtechceu.gtceu.api.multiblock.MultiPredicate;
import com.gregtechceu.gtceu.api.multiblock.Predicates;
import com.gregtechceu.gtceu.api.recipe.GTRecipeType;
import com.gregtechceu.gtceu.api.registry.registrate.builder.MachineBuilder;
import com.gregtechceu.gtceu.api.registry.registrate.builder.MultiblockMachineBuilder;
import com.gregtechceu.gtceu.common.data.machines.GTMachineUtils;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.crafting.RecipeType;
import net.neoforged.neoforge.registries.DeferredHolder;

import org.jetbrains.annotations.Nullable;
import it.unimi.dsi.fastutil.ints.Int2IntFunction;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Registers Ashfall's GregTech machines through GregTech's own namespace ({@code gtceu:<name>}, tiered ones
 * {@code gtceu:<tier>_<name>}), so worlds and recipes keep the ids they had. Their models and names come from the data
 * generator.
 *
 * <p>Registrations are in {@code com.ashfall.core.startup.machines.*}, one class per topic. Keep their calls in the plain
 * form {@code multiblock("id", Machine::new, b -> b.lang(...)...)} or {@code tiered("id", tiers, factory, (tier, b) ->
 * ...)}: tools/lint/scripts.js reads them from the source (the pattern, the recipe types, the tooltips, the tiers).
 */
public final class AshfallMachines {

    private AshfallMachines() {}

    // ---- registration --------------------------------------------------------------------------------------------

    /** A multiblock controller: {@code gtceu:<id>}. */
    public static MachineEntry<MultiblockMachineDefinition> multiblock(String id,
                                                         Function<BlockEntityCreationInfo, ? extends MultiblockControllerMachine> machine,
                                                         Consumer<MultiblockMachineBuilder<?>> config) {
        MultiblockMachineBuilder<?> builder = AshfallRegistrate.GT.multiblock(id, machine::apply);
        config.accept(builder);
        return builder.register();
    }

    /** A plain single-block machine (no tiers): {@code gtceu:<id>}. */
    public static MachineEntry<MachineDefinition> machine(String id, Function<BlockEntityCreationInfo, ? extends MetaMachine> machine,
                                            Consumer<MachineBuilder<MachineDefinition, ?, ?>> config) {
        MachineBuilder<MachineDefinition, ?, ?> builder = AshfallRegistrate.GT.machine(id, machine::apply);
        config.accept(builder);
        return builder.register();
    }

    /** The machine of a tiered block that is told the tank scaling (as GregTech's KubeJS plugin did). */
    @FunctionalInterface
    public interface TieredFactory {

        MetaMachine create(BlockEntityCreationInfo holder, int tier, Int2IntFunction tankScaling);
    }

    /** A tiered single block machine: {@code gtceu:<tier>_<id>} for every tier of the list ({@code GTValues} tier numbers). */
    public static void tiered(String id, int[] tiers, BiFunction<BlockEntityCreationInfo, Integer, ? extends MetaMachine> machine,
                              BiConsumer<Integer, MachineBuilder<MachineDefinition, ?, ?>> definition) {
        tiered(id, tiers, false, GTMachineUtils.defaultTankSizeFunction,
                (holder, tier, scaling) -> machine.apply(holder, tier), definition);
    }

    /** As above, for a machine that takes the tank scaling, with GregTech's default tooltips (energy, tanks) if asked. */
    public static void tiered(String id, int[] tiers, TieredFactory machine,
                              BiConsumer<Integer, MachineBuilder<MachineDefinition, ?, ?>> definition) {
        tiered(id, tiers, false, GTMachineUtils.defaultTankSizeFunction, machine, definition);
    }

    public static void tiered(String id, int[] tiers, boolean defaultTooltips, Int2IntFunction tankScaling,
                              TieredFactory machine, BiConsumer<Integer, MachineBuilder<MachineDefinition, ?, ?>> definition) {
        for (int tier : tiers) {
            String tierName = GTValues.VN[tier].toLowerCase(Locale.ROOT);
            MachineBuilder<MachineDefinition, ?, ?> builder = AshfallRegistrate.GT.machine(tierName + "_" + id,
                    holder -> machine.create(holder, tier, tankScaling));
            // GregTech's defaults for a custom tiered machine of the scripts, overridden by the definition
            builder.lang("%s %s %s".formatted(GTValues.VLVH[tier], englishName(id), GTValues.VLVT[tier])).tier(tier);
            definition.accept(tier, builder);
            if (defaultTooltips) {
                builder.tooltips(GTMachineUtils.workableTiered(tier, GTValues.V[tier] * 64, tankScaling.applyAsInt(tier), true));
            }
            builder.register();
        }
    }

    private static String englishName(String path) {
        StringBuilder sb = new StringBuilder();
        for (String word : path.split("_")) {
            if (word.isEmpty()) continue;
            if (sb.length() > 0) sb.append(' ');
            sb.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
        }
        return sb.toString();
    }

    // ---- helpers for the definitions -----------------------------------------------------------------------------

    /**
     * What stands in a pattern for a block that does not exist (a mod of the pack is not installed, or an id is wrong):
     * visible in the preview, and it can never be part of a formed structure by accident.
     */
    private static final Block MISSING_BLOCK = Blocks.BEDROCK;

    /** Ids already reported, so a pattern that is built again (every preview page) logs each one once. */
    private static final Set<String> REPORTED_MISSING = ConcurrentHashMap.newKeySet();

    /** The block of an id, or {@code null} if there is none (logged once). */
    private static Block blockOrNull(String id) {
        Block block = BuiltInRegistries.BLOCK.getValue(Identifier.parse(id));
        if (block == null || block == Blocks.AIR) {
            if (REPORTED_MISSING.add(id)) {
                // a mod of the base pack that this pack does not have is expected (a test pack): not an error; a wrong id of an installed mod is
                String ns = Identifier.parse(id).getNamespace();
                boolean modMissing = !net.neoforged.fml.ModList.get().isLoaded(ns);
                if (modMissing) {
                    AshfallCore.LOGGER.info("Ashfall machine pattern: block {} is not in this pack (mod {} not installed); {} stands in for it",
                            id, ns, BuiltInRegistries.BLOCK.getKey(MISSING_BLOCK));
                } else {
                    AshfallCore.LOGGER.error("Ashfall machine pattern: unknown block {} (wrong id); {} stands in for it",
                            id, BuiltInRegistries.BLOCK.getKey(MISSING_BLOCK));
                }
            }
            return null;
        }
        return block;
    }

    /** The blocks a pattern asks for that are not there: nobody can build those structures (the server check wants none). */
    public static final Set<String> UNBUILDABLE = ConcurrentHashMap.newKeySet();

    /**
     * A block by id (resolved when the pattern is built, after all registries are filled). A missing block is not an
     * exception: the pattern is built lazily by GregTech's recipe viewer plugin, and one unknown id (a pack without
     * Industrial Foregoing, a typo) aborted that whole plugin, which hid every GregTech recipe and multiblock page
     * (see the HILE frame fix, 0.1.268).
     */
    public static Block block(String id) {
        Block block = blockOrNull(id);
        if (block == null) UNBUILDABLE.add(id);
        return block != null ? block : MISSING_BLOCK;
    }

    public static Supplier<Block> blockSupplier(String id) {
        return () -> block(id);
    }

    /**
     * {@code Predicates.blocks('a', 'b')} of the scripts. Ids that do not exist (optional mods that are not installed)
     * are left out of the predicate; if none exists, the structure takes {@link #MISSING_BLOCK} there, so it cannot form
     * but its page still builds.
     */
    public static MultiPredicate blocks(String... ids) {
        List<Block> blocks = new ArrayList<>(ids.length);
        for (String id : ids) {
            Block block = blockOrNull(id);
            if (block != null) blocks.add(block);
        }
        if (blocks.isEmpty()) {
            blocks.add(MISSING_BLOCK);
            UNBUILDABLE.add(String.join(" or ", ids));
        }
        return Predicates.blocks(blocks.toArray(new Block[0]));
    }

    /** GT's recipe type by name (before the machine: the types register first). */
    public static DeferredHolder<RecipeType<?>, GTRecipeType> type(String name) {
        return DeferredHolder.create(Registries.RECIPE_TYPE, GTCEu.id(name));
    }

    /** GT's recipe type by id, null if there is none (once the registries are filled). */
    public static @Nullable GTRecipeType recipeType(Identifier id) {
        return BuiltInRegistries.RECIPE_TYPE.getValue(id) instanceof GTRecipeType type ? type : null;
    }

    /** The lines {@code <key>0 .. <key><count-1>} as translatable components (the key ends with a dot). */
    public static Component[] lines(String key, int count) {
        Component[] out = new Component[count];
        for (int i = 0; i < count; i++) out[i] = Component.translatable(key + i);
        return out;
    }

    /** One aisle per entry of {@code shape} (each entry the rows of that aisle, bottom to top). */
    public static FactoryBlockPattern aisles(FactoryBlockPattern pattern, String[][] shape) {
        for (String[] aisle : shape) pattern = pattern.aisle(aisle);
        return pattern;
    }

    /** One aisle per row: layers l0..l3 bottom to top, the layers mirrored at l3 (l0 l1 l2 l3 l2 l1 l0). */
    public static FactoryBlockPattern mirroredAisles(FactoryBlockPattern pattern, String[] l0, String[] l1, String[] l2,
                                                     String[] l3) {
        for (int row = 0; row < l0.length; row++) {
            pattern = pattern.aisle(l0[row], l1[row], l2[row], l3[row], l2[row], l1[row], l0[row]);
        }
        return pattern;
    }

    /** Tooltip lines key + 0 .. count - 1, each with one argument (e.g. the amperage). */
    public static Component[] linesWith(String key, int count, Object arg) {
        Component[] out = new Component[count];
        for (int i = 0; i < count; i++) out[i] = Component.translatable(key + i, "" + arg);
        return out;
    }

    public static Identifier rl(String id) {
        return Identifier.parse(id);
    }
}
