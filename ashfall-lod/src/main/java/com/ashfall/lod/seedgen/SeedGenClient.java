package com.ashfall.lod.seedgen;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalLong;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

import com.ashfall.lod.api.LodConfig;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Starts SeedGen when a world is joined, keeps it around the player and offers {@code /seedgen}. Client only.
 *
 * <p>SeedGen needs the world's generator. The client has it for its own worlds; on somebody else's server {@link SeedServer} makes it from the seed the
 * player types once.
 */
public final class SeedGenClient {

    private static final Logger LOGGER = LoggerFactory.getLogger("ashfall_lod/seedgen");

    private final LodConfig config;
    /** Gives the LOD world of a dimension, or null while there is none. */
    private final Function<String, SeedTarget> targets;

    private SeedGenerator generator;
    private SeedTarget generatorTarget;
    /** Stopped generators whose last chunk may still be in work; the world must not close before they are done. */
    private final List<SeedGenerator> retired = new ArrayList<>();
    /** The generator that ran last, so a new one in the same dimension goes on where it stopped. */
    private SeedGenerator last;
    private boolean stoppedByPlayer;
    private boolean rebuild;
    private Pregen pregen;
    /** The server the player is on, or null in an own world. */
    private SeedServer remote;
    /** The {@link SeedVersion} of a level, worked out in the background. */
    private ServerLevel versionLevel;
    private CompletableFuture<Long> version;

    private record Pregen(ServerLevel level, int chunkX, int chunkZ, int radius, int threads) {
    }

    private SeedGenClient(LodConfig config, Function<String, SeedTarget> targets) {
        this.config = config;
        this.targets = targets;
    }

    public static void install(LodConfig config, Function<String, SeedTarget> targets) {
        SeedGenClient client = new SeedGenClient(config, targets);
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post event) -> client.tick());
        NeoForge.EVENT_BUS.addListener((RegisterClientCommandsEvent event) -> client.registerCommands(event));
        // Runs on the server thread while the world is still open, so no worker uses a closed world.
        NeoForge.EVENT_BUS.addListener((ServerStoppingEvent event) -> client.worldClosing());
    }

    private synchronized void worldClosing() {
        stopGenerator();
        retired.forEach(SeedGenerator::stopAndWait);
        forget();
    }

    /** Back to the state before a world was joined. */
    private void forget() {
        retired.clear();
        last = null;
        version = null;
        versionLevel = null;
        stoppedByPlayer = false;
        rebuild = false;
        pregen = null;
    }

    private synchronized void tick() {
        LocalPlayer player = Minecraft.getInstance().player;
        followConnection();
        ServerLevel level = serverLevel();
        SeedTarget target = level == null ? null : targets.apply(level.dimension().identifier().toString());
        boolean wanted = pregen != null || config.isEnableAnalyticalFeeder() && config.isLodEnabled() && !stoppedByPlayer;
        if (player == null || target == null || !wanted) {
            stopGenerator();
            return;
        }
        if (generator != null && (generator.level != level || generatorTarget != target)) {
            stopGenerator();
        }
        if (pregen != null && pregen.level != level) {
            pregen = null;
        }
        if (generator == null) {
            Long now = versionOf(level);
            if (now == null) {
                return;
            }
            target.setVersion(now);
            if (remote != null && remote.isFirstUse()) {
                compareBiomes(Minecraft.getInstance().level, player, level);
            }
            generator = new SeedGenerator(level, target, rebuild, last);
            generatorTarget = target;
            LOGGER.info("SeedGen started in {}: radius {} chunks, threads: {}", level.dimension().identifier(),
                    config.getSeedGenRadiusChunks(), config.getEffectiveFeederThreads());
        }
        int view = Minecraft.getInstance().options.getEffectiveRenderDistance();
        if (pregen != null) {
            generator.update(pregen.chunkX, pregen.chunkZ, pregen.radius, 0, pregen.threads);
            if (generator.isFinished()) {
                say(player, "Pregeneration finished: " + generator.status());
                pregen = null;
            }
        } else {
            generator.update(player.chunkPosition().x(), player.chunkPosition().z(), config.getSeedGenRadiusChunks(), view,
                    config.getEffectiveFeederThreads());
        }
    }

    /** Opens and closes {@link #remote} with the connection. */
    private void followConnection() {
        Minecraft minecraft = Minecraft.getInstance();
        if (remote != null && !remote.isFor(minecraft)) {
            closeRemote();
            forget();
            remote = null;
        }
        if (remote == null && minecraft.getConnection() != null && minecraft.level != null && minecraft.getSingleplayerServer() == null) {
            remote = new SeedServer(minecraft);
        }
    }

    private void closeRemote() {
        stopGenerator();
        List<SeedGenerator> running = List.copyOf(retired);
        retired.clear();
        last = null;
        pregen = null;
        remote.close(() -> running.forEach(SeedGenerator::stopAndWait));
    }

    /** Null while it is still being worked out. */
    private Long versionOf(ServerLevel level) {
        if (versionLevel != level) {
            versionLevel = level;
            version = CompletableFuture.supplyAsync(() -> SeedVersion.of(level), work -> new SeedThread(work, "ashfall-seedgen-version").start()).exceptionally(e -> {
                LOGGER.error("SeedGen cannot see whether the world generation changed, what is stored stays as it is", e);
                return 0L;
            });
        }
        return version.getNow(null);
    }

    private void stopGenerator() {
        if (generator != null) {
            generator.stop();
            retired.add(generator);
            last = generator;
            LOGGER.info("SeedGen stopped: {}", generator.status());
            generator = null;
            generatorTarget = null;
        }
    }

    /** The dimension the player is in with its generator, or null while there is none. */
    private ServerLevel serverLevel() {
        Minecraft minecraft = Minecraft.getInstance();
        if (remote != null) {
            return remote.isFor(minecraft) ? remote.level(minecraft) : null;
        }
        IntegratedServer server = minecraft.getSingleplayerServer();
        return server == null || minecraft.level == null || !server.isRunning() ? null : server.getLevel(minecraft.level.dimension());
    }

    private void registerCommands(RegisterClientCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("seedgen")
                .executes(c -> status(c.getSource()))
                .then(Commands.literal("status").executes(c -> status(c.getSource())))
                .then(Commands.literal("start")
                        .executes(c -> start(c.getSource(), 0))
                        .then(Commands.argument("radius", IntegerArgumentType.integer(32, 2048))
                                .executes(c -> start(c.getSource(), IntegerArgumentType.getInteger(c, "radius")))))
                .then(Commands.literal("stop").executes(c -> stop(c.getSource())))
                .then(Commands.literal("reset").executes(c -> reset(c.getSource())))
                .then(Commands.literal("pregen")
                        .then(Commands.argument("radius", IntegerArgumentType.integer(1, 2048))
                                .executes(c -> pregen(c.getSource(), IntegerArgumentType.getInteger(c, "radius"), 0))
                                .then(Commands.argument("threads", IntegerArgumentType.integer(1, 64))
                                        .executes(c -> pregen(c.getSource(), IntegerArgumentType.getInteger(c, "radius"),
                                                IntegerArgumentType.getInteger(c, "threads"))))))
                .then(Commands.literal("seed")
                        .then(Commands.argument("seed", StringArgumentType.greedyString())
                                .executes(c -> seed(c.getSource(), StringArgumentType.getString(c, "seed")))))
                .then(Commands.literal("verify").executes(c -> verify(c.getSource()))));
    }

    private synchronized int status(CommandSourceStack source) {
        return tell(source, "SeedGen: " + describe());
    }

    private String describe() {
        if (remote != null && serverLevel() == null) {
            return remote.describe();
        }
        if (generator != null) {
            return (pregen != null ? "pregenerating, " : "") + generator.status();
        }
        if (!config.isLodEnabled()) {
            return "off, because LODs are off in the video settings";
        }
        if (!config.isEnableAnalyticalFeeder()) {
            return "off in the video settings";
        }
        return stoppedByPlayer ? "stopped, /seedgen start continues" : "waiting for the LOD world of this dimension";
    }

    private synchronized int start(CommandSourceStack source, int radius) {
        if (radius > 0) {
            config.setSeedGenRadiusChunks(radius);
        }
        config.setEnableAnalyticalFeeder(true);
        config.save();
        stoppedByPlayer = false;
        tick();
        return status(source);
    }

    private synchronized int stop(CommandSourceStack source) {
        stoppedByPlayer = true;
        pregen = null;
        stopGenerator();
        return tell(source, "SeedGen stopped until /seedgen start or the next time you join");
    }

    private synchronized int reset(CommandSourceStack source) {
        stopGenerator();
        rebuild = true;
        last = null;
        stoppedByPlayer = false;
        tick();
        return tell(source, "SeedGen starts over and builds all its chunks again. Chunks you visited stay as they are.");
    }

    private synchronized int seed(CommandSourceStack source, String text) {
        ClientLevel level = Minecraft.getInstance().level;
        if (remote == null || level == null) {
            return tell(source, "SeedGen knows the seed of your own worlds, this is only for servers");
        }
        OptionalLong seed = WorldOptions.parseSeed(text);
        if (seed.isEmpty()) {
            return tell(source, "A seed is needed. Operators see it with /seed.");
        }
        closeRemote();
        try {
            remote.setSeed(seed.getAsLong());
        } catch (IOException e) {
            LOGGER.error("Cannot store the seed", e);
            return tell(source, "The seed could not be stored, see the log");
        }
        stoppedByPlayer = false;
        tick();
        return tell(source, "The seed is remembered for this server. SeedGen starts once it has read the world generation of your mods.");
    }

    private synchronized int pregen(CommandSourceStack source, int radius, int threads) {
        LocalPlayer player = Minecraft.getInstance().player;
        ServerLevel level = serverLevel();
        if (level == null || player == null) {
            return status(source);
        }
        int count = threads > 0 ? threads : Math.max(1, Runtime.getRuntime().availableProcessors() - 2);
        pregen = new Pregen(level, player.chunkPosition().x(), player.chunkPosition().z(), radius, count);
        tick();
        return tell(source, "SeedGen builds " + radius + " chunks in every direction on " + count + " threads. /seedgen status shows the progress.");
    }

    /** Nothing a server sends tells its seed, but its land does: with a wrong one the biomes around the player are different. */
    private static void compareBiomes(ClientLevel client, LocalPlayer player, ServerLevel level) {
        Map<BlockPos, ResourceKey<Biome>> real = new HashMap<>();
        for (int dz = -8; dz <= 8; dz++) {
            for (int dx = -8; dx <= 8; dx++) {
                int x = player.chunkPosition().x() + dx;
                int z = player.chunkPosition().z() + dz;
                if (client.getChunk(x, z, ChunkStatus.FULL, false) instanceof LevelChunk chunk) {
                    BlockPos pos = new BlockPos(x * 16 + 10, chunk.getHeight(Heightmap.Types.WORLD_SURFACE, 10, 10), z * 16 + 10);
                    client.getBiome(pos).unwrapKey().ifPresent(biome -> real.put(pos, biome));
                }
            }
        }
        if (real.isEmpty()) {
            return;
        }
        CompletableFuture.supplyAsync(() -> {
            SeedThread.workFor(level.getServer());
            return real.entrySet().stream().filter(e -> level.getUncachedBiome(e.getKey().getX(), e.getKey().getY(), e.getKey().getZ()).is(e.getValue())).count();
        }, work -> new SeedThread(work, "ashfall-seedgen-biomes").start())
                .whenCompleteAsync((same, failure) -> {
                    if (failure != null) {
                        LOGGER.warn("SeedGen could not compare the biomes", failure);
                        return;
                    }
                    LOGGER.info("SeedGen has the same biome as the server at {} of {} places", same, real.size());
                    if (same * 2 < real.size()) {
                        say(player, "SeedGen: the far land will probably not fit, only " + same + " of " + real.size() + " places around you have the biome this seed "
                                + "gives here. Is the seed right, and does the server have the same mods?");
                    }
                }, Minecraft.getInstance());
    }

    /** Compares the square of chunks the player stands in with what SeedGen builds for it. */
    private int verify(CommandSourceStack source) {
        ServerLevel server = serverLevel();
        LocalPlayer player = Minecraft.getInstance().player;
        if (server == null || player == null) {
            return tell(source, "SeedGen: " + describe());
        }
        ClientLevel client = Minecraft.getInstance().level;
        int tileX = Math.floorDiv(player.chunkPosition().x(), SeedTile.SIZE);
        int tileZ = Math.floorDiv(player.chunkPosition().z(), SeedTile.SIZE);
        ProtoChunk[] seed = new ProtoChunk[SeedTile.SIZE * SeedTile.SIZE];
        Thread worker = new SeedThread(() -> {
            try {
                int[] next = {0};
                SeedTile.build(server, null, tileX, tileZ, () -> Minecraft.getInstance().level != client, (chunk, light) -> seed[next[0]++] = chunk);
                Minecraft.getInstance().execute(() -> compare(client, player, seed));
            } catch (Throwable t) {
                LOGGER.error("SeedGen verify failed", t);
                Minecraft.getInstance().execute(() -> say(player, "SeedGen verify failed, see the log: " + t));
            }
        }, "ashfall-seedgen-verify");
        worker.start();
        return tell(source, "SeedGen builds the chunks around you once more to compare them...");
    }

    private static void compare(ClientLevel level, LocalPlayer player, ProtoChunk[] seed) {
        int chunks = 0;
        int sameHeight = 0;
        int sameTop = 0;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (ProtoChunk built : seed) {
            if (built == null || !(level.getChunk(built.getPos().x(), built.getPos().z(), ChunkStatus.FULL, false) instanceof LevelChunk real)) {
                continue;
            }
            chunks++;
            for (int c = 0; c < 256; c++) {
                int x = built.getPos().getMinBlockX() + (c & 15);
                int z = built.getPos().getMinBlockZ() + (c >> 4);
                int realTop = real.getHeight(Heightmap.Types.WORLD_SURFACE, c & 15, c >> 4);
                int seedTop = built.getHeight(Heightmap.Types.WORLD_SURFACE, c & 15, c >> 4);
                if (realTop == seedTop) {
                    sameHeight++;
                }
                if (real.getBlockState(pos.set(x, realTop, z)).getBlock() == built.getBlockState(pos.set(x, seedTop, z)).getBlock()) {
                    sameTop++;
                }
            }
        }
        double columns = Math.max(1, chunks * 256);
        say(player, String.format(java.util.Locale.ROOT,
                "SeedGen compared %d loaded chunks: height equal in %.1f%%, top block equal in %.1f%% of the columns. "
                        + "Dense forests differ most, because the game's trees depend on the order chunks are visited in.",
                chunks, 100 * sameHeight / columns, 100 * sameTop / columns));
    }

    private static int tell(CommandSourceStack source, String text) {
        source.sendSuccess(() -> Component.literal(text), false);
        return 1;
    }

    private static void say(LocalPlayer player, String text) {
        player.sendSystemMessage(Component.literal(text));
    }
}
