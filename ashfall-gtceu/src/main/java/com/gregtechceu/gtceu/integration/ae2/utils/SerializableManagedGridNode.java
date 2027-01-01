package com.gregtechceu.gtceu.integration.ae2.utils;

import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.util.ProblemReporter;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import com.gregtechceu.gtceu.api.transfer.handler.INBTSerializable;

import appeng.api.networking.IGridNodeListener;
import appeng.me.ManagedGridNode;
import org.jetbrains.annotations.NotNull;

public class SerializableManagedGridNode extends ManagedGridNode implements INBTSerializable<CompoundTag> {

    public <T> SerializableManagedGridNode(T nodeOwner, IGridNodeListener<? super T> listener) {
        super(nodeOwner, listener);
    }

    @Override
    public CompoundTag serializeNBT(HolderLookup.@NotNull Provider provider) {
        TagValueOutput output = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, provider);
        super.serialize(output);
        return output.buildResult();
    }

    @Override
    public void deserializeNBT(HolderLookup.@NotNull Provider provider, @NotNull CompoundTag tag) {
        super.deserialize(TagValueInput.create(ProblemReporter.DISCARDING, provider, tag));
    }
}
