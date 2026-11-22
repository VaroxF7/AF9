package me.cortex.voxy.seedgen.net;

import me.cortex.voxy.seedgen.VoxySeedGen;
import me.cortex.voxy.seedgen.config.VoxySeedGenConfig;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

import java.io.File;
import java.util.function.Supplier;

/**
 * Hands the world's generation settings (seed and every dimension's generator, the {@code WorldGenSettings} of level.dat) to each player who joins,
 * so SeedGen on a client of a dedicated server or a hosted (LAN / Essential) world can build the far terrain without anyone typing the seed.
 * Optional on both ends: a player without Noviux can still join a server with it and the other way round. The host turns it off with
 * {@code shareSeedWithPlayers} in noviux-seedgen.json.
 */
public final class SeedNet {
    private SeedNet() {}

    private static final String VERSION = "1";
    @SuppressWarnings("removal") // new ResourceLocation(ns, path) is the only constructor on 1.20.1
    public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation("voxy", "seedgen"), () -> VERSION, NetworkRegistry.acceptMissingOr(VERSION), NetworkRegistry.acceptMissingOr(VERSION));

    /** Common setup, both sides. */
    public static void register() {
        CHANNEL.messageBuilder(WorldGenPacket.class, 0, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(WorldGenPacket::encode)
                .decoder(WorldGenPacket::decode)
                .consumerMainThread(WorldGenPacket::handle)
                .add();
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        if (!VoxySeedGenConfig.get().shareSeedWithPlayers) return;
        if (!CHANNEL.isRemotePresent(player.connection.connection)) return;
        CompoundTag worldGen = worldGenOf(player.server);
        if (worldGen == null) return;
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new WorldGenPacket(worldGen));
    }

    /** WorldGenSettings of the server's level.dat (written when the world was created), null when it cannot be read */
    static CompoundTag worldGenOf(MinecraftServer server) {
        try {
            File dat = server.getWorldPath(LevelResource.LEVEL_DATA_FILE).toFile();
            if (!dat.isFile()) return null;
            CompoundTag root = NbtIo.readCompressed(dat);
            CompoundTag data = root.getCompound("Data");
            return data.contains("WorldGenSettings", Tag.TAG_COMPOUND) ? data.getCompound("WorldGenSettings") : null;
        } catch (Exception e) {
            VoxySeedGen.LOGGER.warn("Could not read level.dat to share the world generation settings: {}", e.toString());
            return null;
        }
    }

    public record WorldGenPacket(CompoundTag worldGen) {
        static void encode(WorldGenPacket packet, FriendlyByteBuf buf) {
            buf.writeNbt(packet.worldGen);
        }

        static WorldGenPacket decode(FriendlyByteBuf buf) {
            CompoundTag tag = buf.readAnySizeNbt();
            return new WorldGenPacket(tag == null ? new CompoundTag() : tag);
        }

        static void handle(WorldGenPacket packet, Supplier<NetworkEvent.Context> ctx) {
            // runs on the client's main thread; SharedSeed is plain data, so this class never loads client classes on a server
            SharedSeed.set(packet.worldGen);
            me.cortex.voxy.seedgen.SeedSource.sharedSettingsChanged();
            VoxySeedGen.LOGGER.info("The server shared its world generation settings (seed and generators) with SeedGen");
            ctx.get().setPacketHandled(true);
        }
    }
}
