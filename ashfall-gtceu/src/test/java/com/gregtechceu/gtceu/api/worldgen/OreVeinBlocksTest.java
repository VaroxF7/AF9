package com.gregtechceu.gtceu.api.worldgen;

import com.gregtechceu.gtceu.GTCEu;
import com.gregtechceu.gtceu.api.registry.GTRegistries;
import com.gregtechceu.gtceu.gametest.framework.GameTest;
import com.gregtechceu.gtceu.gametest.framework.GameTestHolder;

import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.LiquidBlock;

/** A material's fluid block has the material's name, and a vein names both blocks and materials. */
@GameTestHolder(GTCEu.MOD_ID)
public class OreVeinBlocksTest {

    @GameTest(template = "empty")
    public static void veinsPlaceNoMaterialFluid(GameTestHelper helper) {
        var veins = helper.getLevel().registryAccess().lookupOrThrow(GTRegistries.Keys.ORE_VEIN).listElements().toList();
        helper.assertTrue(!veins.isEmpty(), "there are no ore veins");
        for (var vein : veins) {
            for (var state : vein.value().veinGenerator().getAllBlocks()) {
                helper.assertTrue(!(state.getBlock() instanceof LiquidBlock), vein.key().identifier() + " has " + state);
            }
            for (var indicator : vein.value().indicatorGenerators()) {
                indicator.block().ifLeft(state -> helper.assertTrue(!(state.getBlock() instanceof LiquidBlock),
                        vein.key().identifier() + " is marked by " + state));
            }
        }
        helper.succeed();
    }
}
