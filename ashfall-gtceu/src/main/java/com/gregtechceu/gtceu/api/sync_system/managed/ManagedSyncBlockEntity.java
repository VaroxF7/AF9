package com.gregtechceu.gtceu.api.sync_system.managed;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import java.nio.ByteBuffer;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.Codec;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.core.HolderGetter;
import com.gregtechceu.gtceu.api.blockentity.BlockEntityCreationInfo;
import com.gregtechceu.gtceu.api.sync_system.SyncDataHolder;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.network.connection.ConnectionType;

import io.netty.buffer.Unpooled;
import lombok.Getter;
import lombok.Setter;
import org.jetbrains.annotations.MustBeInvokedByOverriders;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

/**
 * A BlockEntity that manages sync and save data via the {@code ISyncManaged} syncdata system.
 * 
 * @see ISyncManaged
 */
public abstract class ManagedSyncBlockEntity extends BlockEntity implements ISyncManaged {

    private static final MapCodec<CompoundTag> RAW_TAG_CODEC = MapCodec.assumeMapUnsafe(CompoundTag.CODEC);

    @Getter
    protected final SyncDataHolder syncDataHolder = new SyncDataHolder(this);
    @Getter
    @Setter
    private boolean isDirty;

    public ManagedSyncBlockEntity(BlockEntityCreationInfo info) {
        super(info.type(), info.pos(), info.state());
    }

    public ManagedSyncBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState blockState) {
        super(type, pos, blockState);
    }

    /**
     * Saves BE data to world save.
     */
    @Override
    protected final void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        output.store(RAW_TAG_CODEC, getSyncDataHolder().serializeNBT(getRegistries(null)));
    }

    @Override
    protected final void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        loadAdditional(input.read(RAW_TAG_CODEC).orElseGet(CompoundTag::new), getRegistries(input.lookup()));
    }

    /**
     * Loads BE data from world save.<br>
     * Override this to add logic for modifying saved data before it is loaded (e.g. for cross-version
     * compatibility).<br>
     * When overriding, {@code super.load(tag)} must be called <b>AFTER</b> any custom logic.
     *
     * @param tag        The tag to load
     * @param registries Registry lookup
     */
    @MustBeInvokedByOverriders
    public void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        getSyncDataHolder().deserializeNBT(registries, tag);
    }

    @Override
    public final void handleUpdateTag(ValueInput input) {
        readClientPacket(input);
    }

    @Override
    public final void onDataPacket(Connection net, ValueInput input) {
        readClientPacket(input);
    }

    /**
     * Called to gather BE data to be sent when a client loads this BE.
     */
    @Override
    public CompoundTag getUpdateTag(HolderGetter.Provider lookup) {
        return writeClientPacket(getRegistries(lookup), true);
    }

    /**
     * Called to get an update packet which is sent to clients to notify them when a loaded BE's data changes.
     */
    @Override
    public @Nullable Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this, (b, r) -> writeClientPacket(getRegistries(r), false));
    }

    private void readClientPacket(ValueInput input) {
        RegistryAccess registries = getRegistries(input.lookup());
        byte[] data = input.read("data", Codec.BYTE_BUFFER).map(ManagedSyncBlockEntity::toArray).orElse(new byte[0]);
        var buffer = new RegistryFriendlyByteBuf(Unpooled.wrappedBuffer(data), registries, ConnectionType.NEOFORGE);
        getSyncDataHolder().readClientPacket(registries, buffer);
    }

    private static byte[] toArray(ByteBuffer buffer) {
        byte[] data = new byte[buffer.remaining()];
        buffer.get(data);
        return data;
    }

    /**
     * Block entities are always saved and loaded with the full registries, only the parameter types are narrower.
     */
    private RegistryAccess getRegistries(@Nullable HolderGetter.Provider lookup) {
        if (lookup instanceof RegistryAccess registries) return registries;
        if (getLevel() != null) return getLevel().registryAccess();
        return RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
    }

    private CompoundTag writeClientPacket(RegistryAccess lookup, boolean fullSync) {
        var stream = new RegistryFriendlyByteBuf(Unpooled.buffer(), lookup, ConnectionType.NEOFORGE);
        if (fullSync) getSyncDataHolder().resyncAllFields();
        getSyncDataHolder().writeClientPacket(lookup, stream);

        stream.capacity(stream.readableBytes());
        CompoundTag data = new CompoundTag();
        data.putByteArray("data", stream.array());
        return data;
    }

    @Override
    public @Nullable ISyncManaged getParentSyncObject() {
        return null;
    }

    @Override
    public final void markAsChanged() {
        isDirty = true;
    }

    @Override
    public void setChanged() {
        if (getLevel() != null) {
            getLevel().blockEntityChanged(getBlockPos());
        }
    }

    /**
     * Called each tick on the server side.
     */
    @MustBeInvokedByOverriders
    public void serverTick() {
        setChanged();
        if (isDirty) {
            Objects.requireNonNull(getLevel()).sendBlockUpdated(getBlockPos(), getBlockState(), getBlockState(),
                    Block.UPDATE_CLIENTS);
            isDirty = false;
        }
    }

    /**
     * Called each tick on the client side.
     */
    public void clientTick() {}
}
