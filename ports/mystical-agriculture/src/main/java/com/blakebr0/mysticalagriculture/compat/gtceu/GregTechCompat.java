package com.blakebr0.mysticalagriculture.compat.gtceu;

import com.blakebr0.mysticalagriculture.MysticalAgriculture;
import com.blakebr0.mysticalagriculture.compat.gtceu.client.AgriSimRender;
import com.blakebr0.mysticalagriculture.init.ModCreativeModeTabs;
import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.data.RotationState;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility;
import com.gregtechceu.gtceu.api.machine.property.GTMachineModelProperties;
import com.gregtechceu.gtceu.api.machine.trait.recipe.RecipeLogic;
import com.gregtechceu.gtceu.api.multiblock.MultiPredicate;
import com.gregtechceu.gtceu.api.multiblock.Predicates;
import com.gregtechceu.gtceu.api.multiblock.pattern.MultiblockPatternBuilder;
import com.gregtechceu.gtceu.api.registry.registrate.GTRegistrate;
import com.gregtechceu.gtceu.api.registry.registrate.entry.GTRecipeTypeEntry;
import com.gregtechceu.gtceu.api.registry.registrate.entry.MachineEntry;
import com.gregtechceu.gtceu.common.data.GCYMBlocks;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gregtechceu.gtceu.common.data.GTRecipeModifiers;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.gregtechceu.gtceu.common.data.GTSoundEntries;
import com.gregtechceu.gtceu.common.mui.GTGuiTextures;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Block;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

import static com.gregtechceu.gtceu.api.multiblock.util.RelativeDirection.FRONT;
import static com.gregtechceu.gtceu.api.multiblock.util.RelativeDirection.RIGHT;
import static com.gregtechceu.gtceu.api.multiblock.util.RelativeDirection.UP;

/**
 * Ashfall: everything of this mod that needs GregTech classes. Only loaded while GregTech is installed.
 * <p>
 * The Agriculture Simulation Bed comes from Ashfall Core (1.20.1), which has no 26.4 version yet.
 */
public final class GregTechCompat {
    public static final GTRegistrate REGISTRATE = GTRegistrate.create(MysticalAgriculture.MOD_ID);

    public static final GTRecipeTypeEntry ELEMENTAL = bedRecipes("agri_sim_elemental");
    public static final GTRecipeTypeEntry TIER_2 = bedRecipes("agri_sim_tier2");
    public static final GTRecipeTypeEntry TIER_3 = bedRecipes("agri_sim_tier3");
    public static final GTRecipeTypeEntry TIER_4 = bedRecipes("agri_sim_tier4");
    public static final GTRecipeTypeEntry TIER_5 = bedRecipes("agri_sim_tier5");
    public static final GTRecipeTypeEntry CROPS = bedRecipes("agri_sim_crops");

    /**
     * Slices go from the back to the front, rows from the bottom to the top.
     * X casing and hatches, F soil, A the air the crops grow in, W the water block, S the controller.
     */
    public static final MachineEntry<MultiblockMachineDefinition> AGRI_SIM = REGISTRATE
            .multiblock("agri_sim", AgriSimMachine::new)
            .lang("Agriculture Simulation Bed")
            .rotationState(RotationState.NON_Y_AXIS)
            .allowExtendedFacing(false)
            .recipeTypes(ELEMENTAL, TIER_2, TIER_3, TIER_4, TIER_5, CROPS)
            // soil bonus first, then a parallel hatch or the batch (never both), then overclocks
            .recipeModifiers(AgriSimMachine.SOIL, GTRecipeModifiers.PARALLEL_HATCH, AgriSimMachine.BATCH, GTRecipeModifiers.OC_NON_PERFECT)
            .appearanceBlock(GCYMBlocks.CASING_CORROSION_PROOF)
            .tooltips(IntStream.range(0, 5).mapToObj(i -> Component.translatable("machine.mysticalagriculture.agri_sim.tooltip." + i)).toArray(Component[]::new))
            .pattern(definition -> MultiblockPatternBuilder.start(FRONT, UP, RIGHT)
                    .slice("XXXXX XXXXX", "XXXXX XXXXX", "           ")
                    .slice("XXXXXXXXXXX", "XFFFXXXFFFX", " AAA   AAA ")
                    .slice("XXXXXXXXXXX", "XFFFFFFFFFX", " AAAAAAAAA ")
                    .slice("XXXXXXXXXXX", "XFFFFFFFFFX", " AAAAAAAAA ")
                    .slice("XXXXXXXXXXX", "XXFFXXXFFXX", "  AA   AA  ")
                    .slice(" XXXXXXXXX ", " XFFXWXFFX ", "  AA   AA  ")
                    .slice("XXXXXXXXXXX", "XXFFXXXFFXX", "  AA   AA  ")
                    .slice("XXXXXXXXXXX", "XFFFFFFFFFX", " AAAAAAAAA ")
                    .slice("XXXXXXXXXXX", "XFFFFFFFFFX", " AAAAAAAAA ")
                    .slice("XXXXXSXXXXX", "XFFFXXXFFFX", " AAA   AAA ")
                    .slice("XXXXX XXXXX", "XXXXX XXXXX", "           ")
                    .where('S', Predicates.controller(definition))
                    .where('A', Predicates.air())
                    .where('W', water())
                    .where('F', Predicates.blocks(AgriSimMachine.soils()))
                    .where('X', Predicates.blocks(GCYMBlocks.CASING_CORROSION_PROOF.get())
                            .and(Predicates.abilities(PartAbility.INPUT_ENERGY).setMaxGlobalLimited(2, 1))
                            .and(Predicates.abilities(PartAbility.IMPORT_ITEMS).setMaxGlobalLimited(2, 1))
                            .and(Predicates.abilities(PartAbility.EXPORT_ITEMS).setMaxGlobalLimited(2, 1))
                            .and(Predicates.abilities(PartAbility.IMPORT_FLUIDS).setMaxGlobalLimited(2, 1))
                            .and(Predicates.abilities(PartAbility.PARALLEL_HATCH).setMaxGlobalLimited(1, 0))
                            .and(Predicates.abilities(PartAbility.MAINTENANCE).setMaxGlobalLimited(1, 1)))
                    .build())
            // the model files are in assets/mysticalagriculture, made by hand like the rest of this port's
            .modelProperty(GTMachineModelProperties.RECIPE_LOGIC_STATUS, RecipeLogic.Status.IDLE)
            .hasBER(true)
            .register();

    private GregTechCompat() {
    }

    public static void init(IEventBus bus) {
        bus.addListener(GregTechCompat::onBuildCreativeTab);

        if (FMLEnvironment.getDist() == Dist.CLIENT)
            AgriSimRender.register();
    }

    private static void onBuildCreativeTab(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey().equals(ModCreativeModeTabs.CREATIVE_TAB.key()))
            event.accept(AGRI_SIM.asStack());
    }

    private static GTRecipeTypeEntry bedRecipes(String name) {
        return REGISTRATE.recipeType(name, GTRecipeTypes.MULTIBLOCK)
                .setMaxIOSize(1, 2, 1, 0)
                .setEUIO(IO.IN)
                .UI(builder -> builder.setProgressBar(GTGuiTextures.PROGRESS_ARROW))
                .setSound(GTSoundEntries.CHEMICAL)
                .register();
    }

    /** The water condensator of Industrial Foregoing like on 1.20.1, or GregTech's PTFE pipe casing without that mod. */
    private static MultiPredicate water() {
        var condensator = existingBlocks("industrialforegoing:water_condensator");
        return condensator.length > 0
                ? Predicates.blocks(condensator)
                : Predicates.blocks(GTBlocks.CASING_POLYTETRAFLUOROETHYLENE_PIPE.get());
    }

    /** Those of the named blocks whose mod is installed. */
    static Block[] existingBlocks(String... names) {
        List<Block> blocks = new ArrayList<>();
        for (var name : names) {
            BuiltInRegistries.BLOCK.getOptional(Identifier.parse(name)).ifPresent(blocks::add);
        }
        return blocks.toArray(Block[]::new);
    }
}
