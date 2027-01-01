package com.gregtechceu.gtceu.common.machine.multiblock;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.capability.recipe.EURecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableElectricMultiblockMachine;
import com.gregtechceu.gtceu.api.multiblock.util.AutobuildHelper;
import com.gregtechceu.gtceu.common.mui.multipreview.MultiblockSchemaInfo;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.data.machines.GTMultiMachines;
import com.gregtechceu.gtceu.common.data.machines.GTResearchMachines;
import com.gregtechceu.gtceu.common.machine.multiblock.electric.CleanroomMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.electric.FusionReactorMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.electric.research.HPCAMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.EnergyHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import com.gregtechceu.gtceu.gametest.framework.GameTest;
import com.gregtechceu.gtceu.gametest.framework.GameTestHolder;
import com.gregtechceu.gtceu.gametest.util.TestUtils;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.fluids.FluidStack;

import java.util.List;
import java.util.stream.Stream;

/** The functions Ashfall GT adds to GregTech: hatches in Auxiliary mode, the fusion field and the expandable HPCA. */
@GameTestHolder(com.gregtechceu.gtceu.GTCEu.MOD_ID)
public class AuxiliaryAndFusionTest {

    private static <T extends WorkableElectricMultiblockMachine> T build(GameTestHelper helper, int height,
                                                                         MultiblockMachineDefinition definition,
                                                                         MultiblockSchemaInfo info, Class<T> type) {
        var level = helper.getLevel();
        var player = TestUtils.makeMockSurvivalServerPlayer(helper);
        player.setGameMode(GameType.CREATIVE);
        BlockPos pos = helper.absolutePos(new BlockPos(1, height, 1));
        level.setBlock(pos, definition.defaultBlockState(), Block.UPDATE_ALL);
        T controller = type.cast(MetaMachine.getMachine(level, pos));
        AutobuildHelper.tryBuildStructure(level, player, ItemStack.EMPTY, info, controller, false);
        helper.assertTrue(controller.isFormed(), definition.getId() + " did not form");
        return controller;
    }

    private static <T> Stream<T> parts(WorkableElectricMultiblockMachine controller, Class<T> type) {
        return controller.getParts().stream().filter(type::isInstance).map(type::cast);
    }

    @GameTest(template = "empty", batch = "ashfallAuxiliary")
    public static void hatchesSwitchToAuxiliary(GameTestHelper helper) {
        var definition = GTMultiMachines.ELECTRIC_BLAST_FURNACE.value();
        var furnace = build(helper, 40, definition, new MultiblockSchemaInfo(definition),
                WorkableElectricMultiblockMachine.class);
        var hatches = parts(furnace, EnergyHatchPartMachine.class).toList();
        helper.assertTrue(!hatches.isEmpty(), "the furnace has no energy hatch");
        int primary = furnace.getCapabilitiesFlat(IO.IN, EURecipeCapability.CAP).size();
        helper.assertTrue(primary == hatches.size(), "a new hatch is not Primary");

        var hatch = hatches.getFirst();
        hatch.energyContainer.changeEnergy(100);
        hatch.setAuxiliary(true);
        helper.assertTrue(furnace.isFormed(), "switching a hatch broke the furnace");
        helper.assertTrue(furnace.getCapabilitiesFlat(IO.IN, EURecipeCapability.CAP).size() == primary - 1,
                "the recipes still see the Auxiliary hatch");
        helper.assertTrue(furnace.getAuxiliaryStored() == 100, "the Auxiliary power is not found");
        helper.assertTrue(!furnace.drawAuxiliary(101), "drew more Auxiliary power than there is");
        helper.assertTrue(furnace.drawAuxiliary(60) && hatch.energyContainer.getEnergyStored() == 40,
                "drew the wrong amount of Auxiliary power");
        hatch.setAuxiliary(false);
        helper.assertTrue(furnace.isFormed() &&
                furnace.getCapabilitiesFlat(IO.IN, EURecipeCapability.CAP).size() == primary,
                "the hatch did not come back as Primary");

        var fluidHatch = parts(furnace, FluidHatchPartMachine.class).filter(h -> h.tank.getHandlerIO() == IO.IN).findFirst().orElseThrow();
        int inputs = furnace.getCapabilitiesFlat(IO.IN, FluidRecipeCapability.CAP).size();
        fluidHatch.setAuxiliary(true);
        helper.assertTrue(furnace.getCapabilitiesFlat(IO.IN, FluidRecipeCapability.CAP).size() == inputs - 1,
                "the recipes still see the Auxiliary fluid hatch");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "ashfallHpca")
    public static void hpcaHasThreeToTwelveSlices(GameTestHelper helper) {
        var definition = GTResearchMachines.HIGH_PERFORMANCE_COMPUTING_ARRAY.value();
        for (int slices : List.of(HPCAMachine.MIN_SLICES, 7, HPCAMachine.MAX_SLICES)) {
            var info = new MultiblockSchemaInfo(definition);
            info.getUserSliceRepeats().put(0, 1);
            info.getUserSliceRepeats().put(1, slices);
            info.getUserSliceRepeats().put(2, 1);
            var hpca = build(helper, 40 + slices * 8, definition, info, HPCAMachine.class);
            helper.assertTrue(hpca.getComponents().size() == slices * 3,
                    slices + " slices have " + hpca.getComponents().size() + " components");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "ashfallCleanroom")
    public static void doorsKeepTheCleanroom(GameTestHelper helper) {
        var definition = GTMultiMachines.CLEANROOM.value();
        var room = build(helper, 60, definition, new MultiblockSchemaInfo(definition), CleanroomMachine.class);
        var door = Blocks.IRON_DOOR.defaultBlockState();
        var open = door.setValue(net.minecraft.world.level.block.DoorBlock.OPEN, true);
        helper.assertTrue(!room.isStructureAffectedBy(room.getBlockPos(), door, open), "opening a door checks the room");
        helper.assertTrue(room.isStructureAffectedBy(room.getBlockPos(), door, Blocks.AIR.defaultBlockState()),
                "breaking a door does not check the room");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "ashfallFusion", timeoutTicks = 400)
    public static void fusionNeedsAndDrainsItsField(GameTestHelper helper) {
        var definition = GTMultiMachines.FUSION_REACTOR[GTValues.LuV].value();
        var reactor = build(helper, 60, definition, new MultiblockSchemaInfo(definition), FusionReactorMachine.class);
        helper.assertTrue(reactor.getFieldStrength() == 0, "a new reactor has a field");
        var energy = parts(reactor, EnergyHatchPartMachine.class).toList();
        var inputs = parts(reactor, FluidHatchPartMachine.class).filter(h -> h.tank.getHandlerIO() == IO.IN).toList();
        var outputs = parts(reactor, FluidHatchPartMachine.class).filter(h -> h.tank.getHandlerIO() == IO.OUT).toList();
        helper.assertTrue(energy.size() == 1 && inputs.size() == 2 && outputs.size() == 1,
                "hatches: " + energy.size() + " " + inputs.size() + " " + outputs.size());
        inputs.get(0).tank.setFluidInTank(0, new FluidStack(GTMaterials.Deuterium.getFluid(), 1000));
        inputs.get(1).tank.setFluidInTank(0, new FluidStack(GTMaterials.Tritium.getFluid(), 1000));
        int[] highest = { 0 };
        boolean[] started = { false };
        helper.onEachTick(() -> {
            energy.forEach(h -> h.energyContainer.setEnergyStored(h.energyContainer.getEnergyCapacity()));
            int field = reactor.getFieldStrength();
            if (!started[0] && reactor.getRecipeLogic().isWorking()) {
                started[0] = true;
                int min = FusionReactorMachine.minField(reactor.getRecipeLogic().getLastRecipe());
                helper.assertTrue(highest[0] >= min, "the reaction started at field " + highest[0] + " of " + min);
                helper.assertTrue(field < highest[0] + FusionReactorMachine.fieldRegen(GTValues.LuV),
                        "the start drained no field");
            }
            highest[0] = Math.max(highest[0], field);
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(!outputs.getFirst().tank.isEmpty(), "no plasma, field " + reactor.getFieldStrength() +
                    ", started " + started[0] + ", " + reactor.getRecipeLogic().getStatus());
            helper.assertTrue(started[0], "no start seen");
        });
    }
}
