package com.af9.core.startup;

import com.af9.core.AF9Core;

import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.machine.MachineDefinition;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gregtechceu.gtceu.api.pattern.FactoryBlockPattern;
import com.gregtechceu.gtceu.api.pattern.TraceabilityPredicate;
import com.gregtechceu.gtceu.api.pattern.Predicates;
import com.gregtechceu.gtceu.api.recipe.GTRecipeType;
import com.gregtechceu.gtceu.api.registry.registrate.MachineBuilder;
import com.gregtechceu.gtceu.api.registry.registrate.MultiblockMachineBuilder;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.gregtechceu.gtceu.common.data.machines.GTMachineUtils;
import com.gregtechceu.gtceu.common.data.models.GTMachineModels;
import com.gregtechceu.gtceu.common.registry.GTRegistration;
import com.gregtechceu.gtceu.data.pack.GTDynamicResourcePack;
import com.gregtechceu.gtceu.data.pack.event.RegisterDynamicResourcesEvent;
import com.gregtechceu.gtceu.utils.data.RuntimeBlockstateProvider;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.registries.ForgeRegistries;

import com.google.gson.JsonObject;
import it.unimi.dsi.fastutil.ints.Int2IntFunction;
import com.tterrag.registrate.providers.DataGenContext;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Registers AF9's GregTech machines in Java. They used to be KubeJS startup scripts
 * ({@code GTCEuStartupEvents.registry('gtceu:machine')}); GregTech's KubeJS plugin registered them exactly as below:
 * through GregTech's own registrate (so the ids stay {@code gtceu:<name>}, tiered ones {@code gtceu:<tier>_<name>}) from
 * GregTech's machine registry event, and then wrote their models and names at runtime, which this class does too.
 *
 * <p>Registrations are in {@code com.af9.core.startup.machines.*}, one class per topic. Keep their calls in the plain
 * form {@code multiblock("id", Machine::new, b -> b.langValue(...)...)} or {@code tiered("id", tiers, factory, (tier, b) ->
 * ...)}: tools/lint/scripts.js reads them from the source (the pattern, the recipe types, the tooltips, the tiers).
 */
public final class AF9Machines {

    private AF9Machines() {}

    /** Every builder registered here, for the runtime models. */
    private static final List<MachineBuilder<?, ?>> BUILDERS = new ArrayList<>();
    private static final List<MachineDefinition> DEFINITIONS = new ArrayList<>();

    // ---- registration --------------------------------------------------------------------------------------------

    /** A multiblock controller: {@code gtceu:<id>}. */
    public static MultiblockMachineDefinition multiblock(String id,
                                                         Function<IMachineBlockEntity, ? extends MultiblockControllerMachine> machine,
                                                         Consumer<MultiblockMachineBuilder<MultiblockMachineDefinition, ?>> config) {
        MultiblockMachineBuilder<MultiblockMachineDefinition, ?> builder = GTRegistration.REGISTRATE.multiblock(id,
                machine);
        config.accept(builder);
        MultiblockMachineDefinition definition = builder.register();
        BUILDERS.add(builder);
        DEFINITIONS.add(definition);
        return definition;
    }

    /** A plain single-block machine (no tiers): {@code gtceu:<id>}. */
    public static MachineDefinition machine(String id, Function<IMachineBlockEntity, ? extends MetaMachine> machine,
                                            Consumer<MachineBuilder<MachineDefinition, ?>> config) {
        MachineBuilder<MachineDefinition, ?> builder = GTRegistration.REGISTRATE.machine(id, machine::apply);
        config.accept(builder);
        MachineDefinition definition = builder.register();
        BUILDERS.add(builder);
        DEFINITIONS.add(definition);
        return definition;
    }

    /** The machine of a tiered block that is told the tank scaling (as GregTech's KubeJS plugin did). */
    @FunctionalInterface
    public interface TieredFactory {

        MetaMachine create(IMachineBlockEntity holder, int tier, Int2IntFunction tankScaling);
    }

    /** A tiered single block machine: {@code gtceu:<tier>_<id>} for every tier of the list ({@code GTValues} tier numbers). */
    public static void tiered(String id, int[] tiers, BiFunction<IMachineBlockEntity, Integer, ? extends MetaMachine> machine,
                              BiConsumer<Integer, MachineBuilder<MachineDefinition, ?>> definition) {
        tiered(id, tiers, false, GTMachineUtils.defaultTankSizeFunction,
                (holder, tier, scaling) -> machine.apply(holder, tier), definition);
    }

    /** As above, for a machine that takes the tank scaling, with GregTech's default tooltips (energy, tanks) if asked. */
    public static void tiered(String id, int[] tiers, TieredFactory machine,
                              BiConsumer<Integer, MachineBuilder<MachineDefinition, ?>> definition) {
        tiered(id, tiers, false, GTMachineUtils.defaultTankSizeFunction, machine, definition);
    }

    public static void tiered(String id, int[] tiers, boolean defaultTooltips, Int2IntFunction tankScaling,
                              TieredFactory machine, BiConsumer<Integer, MachineBuilder<MachineDefinition, ?>> definition) {
        for (int tier : tiers) {
            String tierName = GTValues.VN[tier].toLowerCase(Locale.ROOT);
            MachineBuilder<MachineDefinition, ?> builder = GTRegistration.REGISTRATE.machine(tierName + "_" + id,
                    holder -> machine.create(holder, tier, tankScaling));
            // GregTech's defaults for a custom tiered machine of the scripts, overridden by the definition
            builder.langValue("%s %s %s".formatted(GTValues.VLVH[tier], englishName(id), GTValues.VLVT[tier])).tier(tier);
            definition.accept(tier, builder);
            if (builder.recipeTypes().length > 0 && tankScaling != null && defaultTooltips) {
                GTRecipeType recipeType = builder.recipeTypes()[0];
                builder.tooltips(GTMachineUtils.workableTiered(tier, GTValues.V[tier], GTValues.V[tier] * 64, recipeType,
                        tankScaling.applyAsInt(tier), true));
            }
            MachineDefinition def = builder.register();
            BUILDERS.add(builder);
            DEFINITIONS.add(def);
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
        Block block = ForgeRegistries.BLOCKS.getValue(new ResourceLocation(id));
        if (block == null || block == Blocks.AIR) {
            if (REPORTED_MISSING.add(id)) {
                // a mod of the base pack that this pack does not have is expected (a test pack): not an error; a wrong id of an installed mod is
                String ns = new ResourceLocation(id).getNamespace();
                boolean modMissing = !net.minecraftforge.fml.ModList.get().isLoaded(ns);
                if (modMissing) {
                    AF9Core.LOGGER.info("AF9 machine pattern: block {} is not in this pack (mod {} not installed); {} stands in for it",
                            id, ns, ForgeRegistries.BLOCKS.getKey(MISSING_BLOCK));
                } else {
                    AF9Core.LOGGER.error("AF9 machine pattern: unknown block {} (wrong id); {} stands in for it",
                            id, ForgeRegistries.BLOCKS.getKey(MISSING_BLOCK));
                }
            }
            return null;
        }
        return block;
    }

    /**
     * A block by id (resolved when the pattern is built, after all registries are filled). A missing block is not an
     * exception: the pattern is built lazily by GregTech's recipe viewer plugin, and one unknown id (a pack without
     * Industrial Foregoing, a typo) aborted that whole plugin, which hid every GregTech recipe and multiblock page
     * (see the HILE frame fix, 0.1.268).
     */
    public static Block block(String id) {
        Block block = blockOrNull(id);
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
    public static TraceabilityPredicate blocks(String... ids) {
        List<Block> blocks = new ArrayList<>(ids.length);
        for (String id : ids) {
            Block block = blockOrNull(id);
            if (block != null) blocks.add(block);
        }
        if (blocks.isEmpty()) blocks.add(MISSING_BLOCK);
        return Predicates.blocks(blocks.toArray(new Block[0]));
    }

    /** GT's recipe type by name (before the machine: the types register first). */
    public static GTRecipeType type(String name) {
        return GTRecipeTypes.get(name);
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

    public static ResourceLocation rl(String id) {
        return new ResourceLocation(id);
    }

    // ---- runtime assets ------------------------------------------------------------------------------------------

    /**
     * Client: the models, item models and names of the machines, as GregTech's KubeJS plugin made them (it ran at the
     * last step of GregTech's own dynamic assets, before they are written out).
     */
    public static void onDynamicResources(RegisterDynamicResourcesEvent event) {
        JsonObject lang = new JsonObject();
        TreeMap<String, String> names = new TreeMap<>();
        for (int i = 0; i < BUILDERS.size(); i++) {
            MachineBuilder<?, ?> builder = BUILDERS.get(i);
            MachineDefinition definition = DEFINITIONS.get(i);
            try {
                ResourceLocation id = definition.getId();
                if (builder.model() != null || builder.blockModel() != null) {
                    DataGenContext<Block, Block> context = new DataGenContext<>(() -> definition.getBlock(),
                            definition.getName(), id);
                    if (builder.blockModel() != null) {
                        builder.blockModel().accept(context, RuntimeBlockstateProvider.INSTANCE);
                    } else {
                        GTMachineModels.createMachineModel(builder.model()).accept(context,
                                RuntimeBlockstateProvider.INSTANCE);
                    }
                    JsonObject item = new JsonObject();
                    item.addProperty("parent", id.withPrefix("block/machine/").toString());
                    GTDynamicResourcePack.addItemModel(id, item);
                }
                if (definition.getLangValue() != null) {
                    names.put(definition.getDescriptionId(), definition.getLangValue());
                }
            } catch (RuntimeException e) {
                AF9Core.LOGGER.error("AF9 machine {}: runtime model failed", DEFINITIONS.get(i).getId(), e);
            }
        }
        // GT posts RegisterDynamicResourcesEvent to every mod's own event bus in mod order, GT's bus first: its flush of the queued
        // blockstates and models (ClientProxy.postRegisterDynamicAssets) has already run when this listener runs, so what the machine
        // models queued above would never reach the dynamic pack. With ModernFix's dynamic resources (lazy model loading) that left the
        // machines without blockstate and block model (purple/missing); flush our own queue here.
        RuntimeBlockstateProvider.INSTANCE.run();
        names.forEach(lang::addProperty);
        GTDynamicResourcePack.addResource(new ResourceLocation("gtceu", "lang/en_us.json"), lang);
    }
}
