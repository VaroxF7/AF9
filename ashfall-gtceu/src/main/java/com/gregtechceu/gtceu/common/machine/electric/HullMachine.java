package com.gregtechceu.gtceu.common.machine.electric;

import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.util.ProblemReporter;
import com.gregtechceu.gtceu.GTCEu;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.blockentity.BlockEntityCreationInfo;
import com.gregtechceu.gtceu.api.capability.IMonitorComponent;
import com.gregtechceu.gtceu.api.machine.multiblock.part.TieredPartMachine;
import com.gregtechceu.gtceu.api.machine.trait.notifiable.NotifiableEnergyContainer;
import com.gregtechceu.gtceu.api.sync_system.ClassSyncData;
import com.gregtechceu.gtceu.api.sync_system.annotations.SaveField;
import com.gregtechceu.gtceu.api.sync_system.data_transformers.ValueTransformer;
import com.gregtechceu.gtceu.integration.ae2.machine.trait.GridNodeHostTrait;

import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.RegistryFriendlyByteBuf;

import brachy.modularui.api.drawable.IDrawable;
import brachy.modularui.drawable.GuiTextures;
import org.jetbrains.annotations.Nullable;

import javax.annotation.ParametersAreNonnullByDefault;

@ParametersAreNonnullByDefault
public class HullMachine extends TieredPartMachine implements IMonitorComponent {

    @SaveField(nbtKey = "grid_node")
    private final @Nullable Object gridNodeHost;

    @SaveField
    protected NotifiableEnergyContainer energyContainer;

    public HullMachine(BlockEntityCreationInfo info, int tier) {
        super(info, tier);
        if (GTCEu.Mods.isAE2Loaded()) {
            this.gridNodeHost = GridNodeHostTransformer.attachToMachine(this);
        } else {
            this.gridNodeHost = null;
        }

        long tierVoltage = GTValues.V[getTier()];
        this.energyContainer = attachTrait(
                new NotifiableEnergyContainer(tierVoltage * 16L, tierVoltage, 1L, tierVoltage, 1L));
        this.energyContainer.setSideOutputCondition(s -> s == getFrontFacing());
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (GTCEu.Mods.isAE2Loaded() && gridNodeHost instanceof GridNodeHostTrait connectedBlockEntity) {
            scheduleForNextServerTick(connectedBlockEntity::init);
        }
    }

    @Override
    public void onUnload() {
        super.onUnload();
        if (GTCEu.Mods.isAE2Loaded() && gridNodeHost instanceof GridNodeHostTrait connectedBlockEntity) {
            connectedBlockEntity.getMainNode().destroy();
        }
    }

    @Override
    public void setFrontFacing(Direction facing) {
        super.setFrontFacing(facing);
        if (isFacingValid(facing)) {
            if (GTCEu.Mods.isAE2Loaded() && gridNodeHost instanceof GridNodeHostTrait connectedBlockEntity) {
                connectedBlockEntity.init();
            }
        }
    }

    //////////////////////////////////////
    // ********** Misc **********//
    //////////////////////////////////////

    private static class GridNodeHostTransformer implements ValueTransformer<Object> {

        private static Object attachToMachine(HullMachine machine) {
            return machine.attachTrait(new GridNodeHostTrait(machine));
        }

        @Override
        public Tag serializeNBT(Object value, TransformerContext<Object> context) {
            if (GTCEu.Mods.isAE2Loaded() &&
                    context.currentValue() instanceof GridNodeHostTrait connectedBlockEntity) {
                var output = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, context.lookup());
                connectedBlockEntity.getMainNode().serialize(output);
                return output.buildResult();
            }
            return new CompoundTag();
        }

        @Override
        public @Nullable Object deserializeNBT(Tag tag, TransformerContext<Object> context) {
            if (GTCEu.Mods.isAE2Loaded() &&
                    context.currentValue() instanceof GridNodeHostTrait connectedBlockEntity &&
                    tag instanceof CompoundTag c) {
                connectedBlockEntity.getMainNode()
                        .deserialize(TagValueInput.create(ProblemReporter.DISCARDING, context.lookup(), c));
                return context.currentValue();
            }
            return null;
        }

        // No-op as this isn't synced to client
        @Override
        public void writeToPacket(RegistryFriendlyByteBuf buf, Object value, TransformerContext<Object> context) {}

        // No-op as this isn't synced to client
        @Override
        public @Nullable Object readFromPacket(RegistryFriendlyByteBuf buf, TransformerContext<Object> context) {
            return null;
        }
    }

    static {
        if (GTCEu.Mods.isAE2Loaded()) {
            ClassSyncData.getClassData(HullMachine.class).setCustomTransformerForField("gridNodeHost",
                    new GridNodeHostTransformer());
        }
    }

    @Override
    public int tintColor(int index) {
        if (index == 2) {
            return GTValues.VC[getTier()];
        }
        return super.tintColor(index);
    }

    @Override
    public IDrawable getIcon() {
        return GuiTextures.CROSS;
    }
}
