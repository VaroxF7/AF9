package com.ashfall.core.wireless;

import com.gregtechceu.gtceu.utils.ExtendedUseOnContext;
import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.blockentity.BlockEntityCreationInfo;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IAuxiliaryPowerPart;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gregtechceu.gtceu.api.machine.trait.notifiable.NotifiableEnergyContainer;
import com.gregtechceu.gtceu.api.machine.trait.recipe.RecipeHandlerList;
import com.gregtechceu.gtceu.utils.lang.FormattingUtil;

import com.gregtechceu.gtceu.api.sync_system.annotations.SyncToClient;
import com.gregtechceu.gtceu.api.sync_system.annotations.SaveField;
import com.gregtechceu.gtceu.api.sync_system.annotations.RerenderOnChanged;

import net.minecraft.ChatFormatting;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;

import java.util.List;
import java.util.UUID;

/**
 * Wireless Energy Receiver: an energy input hatch for any multiblock, fed by the transmitter it is linked to (right-
 * click with a data stick that holds a transmitter's link; shift-right-click copies this receiver's link onto the
 * stick). Any distance, any dimension ({@link WirelessChannels}).
 * <p>
 * It works at the transmitter's voltage and draws up to its own amperage per tick. When that voltage changes (the
 * first link, a new substation input) the multiblock reads its hatches anew.
 * <p>
 * Like GT's energy input hatches it has a power mode (screwdriver): Primary feeds the recipes, Auxiliary only the machine's
 * auxiliary demand (docs/auxiliary-power.md).
 */
public class WirelessReceiverHatch extends WirelessEnergyHatch implements IAuxiliaryPowerPart {

    @SaveField
    @SyncToClient
    @RerenderOnChanged
    protected boolean auxiliary;

    public WirelessReceiverHatch(BlockEntityCreationInfo holder, int tier, int amperage) {
        super(holder, tier, IO.IN, amperage);
    }

    //////////////////////////////////////
    // ****** Auxiliary power *******//
    //////////////////////////////////////

    @Override
    public boolean isAuxiliaryInput() {
        return auxiliary;
    }

    @Override
    public NotifiableEnergyContainer getAuxiliaryContainer() {
        return energyContainer;
    }

    public void setAuxiliary(boolean auxiliary) {
        if (this.auxiliary == auxiliary) return;
        this.auxiliary = auxiliary;
        setChanged();
        if (!isRemote()) {
            for (MultiblockControllerMachine controller : new java.util.ArrayList<>(getControllers())) {
                if (controller instanceof WorkableMultiblockMachine workable) workable.rebuildRecipeHandlers();
            }
        }
    }

    /** An auxiliary receiver is no part of the primary power: the recipes do not see it. */
    @Override
    public List<RecipeHandlerList> getRecipeHandlers() {
        return auxiliary ? List.of() : super.getRecipeHandlers();
    }

    @Override
    protected InteractionResult onScrewdriverClick(ExtendedUseOnContext context) {
        if (context.getPlayer().isShiftKeyDown()) return super.onScrewdriverClick(context);
        if (!isRemote()) {
            setAuxiliary(!auxiliary);
            context.getPlayer().sendOverlayMessage(Component.translatable(auxiliary ? "ashfall.power.hatch_aux" :
                    "ashfall.power.hatch_primary"));
        }
        return InteractionResult.SUCCESS;
    }

    /** Cyan as a primary receiver, blue as an auxiliary one (like GT's energy hatches). */
    @Override
    public int tintColor(int index) {
        if (index == 2 && auxiliary) return 0xFF2F7BFF;
        return super.tintColor(index);
    }

    /** Like GT's energy hatches: 16 ticks of full input. */
    @Override
    protected long capacity(long voltage) {
        return voltage * amperage * 16L;
    }

    @Override
    protected void tick(WirelessChannels channels) {
        WirelessChannels.Channel link = channels.get(getChannel());
        if (link == null) {
            // not linked, or the transmitter is gone
            if (voltage != 0) changeVoltage(0);
            return;
        }
        if (link.voltage != voltage && (getOffsetTimer() % 20 == 0 || voltage == 0)) changeVoltage(link.voltage);
        if (voltage <= 0 || link.voltage != voltage) return;
        long room = energyContainer.getEnergyCapacity() - energyContainer.getEnergyStored();
        long taken = link.take(Math.min(room, voltage * amperage));
        if (taken > 0) {
            energyContainer.changeEnergy(taken);
            channels.setDirty();
        }
    }

    /** New voltage: the multiblock reads its hatches anew. */
    private void changeVoltage(long newVoltage) {
        setVoltage(newVoltage);
        for (MultiblockControllerMachine controller : List.copyOf(getControllers())) {
            if (controller.isFormed() && controller instanceof WorkableMultiblockMachine workable) workable.rebuildRecipeHandlers();
        }
    }

    //////////////////////////////////////
    // ********* Data stick *********//
    //////////////////////////////////////

    /** Right-click with a linked data stick: link to its transmitter. */
    @Override
    public InteractionResult onDataStickUse(Player player, ItemStack dataStick) {
        if (!(getLevel() instanceof ServerLevel level)) return InteractionResult.SUCCESS;
        WirelessLink link = WirelessLink.read(dataStick);
        if (link == null) {
            player.sendSystemMessage(Component.translatable("ashfall.wireless.stick_empty").withStyle(ChatFormatting.RED));
            return InteractionResult.SUCCESS;
        }
        channel = link.channel().toString();
        setChanged();
        WirelessChannels.Channel target = WirelessChannels.get(level.getServer()).get(link.channel());
        changeVoltage(target == null ? 0 : target.voltage);
        player.sendSystemMessage(Component.translatable("ashfall.wireless.linked", link.where())
                .withStyle(ChatFormatting.AQUA));
        if (target == null) {
            player.sendSystemMessage(Component.translatable("ashfall.wireless.no_transmitter")
                    .withStyle(ChatFormatting.YELLOW));
        }
        return InteractionResult.SUCCESS;
    }

    /** Shift-right-click: copy this receiver's link onto the stick, for more receivers. */
    @Override
    public InteractionResult onDataStickShiftUse(Player player, ItemStack dataStick) {
        if (!(getLevel() instanceof ServerLevel level)) return InteractionResult.SUCCESS;
        UUID id = getChannel();
        WirelessChannels.Channel target = WirelessChannels.get(level.getServer()).get(id);
        if (target == null || target.dimension == null) {
            player.sendSystemMessage(Component.translatable("ashfall.wireless.no_transmitter")
                    .withStyle(ChatFormatting.YELLOW));
            return InteractionResult.SUCCESS;
        }
        WirelessLink link = new WirelessLink(id, target.dimension, target.pos, (int) target.amperage);
        link.write(dataStick);
        player.sendSystemMessage(Component.translatable("ashfall.wireless.stick_written", link.where())
                .withStyle(ChatFormatting.AQUA));
        return InteractionResult.SUCCESS;
    }

    //////////////////////////////////////
    // ************ GUI *************//
    //////////////////////////////////////

    @Override
    protected void addDisplayText(List<Component> text) {
        text.add(Component.translatable("ashfall.wireless.receiver.title", amperage).withStyle(ChatFormatting.AQUA));
        WirelessChannels channels = channels();
        UUID id = getChannel();
        WirelessChannels.Channel link = channels == null ? null : channels.get(id);
        if (id == null) {
            text.add(Component.translatable("ashfall.wireless.unlinked").withStyle(ChatFormatting.YELLOW));
        } else if (link == null) {
            text.add(Component.translatable("ashfall.wireless.no_transmitter").withStyle(ChatFormatting.RED));
        } else {
            text.add(Component.translatable("ashfall.wireless.channel", WirelessLink.shortId(id)));
            if (link.dimension != null) {
                text.add(Component.translatable("ashfall.wireless.from",
                        new WirelessLink(link.id, link.dimension, link.pos, (int) link.amperage).where()));
            }
            text.add(Component.translatable("ashfall.wireless.channel_buffer", FormattingUtil.formatNumbers(link.stored),
                    FormattingUtil.formatNumbers(link.capacity)));
        }
        text.add(Component.translatable(auxiliary ? "ashfall.wireless.mode_auxiliary" : "ashfall.wireless.mode_primary"));
        text.add(Component.translatable("ashfall.wireless.voltage", voltageText(voltage)));
        text.add(Component.translatable("ashfall.wireless.throughput", amperage,
                FormattingUtil.formatNumbers(Math.max(0, voltage) * amperage)));
        text.add(Component.translatable("ashfall.wireless.buffer",
                FormattingUtil.formatNumbers(energyContainer.getEnergyStored()),
                FormattingUtil.formatNumbers(energyContainer.getEnergyCapacity())));
        text.add(Component.translatable("ashfall.wireless.receiver.hint").withStyle(ChatFormatting.DARK_GRAY));
    }
}
