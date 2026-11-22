package me.cortex.voxy.lodsync;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.function.Supplier;

/**
 * Multiplayer LOD channel (voxy:lod), optional on both ends. Server to client: what the server offers (Hello), which sections a region has with
 * their versions (Region), and sections (Section, with the block states and biomes the client has not been told yet). Client to server: which
 * regions it wants listed, which sections it wants, and sections it uploads to fill gaps (in pieces: a client packet may not exceed 32 KB).
 */
public final class LodNet {
    private LodNet() {}

    private static final String VERSION = "1";
    @SuppressWarnings("removal") // new ResourceLocation(ns, path) is the only constructor on 1.20.1
    public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation("voxy", "lod"), () -> VERSION, NetworkRegistry.acceptMissingOr(VERSION), NetworkRegistry.acceptMissingOr(VERSION));

    /** bytes of a section carried by one upload piece (client packets are limited to 32767 bytes) */
    public static final int UPLOAD_PIECE = 28_000;

    /** what the client side does with server messages; set by the client's setup, so this class never names client classes */
    public interface ClientSink {
        void hello(Hello msg);
        void region(Region msg);
        void section(Section msg);
    }

    public static volatile ClientSink clientSink;

    public static void register() {
        int i = 0;
        CHANNEL.messageBuilder(Hello.class, i++, NetworkDirection.PLAY_TO_CLIENT).encoder(Hello::encode).decoder(Hello::decode).consumerNetworkThread(LodNet::onHello).add();
        CHANNEL.messageBuilder(Region.class, i++, NetworkDirection.PLAY_TO_CLIENT).encoder(Region::encode).decoder(Region::decode).consumerNetworkThread(LodNet::onRegion).add();
        CHANNEL.messageBuilder(Section.class, i++, NetworkDirection.PLAY_TO_CLIENT).encoder(Section::encode).decoder(Section::decode).consumerNetworkThread(LodNet::onSection).add();
        CHANNEL.messageBuilder(RegionsWanted.class, i++, NetworkDirection.PLAY_TO_SERVER).encoder(RegionsWanted::encode).decoder(RegionsWanted::decode).consumerNetworkThread(LodNet::onRegionsWanted).add();
        CHANNEL.messageBuilder(SectionsWanted.class, i++, NetworkDirection.PLAY_TO_SERVER).encoder(SectionsWanted::encode).decoder(SectionsWanted::decode).consumerNetworkThread(LodNet::onSectionsWanted).add();
        CHANNEL.messageBuilder(Mappings.class, i++, NetworkDirection.PLAY_TO_SERVER).encoder(Mappings::encode).decoder(Mappings::decode).consumerNetworkThread(LodNet::onMappings).add();
        CHANNEL.messageBuilder(UploadPiece.class, i++, NetworkDirection.PLAY_TO_SERVER).encoder(UploadPiece::encode).decoder(UploadPiece::decode).consumerNetworkThread(LodNet::onUploadPiece).add();
    }

    public static void send(ServerPlayer player, Object msg) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), msg);
    }

    // ---- handlers: the work goes to the sync threads, never the server or render thread ----

    private static void onHello(Hello m, Supplier<NetworkEvent.Context> ctx) { ClientSink s = clientSink; if (s != null) s.hello(m); ctx.get().setPacketHandled(true); }
    private static void onRegion(Region m, Supplier<NetworkEvent.Context> ctx) { ClientSink s = clientSink; if (s != null) s.region(m); ctx.get().setPacketHandled(true); }
    private static void onSection(Section m, Supplier<NetworkEvent.Context> ctx) { ClientSink s = clientSink; if (s != null) s.section(m); ctx.get().setPacketHandled(true); }
    private static void onRegionsWanted(RegionsWanted m, Supplier<NetworkEvent.Context> ctx) { ServerPlayer p = ctx.get().getSender(); if (p != null) LodSyncServer.regionsWanted(p, m); ctx.get().setPacketHandled(true); }
    private static void onSectionsWanted(SectionsWanted m, Supplier<NetworkEvent.Context> ctx) { ServerPlayer p = ctx.get().getSender(); if (p != null) LodSyncServer.sectionsWanted(p, m); ctx.get().setPacketHandled(true); }
    private static void onMappings(Mappings m, Supplier<NetworkEvent.Context> ctx) { ServerPlayer p = ctx.get().getSender(); if (p != null) LodSyncServer.mappings(p, m); ctx.get().setPacketHandled(true); }
    private static void onUploadPiece(UploadPiece m, Supplier<NetworkEvent.Context> ctx) { ServerPlayer p = ctx.get().getSender(); if (p != null) LodSyncServer.uploadPiece(p, m); ctx.get().setPacketHandled(true); }

    // ---- messages ----

    /** the server shares LODs: how far, how fast it sends, and how much it accepts (0 = no uploads) */
    public record Hello(int maxRadiusChunks, int sendBytesPerSecond, int uploadBytesPerSecond) {
        void encode(FriendlyByteBuf b) { b.writeVarInt(this.maxRadiusChunks); b.writeVarInt(this.sendBytesPerSecond); b.writeVarInt(this.uploadBytesPerSecond); }
        static Hello decode(FriendlyByteBuf b) { return new Hello(b.readVarInt(), b.readVarInt(), b.readVarInt()); }
    }

    public record Region(String dimension, long region, long[] ids, int[] versions) {
        void encode(FriendlyByteBuf b) {
            b.writeUtf(this.dimension);
            b.writeLong(this.region);
            b.writeVarInt(this.ids.length);
            for (int i = 0; i < this.ids.length; i++) { b.writeLong(this.ids[i]); b.writeVarInt(this.versions[i]); }
        }
        static Region decode(FriendlyByteBuf b) {
            String dim = b.readUtf();
            long region = b.readLong();
            int n = Math.min(b.readVarInt(), 200_000);
            long[] ids = new long[n];
            int[] vs = new int[n];
            for (int i = 0; i < n; i++) { ids[i] = b.readLong(); vs[i] = b.readVarInt(); }
            return new Region(dim, region, ids, vs);
        }
    }

    /**
     * One section, with the sender's ids for block states and biomes it uses that the receiver was not told about yet. Server to client only;
     * uploads carry the same content in {@link Mappings} and {@link UploadPiece}.
     */
    public record Section(String dimension, long id, int version, int rawSize, byte[] data, int[] stateIds, CompoundTag[] states, int[] biomeIds, String[] biomes) {
        void encode(FriendlyByteBuf b) {
            b.writeUtf(this.dimension);
            b.writeLong(this.id);
            b.writeVarInt(this.version);
            b.writeVarInt(this.rawSize);
            b.writeByteArray(this.data);
            writeMappings(b, this.stateIds, this.states, this.biomeIds, this.biomes);
        }
        static Section decode(FriendlyByteBuf b) {
            String dim = b.readUtf();
            long id = b.readLong();
            int version = b.readVarInt();
            int raw = b.readVarInt();
            byte[] data = b.readByteArray(SectionCodec.MAX_RAW);
            Mappings m = readMappings(b);
            return new Section(dim, id, version, raw, data, m.stateIds, m.states, m.biomeIds, m.biomes);
        }
    }

    public record RegionsWanted(String dimension, long[] regions) {
        void encode(FriendlyByteBuf b) { b.writeUtf(this.dimension); b.writeLongArray(this.regions); }
        static RegionsWanted decode(FriendlyByteBuf b) { return new RegionsWanted(b.readUtf(), b.readLongArray(null, 256)); }
    }

    public record SectionsWanted(String dimension, long[] ids) {
        void encode(FriendlyByteBuf b) { b.writeUtf(this.dimension); b.writeLongArray(this.ids); }
        static SectionsWanted decode(FriendlyByteBuf b) { return new SectionsWanted(b.readUtf(), b.readLongArray(null, 2048)); }
    }

    /** the client's ids for block states and biomes in sections it is about to upload */
    public record Mappings(int[] stateIds, CompoundTag[] states, int[] biomeIds, String[] biomes) {
        void encode(FriendlyByteBuf b) { writeMappings(b, this.stateIds, this.states, this.biomeIds, this.biomes); }
        static Mappings decode(FriendlyByteBuf b) { return readMappings(b); }
    }

    public record UploadPiece(String dimension, long id, int rawSize, int part, int parts, byte[] bytes) {
        void encode(FriendlyByteBuf b) { b.writeUtf(this.dimension); b.writeLong(this.id); b.writeVarInt(this.rawSize); b.writeVarInt(this.part); b.writeVarInt(this.parts); b.writeByteArray(this.bytes); }
        static UploadPiece decode(FriendlyByteBuf b) { return new UploadPiece(b.readUtf(), b.readLong(), b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readByteArray(UPLOAD_PIECE)); }
    }

    private static void writeMappings(FriendlyByteBuf b, int[] stateIds, CompoundTag[] states, int[] biomeIds, String[] biomes) {
        b.writeVarInt(stateIds.length);
        for (int i = 0; i < stateIds.length; i++) { b.writeVarInt(stateIds[i]); b.writeNbt(states[i]); }
        b.writeVarInt(biomeIds.length);
        for (int i = 0; i < biomeIds.length; i++) { b.writeVarInt(biomeIds[i]); b.writeUtf(biomes[i]); }
    }

    private static Mappings readMappings(FriendlyByteBuf b) {
        int n = Math.min(b.readVarInt(), 65536);
        int[] ids = new int[n];
        CompoundTag[] states = new CompoundTag[n];
        for (int i = 0; i < n; i++) { ids[i] = b.readVarInt(); states[i] = b.readNbt(); }
        int m = Math.min(b.readVarInt(), 65536);
        int[] bids = new int[m];
        String[] names = new String[m];
        for (int i = 0; i < m; i++) { bids[i] = b.readVarInt(); names[i] = b.readUtf(); }
        return new Mappings(ids, states, bids, names);
    }

    /** an id list as a growing int array where unknown entries are -1 */
    public static int[] grow(int[] map, int index) {
        if (index < map.length) return map;
        int[] out = java.util.Arrays.copyOf(map, Math.max(index + 1, map.length * 2));
        java.util.Arrays.fill(out, map.length, out.length, -1);
        return out;
    }
}
