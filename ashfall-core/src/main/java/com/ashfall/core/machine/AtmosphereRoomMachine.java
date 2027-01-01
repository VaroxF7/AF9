package com.ashfall.core.machine;

import net.minecraft.server.level.ServerLevel;
import com.ashfall.core.compat.SpaceSuits;
import com.gregtechceu.gtceu.api.blockentity.BlockEntityCreationInfo;
import com.gregtechceu.gtceu.api.machine.TickableSubscription;
import com.gregtechceu.gtceu.api.multiblock.util.RelativeDirection;

import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.neoforged.fml.ModList;

import java.util.ArrayList;
import java.util.List;

/**
 * The Atmospheric Simulation Room (structure and recipe type in
 * {@code ashfall-core/src/main/java/com/ashfall/core/startup/machines/AtmosphericSimulation.java}): a pressure room after GT's
 * Cleanroom that holds a Lunar atmosphere anywhere. The controller in the ceiling centre houses the
 * Atmospheric Simulator; XPS and NVM circuits (the tiers circuits_ashfall.js had parked) build in its
 * lunar air.
 * <p>
 * The room is genuinely lunar inside: a player who walks in without a full Ad Astra space suit
 * takes Ad Astra's own oxygen damage (like its airless dimensions), suit or hurt, every second.
 */
public class AtmosphereRoomMachine extends ProcessMachine {

    /** The room's recipe type (gtceu namespace). */
    public static final String RECIPE_TYPE = "atmospheric_simulation";

    /** Ticks between two suit checks. */
    private static final int SUIT_INTERVAL = 20;

    private TickableSubscription suitSubs;

    public AtmosphereRoomMachine(BlockEntityCreationInfo holder) {
        super(holder);
    }

    @Override
    public String titleKey() {
        return "ashfall.atmosphere.console.title";
    }

    @Override
    public int modeColor(int index) {
        return 0xFF8FD0FF;
    }

    //////////////////////////////////////
    // ********* Lunar air **********//
    //////////////////////////////////////

    @Override
    protected void onStructureFormed() {
        super.onStructureFormed();
        suitSubs = subscribeServerTick(suitSubs, this::tickSuits);
    }

    @Override
    protected void onStructureInvalid() {
        super.onStructureInvalid();
        unsubscribeSuits();
    }

    @Override
    public void onUnload() {
        super.onUnload();
        unsubscribeSuits();
    }

    private void unsubscribeSuits() {
        if (suitSubs != null) {
            suitSubs.unsubscribe();
            suitSubs = null;
        }
    }

    /** Hurts the unsuited inside the room's lunar air, like the Moon's vacuum. */
    private void tickSuits() {
        if (getOffsetTimer() % SUIT_INTERVAL != 0 || !isFormed()) return;
        if (!SpaceSuits.available()) return;
        if (!(getLevel() instanceof ServerLevel level)) return;
        AABB room = interiorBox();
        if (room == null) return;
        for (Player player : level.getEntitiesOfClass(Player.class, room,
                e -> e instanceof ServerPlayer && !e.isCreative() && !e.isSpectator())) {
            if (SpaceSuits.isWorn(player)) continue;
            player.hurtServer(level, SpaceSuits.noAir(level), 2.0F);
            player.setAirSupply(-80);
        }
    }

    /**
     * The room's air, in world coords: 27 x 4 x 30 inside the 31 x 6 x 31 shell, under the ceiling
     * controller (offsets mirror the KubeJS pattern: x -13..13, up -4..-1, back -30..-1).
     */
    private AABB interiorBox() {
        boolean flipped = isFlipped();
        Direction up = RelativeDirection.UP.getRelativeFacing(getFrontFacing(), getUpwardsFacing(), flipped);
        Direction back = RelativeDirection.BACK.getRelativeFacing(getFrontFacing(), getUpwardsFacing(), flipped);
        Direction left = RelativeDirection.LEFT.getRelativeFacing(getFrontFacing(), getUpwardsFacing(), flipped);
        double px = getBlockPos().getX() + 0.5, py = getBlockPos().getY() + 0.5, pz = getBlockPos().getZ() + 0.5;
        double minX = Double.POSITIVE_INFINITY, minY = Double.POSITIVE_INFINITY, minZ = Double.POSITIVE_INFINITY;
        double maxX = Double.NEGATIVE_INFINITY, maxY = Double.NEGATIVE_INFINITY, maxZ = Double.NEGATIVE_INFINITY;
        for (double lx : new double[] { -13.5, 13.5 }) {
            for (double ly : new double[] { -4.5, -0.5 }) {
                for (double lz : new double[] { -30.5, -0.5 }) {
                    double wx = px + lx * left.getStepX() + ly * up.getStepX() + lz * back.getStepX();
                    double wy = py + lx * left.getStepY() + ly * up.getStepY() + lz * back.getStepY();
                    double wz = pz + lx * left.getStepZ() + ly * up.getStepZ() + lz * back.getStepZ();
                    minX = Math.min(minX, wx);
                    minY = Math.min(minY, wy);
                    minZ = Math.min(minZ, wz);
                    maxX = Math.max(maxX, wx);
                    maxY = Math.max(maxY, wy);
                    maxZ = Math.max(maxZ, wz);
                }
            }
        }
        return new AABB(minX, minY, minZ, maxX, maxY, maxZ);
    }

    //////////////////////////////////////
    // *********** Screen **********//
    //////////////////////////////////////

    /** Lunar atmosphere, and what the room is doing. */
    @Override
    public List<Component> infoLines() {
        List<Component> lines = new ArrayList<>();
        lines.add(Component.translatable("ashfall.atmosphere.console.air"));
        var logic = getRecipeLogic();
        if (logic.isWorking()) {
            lines.add(Component.translatable("ashfall.atmosphere.console.running"));
        } else if (!ModList.get().isLoaded("ad_astra")) {
            lines.add(Component.translatable("ashfall.atmosphere.console.no_suits"));
        } else {
            lines.add(Component.translatable("ashfall.atmosphere.console.idle"));
        }
        String output = getCurrentOutput();
        if (!output.isEmpty()) lines.add(Component.translatable("ashfall.atmosphere.console.output", output));
        return lines;
    }
}
