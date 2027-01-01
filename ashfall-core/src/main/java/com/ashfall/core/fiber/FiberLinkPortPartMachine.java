package com.ashfall.core.fiber;

import com.ashfall.core.common.StackData;
import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.blockentity.BlockEntityCreationInfo;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.feature.IDataStickInteractable;
import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility;
import com.gregtechceu.gtceu.api.machine.multiblock.part.MultiblockPartMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.part.TieredPartMachine;
import com.gregtechceu.gtceu.api.machine.trait.notifiable.NotifiableFluidTank;
import com.gregtechceu.gtceu.api.machine.trait.notifiable.NotifiableItemStackHandler;

import com.gregtechceu.gtceu.api.sync_system.annotations.SaveField;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import java.util.List;

/**
 * Fiber Link Port: the end of an optical fibre between a machine and its Logistics Hub. The machine's port sits in its
 * structure (the Photolithography Scanner Mk2 takes one); the hub has the other. Link them with a data stick: right-
 * click one port (the stick remembers it), right-click the other (both are linked, in either order).
 * <p>
 * The port is a pair of buffers the machine's recipes work on like any hatch: an <b>in</b> side the recipes take from
 * (items and fluids; gases are fluids) and an <b>out</b> side they put their results into. The hub fills the in side
 * and empties the out side ({@link LogisticsHubMachine}), so everything the player puts into the hub reaches the
 * machine and everything the machine makes comes back out of the hub. Any distance and dimension, as long as both
 * ends' chunks are loaded.
 */
public class FiberLinkPortPartMachine extends TieredPartMachine implements IDataStickInteractable {

    /** Registered by the port's definition (KubeJS), taken by the Mk2 scanner's and the hub's patterns. */
    public static final PartAbility FIBER_LINK = new PartAbility("ashfall_fiber_link");
    /** Data stick tag: the port the stick remembers, {dimension, pos}. */
    public static final String TAG = "ashfall_fiber";

    public static final int ITEM_SLOTS = 9, FLUID_TANKS = 4;
    public static final int TANK_CAPACITY = 16_000;

    @SaveField
    public final NotifiableItemStackHandler itemsIn, itemsOut;
    @SaveField
    public final NotifiableFluidTank fluidsIn, fluidsOut;
    /** The other end: dimension and position, or empty. */
    @SaveField
    private String peerDimension = "";
    @SaveField
    private long peerPos;

    public FiberLinkPortPartMachine(BlockEntityCreationInfo holder, int tier) {
        super(holder, tier);
        // IO.IN/OUT: the recipes read the in side and write the out side; the hub reaches the handlers directly,
        // so no pipe access (IO.NONE) is offered to the outside
        itemsIn = attachTrait(new NotifiableItemStackHandler(ITEM_SLOTS, IO.IN, IO.NONE));
        itemsOut = attachTrait(new NotifiableItemStackHandler(ITEM_SLOTS, IO.OUT, IO.NONE));
        fluidsIn = attachTrait(new NotifiableFluidTank(FLUID_TANKS, TANK_CAPACITY, IO.IN, IO.NONE));
        fluidsOut = attachTrait(new NotifiableFluidTank(FLUID_TANKS, TANK_CAPACITY, IO.OUT, IO.NONE));
    }

    //////////////////////////////////////
    // ************ Link ************//
    //////////////////////////////////////

    public boolean isLinked() {
        return !peerDimension.isEmpty();
    }

    /** The port at the other end, or null (not linked, its chunk not loaded, or it is gone). */
    public FiberLinkPortPartMachine peer() {
        if (!isLinked() || !(getLevel() instanceof ServerLevel level)) return null;
        Identifier id = Identifier.tryParse(peerDimension);
        if (id == null) return null;
        Level other = level.getServer().getLevel(net.minecraft.resources.ResourceKey.create(
                net.minecraft.core.registries.Registries.DIMENSION, id));
        BlockPos pos = BlockPos.of(peerPos);
        if (other == null || !other.isLoaded(pos)) return null;
        return MetaMachine.getMachine(other, pos) instanceof FiberLinkPortPartMachine port ? port : null;
    }

    private void setPeer(Level level, BlockPos pos) {
        peerDimension = level.dimension().identifier().toString();
        peerPos = pos.asLong();
        setChanged();
    }

    private void clearPeer() {
        peerDimension = "";
        peerPos = 0;
        setChanged();
    }

    /** Right-click with a data stick: the first port is remembered, the second one is linked to it. */
    @Override
    public InteractionResult onDataStickUse(Player player, ItemStack dataStick) {
        if (!(getLevel() instanceof ServerLevel level)) return InteractionResult.SUCCESS;
        CompoundTag linked = StackData.get(dataStick, TAG);
        if (linked == null) {
            CompoundTag tag = new CompoundTag();
            tag.putString("dimension", level.dimension().identifier().toString());
            tag.putLong("pos", getBlockPos().asLong());
            StackData.put(dataStick, TAG, tag);
            player.sendSystemMessage(Component.translatable("ashfall.fiber.stick_written", getBlockPos().getX(),
                    getBlockPos().getY(), getBlockPos().getZ()).withStyle(ChatFormatting.AQUA));
            return InteractionResult.SUCCESS;
        }
        CompoundTag tag = linked;
        Identifier id = Identifier.tryParse(tag.getStringOr("dimension", ""));
        BlockPos pos = BlockPos.of(tag.getLongOr("pos", 0L));
        Level other = id == null ? null : level.getServer().getLevel(net.minecraft.resources.ResourceKey.create(
                net.minecraft.core.registries.Registries.DIMENSION, id));
        if (other == null || !(MetaMachine.getMachine(other, pos) instanceof FiberLinkPortPartMachine port)) {
            // the remembered port is gone: this one is remembered instead
            StackData.remove(dataStick, TAG);
            return onDataStickUse(player, dataStick);
        }
        if (port == this) {
            StackData.remove(dataStick, TAG);
            player.sendSystemMessage(Component.translatable("ashfall.fiber.same_port").withStyle(ChatFormatting.YELLOW));
            return InteractionResult.SUCCESS;
        }
        // drop the old links of both, then link them
        FiberLinkPortPartMachine oldA = peer(), oldB = port.peer();
        if (oldA != null) oldA.clearPeer();
        if (oldB != null) oldB.clearPeer();
        setPeer(other, pos);
        port.setPeer(level, getBlockPos());
        StackData.remove(dataStick, TAG);
        player.sendSystemMessage(Component.translatable("ashfall.fiber.linked").withStyle(ChatFormatting.AQUA));
        return InteractionResult.SUCCESS;
    }

    /** Shift-right-click with a data stick: cut the link (both ends). */
    @Override
    public InteractionResult onDataStickShiftUse(Player player, ItemStack dataStick) {
        if (!(getLevel() instanceof ServerLevel)) return InteractionResult.SUCCESS;
        FiberLinkPortPartMachine other = peer();
        if (other != null) other.clearPeer();
        clearPeer();
        player.sendSystemMessage(Component.translatable("ashfall.fiber.cut").withStyle(ChatFormatting.YELLOW));
        return InteractionResult.SUCCESS;
    }

    //////////////////////////////////////
    // ************ GUI *************//
    //////////////////////////////////////

    /** Short status for the screens and tooltips. */
    public List<Component> statusLines() {
        return List.of(isLinked() ?
                Component.translatable(peer() != null ? "ashfall.fiber.status_ok" : "ashfall.fiber.status_far")
                        .withStyle(peer() != null ? ChatFormatting.GREEN : ChatFormatting.YELLOW) :
                Component.translatable("ashfall.fiber.status_unlinked").withStyle(ChatFormatting.RED));
    }
}
