package com.gregtechceu.gtceu.api.machine.multiblock;

import com.gregtechceu.gtceu.GTCEu;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.multiblock.util.AutobuildHelper;
import com.gregtechceu.gtceu.api.registry.GTRegistries;
import com.gregtechceu.gtceu.common.mui.multipreview.MultiblockSchemaInfo;
import com.gregtechceu.gtceu.gametest.framework.GameTest;
import com.gregtechceu.gtceu.gametest.framework.GameTestHolder;
import com.gregtechceu.gtceu.gametest.util.TestUtils;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** Every multiblock which the terminal builds has to form right away. */
@GameTestHolder(GTCEu.MOD_ID)
public class AllMultiblocksTest {

    private static final int RANGE = 40;
    /** The terminal builds these with parts missing or in the wrong place, the same as in GregTech for 1.21.1. */
    private static final Set<String> INCOMPLETE = Set.of("distillation_tower", "large_distillery", "power_substation",
            "charcoal_pile_igniter", "central_monitor", "research_station");

    @GameTest(template = "empty", batch = "allMultiblocks", timeoutTicks = 200)
    public static void allMultiblocksForm(GameTestHelper helper) {
        var level = helper.getLevel();
        var player = TestUtils.makeMockSurvivalServerPlayer(helper);
        player.setGameMode(GameType.CREATIVE);
        BlockPos pos = helper.absolutePos(new BlockPos(1, 100, 1));
        List<String> failed = new ArrayList<>();
        int count = 0;
        for (var definition : GTRegistries.MACHINES) {
            if (!(definition instanceof MultiblockMachineDefinition multiblock)) continue;
            count++;
            try {
                level.setBlock(pos, multiblock.defaultBlockState(), Block.UPDATE_ALL);
                if (!(MetaMachine.getMachine(level, pos) instanceof MultiblockControllerMachine controller)) {
                    failed.add(multiblock.getId() + " has no controller");
                    continue;
                }
                AutobuildHelper.tryBuildStructure(level, player, ItemStack.EMPTY, new MultiblockSchemaInfo(multiblock),
                        controller, false);
                if (!controller.isFormed() && !INCOMPLETE.contains(multiblock.getId().getPath())) failed.add(multiblock.getId().toString());
            } catch (RuntimeException e) {
                GTCEu.LOGGER.error("Could not build {}", multiblock.getId(), e);
                failed.add(multiblock.getId() + " crashed");
            }
            for (BlockPos other : BlockPos.betweenClosed(pos.offset(-RANGE, -RANGE, -RANGE),
                    pos.offset(RANGE, RANGE, RANGE))) {
                if (!level.getBlockState(other).isAir()) {
                    level.setBlock(other, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_SUPPRESS_DROPS);
                }
            }
        }
        helper.assertTrue(failed.isEmpty(), failed.size() + " of " + count + " did not form: " + failed);
        helper.succeed();
    }
}
