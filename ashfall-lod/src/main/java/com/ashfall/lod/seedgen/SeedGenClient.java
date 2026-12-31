package com.ashfall.lod.seedgen;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

import com.ashfall.lod.api.LodConfig;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Starts SeedGen when a world is joined, keeps it around the player and offers {@code /seedgen}. Client only.
 *
 * <p>SeedGen needs the world's generator, which the client only has for its own worlds. On somebody else's server it
 * does nothing and says so when asked.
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
        retired.clear();
        last = null;
        stoppedByPlayer = false;
        rebuild = false;
        pregen = null;
    }

    private synchronized void tick() {
        LocalPlayer player = Minecraft.getInstance().player;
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
            generator = new SeedGenerator(level, target, rebuild, last);
            generatorTarget = target;
            LOGGER.info("SeedGen started in {}: radius {} chunks, {} threads", level.dimension().identifier(),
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

    /** The server side of the dimension the player is in, or null on somebody else's server. */
    private static ServerLevel serverLevel() {
        Minecraft minecraft = Minecraft.getInstance();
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
                .then(Commands.literal("verify").executes(c -> verify(c.getSource()))));
    }

    private synchronized int status(CommandSourceStack source) {
        return tell(source, "SeedGen: " + describe());
    }

    private String describe() {
        if (serverLevel() == null) {
            return "only works in your own worlds so far, not on servers";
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
