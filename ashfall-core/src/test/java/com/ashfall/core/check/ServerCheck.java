package com.ashfall.core.check;

import com.ashfall.core.machine.OrbitalLithographyMachine;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.ashfall.core.machine.OrbitalLithographyMachine;

import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.ashfall.core.machine.OrbitalLithographyMachine;

import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.ashfall.core.machine.OrbitalLithographyMachine;

import com.gregtechceu.gtceu.api.multiblock.error.PatternError;
import com.ashfall.core.machine.OrbitalLithographyMachine;

import com.gregtechceu.gtceu.api.multiblock.util.AutobuildHelper;
import com.ashfall.core.machine.OrbitalLithographyMachine;

import com.gregtechceu.gtceu.api.registry.GTRegistries;
import com.ashfall.core.machine.OrbitalLithographyMachine;

import com.gregtechceu.gtceu.common.mui.multipreview.MultiblockSchemaInfo;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;

/**
 * {@code gradlew runServerCheck}: starts a server, builds every multiblock of Ashfall Core in every facing the way the
 * terminal does, and runs the scenarios of {@link Scenarios}. {@code -Pmachine=<text>}: only what has the text in its name.
 */
@Mod(value = "ashfall_check", dist = Dist.DEDICATED_SERVER)
public final class ServerCheck {

    static final Logger LOGGER = LoggerFactory.getLogger("ASHFALL-CHECK");
    private static final String ONLY = System.getProperty("ashfall.check", "");
    private static final int SPACING = 192;

    private static int failed;
    private int tick;
    private int slot;
    private List<MultiblockMachineDefinition> machines;
    private List<MultiblockMachineDefinition> all;
    private Scenarios scenarios;

    public ServerCheck() {
        NeoForge.EVENT_BUS.addListener(this::onTick);
    }

    static void check(String name, boolean ok, Object detail) {
        if (!ok) failed++;
        LOGGER.info("{} {}: {}", ok ? "PASS" : "FAIL", name, detail);
    }

    private void onTick(ServerTickEvent.Post event) {
        ServerLevel level = event.getServer().overworld();
        tick++;
        try {
            if (tick == 1) {
                machines = new ArrayList<>();
                for (var definition : GTRegistries.MACHINES) {
                    if (definition instanceof MultiblockMachineDefinition multi && isOurs(level, multi) &&
                            List.of(ONLY.split(",", -1)).stream().anyMatch(multi.getId().getPath()::contains)) machines.add(multi);
                }
                all = List.copyOf(machines);
                LOGGER.info("{} multiblocks", machines.size());
                Basics.run(level);
            }
            if (tick < 20) return;
            if (!machines.isEmpty()) {
                var next = machines.removeFirst();
                try {
                    structures(level, next);
                } catch (RuntimeException | Error e) {
                    LOGGER.error("", e);
                    check("structure " + next.getId().getPath(), false, e.toString());
                }
                return;
            }
            if (scenarios == null) scenarios = new Scenarios(level, all);
            if (scenarios.tick()) return;
            LOGGER.info("DONE, {} failed", failed);
            event.getServer().halt(false);
        } catch (Exception | Error e) {
            LOGGER.error("FAIL tick {}", tick, e);
            event.getServer().halt(false);
        }
    }

    private static boolean isOurs(ServerLevel level, MultiblockMachineDefinition definition) {
        MetaMachine machine = (MetaMachine) definition.getBlockEntityType().create(BlockPos.ZERO, definition.defaultBlockState());
        return machine != null && machine.getClass().getName().startsWith("com.ashfall.");
    }

    private void structures(ServerLevel level, MultiblockMachineDefinition definition) {
        StringBuilder result = new StringBuilder();
        boolean all = true;
        for (Direction facing : Direction.Plane.HORIZONTAL) {
            MultiblockControllerMachine controller = build(level, definition, facing, new BlockPos(slot++ * SPACING, 100, 0));
            release(level, controller.getBlockPos());
            all &= controller.isFormed();
            result.append(facing).append(controller.isFormed() ? " ok " : " NOT FORMED " + why(controller) + " ");
            if (!controller.isFormed()) break;
        }
        check("structure " + definition.getId().getPath(), all, result);
        if (definition.getId().getPath().equals("orbital_lithography_station")) {
            MultiblockControllerMachine tower = build(level, definition, Direction.UP, new BlockPos(slot++ * SPACING, 200, 0), true);
            release(level, tower.getBlockPos());
            int[][] box = {{999, 999, 999}, {-999, -999, -999}};
            int count = 0;
            for (BlockPos at : BlockPos.betweenClosed(tower.getBlockPos().offset(-60, -110, -60), tower.getBlockPos().offset(60, 110, 60))) {
                if (level.getBlockState(at).isAir()) continue;
                count++;
                BlockPos off = at.subtract(tower.getBlockPos());
                int[] o = {off.getX(), off.getY(), off.getZ()};
                for (int i = 0; i < 3; i++) { box[0][i] = Math.min(box[0][i], o[i]); box[1][i] = Math.max(box[1][i], o[i]); }
            }
            LOGGER.info("INFO tower {} blocks {}", count, java.util.Arrays.deepToString(box));
            check("structure orbital array mk2", tower.isFormed(), why(tower));
        }
    }

    /** Builds the machine at the place as the terminal does in creative mode. */
    static MultiblockControllerMachine build(ServerLevel level, MultiblockMachineDefinition definition, Direction facing, BlockPos at) {
        return build(level, definition, facing, at, false);
    }

    /** @param big the orbital station in its Mk2 size */
    static MultiblockControllerMachine build(ServerLevel level, MultiblockMachineDefinition definition, Direction facing, BlockPos at, boolean big) {
        int x = at.getX() >> 4, z = at.getZ() >> 4;
        for (int dx = -5; dx <= 5; dx++) for (int dz = -5; dz <= 5; dz++) level.setChunkForced(x + dx, z + dz, true);
        for (int dx = -5; dx <= 5; dx++) for (int dz = -5; dz <= 5; dz++) level.getChunk(x + dx, z + dz);
        BlockState state = definition.defaultBlockState();
        var property = definition.getRotationState().property;
        if (property != null && property.getPossibleValues().contains(facing)) state = state.setValue(property, facing);
        level.setBlock(at, state, Block.UPDATE_ALL);
        MultiblockControllerMachine controller = (MultiblockControllerMachine) MetaMachine.getMachine(level, at);
        if (big) ((OrbitalLithographyMachine) controller).setExtended(true);
        var player = FakePlayerFactory.getMinecraft(level);
        player.setGameMode(GameType.CREATIVE);
        AutobuildHelper.tryBuildStructure(level, player, ItemStack.EMPTY, new MultiblockSchemaInfo(definition), controller, false);
        return controller;
    }

    /** Lets go of the chunks {@link #build} keeps loaded. */
    static void release(ServerLevel level, BlockPos at) {
        int x = at.getX() >> 4, z = at.getZ() >> 4;
        for (int dx = -5; dx <= 5; dx++) for (int dz = -5; dz <= 5; dz++) level.setChunkForced(x + dx, z + dz, false);
    }

    static String why(MultiblockControllerMachine controller) {
        StringBuilder out = new StringBuilder();
        int n = 0;
        for (PatternError error : controller.getDefaultPatternState().getErrors()) {
            if (n++ >= 3) break;
            BlockPos pos = error.pos();
            out.append('[').append(error.getClass().getSimpleName()).append(" at ").append(pos.subtract(controller.getBlockPos()).toShortString())
                    .append(" has ").append(BuiltInRegistries.BLOCK.getKey(controller.getLevel().getBlockState(pos).getBlock())).append(']');
        }
        return out.toString();
    }
}
