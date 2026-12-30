package com.ashfall.lod.neoforge;

import com.ashfall.lod.sync.LodSyncProtocol;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * NeoForge 26.4.1 {@link CustomPacketPayload} wrappers for Ashfall LOD's ZSTD delta sync protocol.
 *
 * <p>Dedicated-server safe: zero client or Vulkan class references.
 */
public final class AshfallLodPayloads {

    private AshfallLodPayloads() {}

    public record HandshakePayload(byte[] data) implements CustomPacketPayload {
        public static final Type<HandshakePayload> TYPE =
                new Type<>(Identifier.fromNamespaceAndPath(AshfallLodMod.MOD_ID, "lod_handshake"));
        public static final StreamCodec<ByteBuf, HandshakePayload> STREAM_CODEC =
                StreamCodec.composite(ByteBufCodecs.BYTE_ARRAY, HandshakePayload::data, HandshakePayload::new);

        public static HandshakePayload from(LodSyncProtocol.Handshake hs) {
            return new HandshakePayload(hs.encode());
        }

        public LodSyncProtocol.Handshake decode() {
            return LodSyncProtocol.Handshake.decode(data);
        }

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record SyncRequestPayload(byte[] data) implements CustomPacketPayload {
        public static final Type<SyncRequestPayload> TYPE =
                new Type<>(Identifier.fromNamespaceAndPath(AshfallLodMod.MOD_ID, "lod_sync_request"));
        public static final StreamCodec<ByteBuf, SyncRequestPayload> STREAM_CODEC =
                StreamCodec.composite(ByteBufCodecs.BYTE_ARRAY, SyncRequestPayload::data, SyncRequestPayload::new);

        public static SyncRequestPayload from(LodSyncProtocol.ClientSyncRequest req) {
            return new SyncRequestPayload(req.encode());
        }

        public LodSyncProtocol.ClientSyncRequest decode() {
            return LodSyncProtocol.ClientSyncRequest.decode(data);
        }

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record SectionDeltaPayload(byte[] data) implements CustomPacketPayload {
        public static final Type<SectionDeltaPayload> TYPE =
                new Type<>(Identifier.fromNamespaceAndPath(AshfallLodMod.MOD_ID, "lod_section_delta"));
        public static final StreamCodec<ByteBuf, SectionDeltaPayload> STREAM_CODEC =
                StreamCodec.composite(ByteBufCodecs.BYTE_ARRAY, SectionDeltaPayload::data, SectionDeltaPayload::new);

        public static SectionDeltaPayload from(LodSyncProtocol.ServerSectionDelta delta) {
            return new SectionDeltaPayload(delta.encode());
        }

        public LodSyncProtocol.ServerSectionDelta decode() {
            return LodSyncProtocol.ServerSectionDelta.decode(data);
        }

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record BlockEditDeltaPayload(byte[] data) implements CustomPacketPayload {
        public static final Type<BlockEditDeltaPayload> TYPE =
                new Type<>(Identifier.fromNamespaceAndPath(AshfallLodMod.MOD_ID, "lod_block_edit_delta"));
        public static final StreamCodec<ByteBuf, BlockEditDeltaPayload> STREAM_CODEC =
                StreamCodec.composite(ByteBufCodecs.BYTE_ARRAY, BlockEditDeltaPayload::data, BlockEditDeltaPayload::new);

        public static BlockEditDeltaPayload from(LodSyncProtocol.ServerBlockEditDelta delta) {
            return new BlockEditDeltaPayload(delta.encode());
        }

        public LodSyncProtocol.ServerBlockEditDelta decode() {
            return LodSyncProtocol.ServerBlockEditDelta.decode(data);
        }

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }
}
