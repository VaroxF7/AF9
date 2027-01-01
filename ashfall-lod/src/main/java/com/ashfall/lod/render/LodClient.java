package com.ashfall.lod.render;

import com.ashfall.lod.api.LodConfig;
import com.ashfall.lod.neoforge.AshfallLodMod;
import com.ashfall.lod.storage.StoragePathResolver;
import com.ashfall.lod.world.LodWorkers;
import com.ashfall.lod.world.LodWorld;
import com.ashfall.lod.world.LodWorldManager;
import com.ashfall.lod.world.SavedChunkImporter;
import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.util.datafix.DataFixers;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.PalettedContainerFactory;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ExtractLevelRenderStateEvent;
import net.neoforged.neoforge.client.event.PrepareRenderBuffersEvent;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.ChunkEvent;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * Connects the LOD to the game: opens the right database, hands over chunks, and draws in the game's own render pass.
 *
 * <p>Everything here runs on the client thread.
 */
public final class LodClient {

    private static final Logger LOGGER = LoggerFactory.getLogger("ashfall_lod/client");
    /** Distance at which the usual overworld haze is complete. Shorter fog is weather, a cave or another dimension. */
    private static final float CLEAR_FOG_END = 1024f;

    private static LodClient instance;

    private final LodConfig config;
    private final LodWorkers workers;
    private final ChunkIntake intake;
    private @Nullable ClientLevel level;
    private @Nullable LodWorld fedWorld;
    private @Nullable LodRenderer renderer;
    private boolean failed;
    /** Set if letting the graphics card choose what is visible went wrong. */
    private boolean noCulling;
    private boolean shaderPack;
    private boolean improvedFog;
    private volatile @Nullable SavedChunkImporter importer;

    private LodClient(LodConfig config) {
        this.config = config;
        this.workers = new LodWorkers(config.getMesherThreads());
        this.intake = new ChunkIntake(workers);
    }

    public static void init(IEventBus modBus, LodConfig config) {
        instance = new LodClient(config);
        modBus.addListener(LodPipelines::register);
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, event -> instance.tick());
        NeoForge.EVENT_BUS.addListener(ChunkEvent.Load.class, event -> instance.chunkLoaded(event));
        NeoForge.EVENT_BUS.addListener(ChunkEvent.Unload.class, event -> instance.chunkUnloaded(event));
        NeoForge.EVENT_BUS.addListener(ExtractLevelRenderStateEvent.class, event -> {
            if (isShowing()) {
                // A chunk that fades in from the fog colour would flash, because its LOD is already there.
                event.getOptionsRenderState().chunkSectionFadeInTime = 0;
            }
        });
        NeoForge.EVENT_BUS.addListener(RegisterClientCommandsEvent.class, event -> instance.registerCommands(event.getDispatcher()));
        NeoForge.EVENT_BUS.addListener(ViewportEvent.RenderFog.class, event -> instance.openFog(event));
        NeoForge.EVENT_BUS.addListener(PrepareRenderBuffersEvent.class, event -> instance.prepare(event));
        NeoForge.EVENT_BUS.addListener(RenderLevelStageEvent.AfterOpaqueBlocks.class, event -> {
            instance.draw(renderer -> renderer.drawOpaque(event.getRenderPass(), instance.improvedFog));
        });
        NeoForge.EVENT_BUS.addListener(RenderLevelStageEvent.AfterOpaqueFeatures.class, event -> {
            if (instance.renderer != null && !instance.renderer.forPack()) {
                instance.draw(renderer -> renderer.drawTranslucent(event.getRenderPass(), instance.improvedFog));
            }
        });
        // Shader packs have a pass of their own for everything one can see through, and it starts after the features.
        NeoForge.EVENT_BUS.addListener(RenderLevelStageEvent.AfterTranslucentFeatures.class, event -> {
            if (instance.renderer != null && instance.renderer.forPack()) {
                instance.draw(renderer -> renderer.drawTranslucent(event.getRenderPass(), false));
            }
        });
    }

    /**
     * @return whether LODs are part of the picture right now. Iris leaves out everything it has no shader for. If the LOD
     *         could not be registered there, the view has to end at the render distance as usual while a pack is active.
     */
    public static boolean isShowing() {
        return instance != null && !instance.failed && (!instance.shaderPack || ShaderPacks.isSupported()) && instance.config.isLodEnabled() && LodWorldManager.active() != null;
    }

    /** @return how far the view must reach so that no LOD is cut off, in blocks; 0 while none are shown */
    public static float farPlane() {
        // The areas at the edge are up to 512 blocks wide and only have to touch the range.
        return isShowing() ? instance.config.getLodRenderDistanceChunks() * 16f + 1024f : 0f;
    }

    /** @return the distance in blocks at which the visible world ends, 0 while no LODs are shown */
    public static float range() {
        return isShowing() ? instance.config.getLodRenderDistanceChunks() * 16f : 0f;
    }

    /** Called when a block or its light changed. */
    public static void chunkChanged(ClientLevel level, int chunkX, int chunkZ) {
        if (instance != null && level == instance.level) {
            instance.intake.chunkChanged(chunkX, chunkZ);
        }
    }

    /** @return one line about the current state, {@code null} while nothing is drawn */
    public static @Nullable String describe() {
        return instance != null && instance.renderer != null ? instance.renderer.describe() : null;
    }

    /** @param done is told how long the graphics card takes for the LOD, about a second later. Not at all while nothing is drawn */
    public static void measure(int frames, Consumer<String> done) {
        if (instance != null && instance.renderer != null) {
            instance.renderer.measure(frames, done);
        }
    }

    public static boolean isSettled() {
        return instance != null && instance.renderer != null && instance.renderer.settled() && instance.intake.isEmpty();
    }

    public static int[] selectedPerLevel() {
        return instance != null && instance.renderer != null ? instance.renderer.selectedPerLevel() : new int[0];
    }

    private void tick() {
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel current = minecraft.level;
        shaderPack = ShaderPacks.isActive();
        if (current != level) {
            changeLevel(minecraft, current);
        }
        LodWorld world = LodWorldManager.active();
        if (current == null || world == null || minecraft.player == null || !config.isLodEnabled()) {
            return;
        }
        if (fedWorld != world) {
            fedWorld = world;
            intake.takeLoaded(current, minecraft.player.chunkPosition().x(), minecraft.player.chunkPosition().z(),
                    minecraft.options.getEffectiveRenderDistance() + 3);
        }
        intake.tick(current, world);
    }

    private void changeLevel(Minecraft minecraft, @Nullable ClientLevel next) {
        closeRenderer();
        intake.clear();
        level = next;
        fedWorld = null;
        failed = false;
        if (next == null) {
            // The save may be deleted or opened again right after this.
            LodWorldManager.closeAndWait(10);
            return;
        }
        String dimension = next.dimension().identifier().toString();
        long memory = Math.min(512L << 20, Runtime.getRuntime().maxMemory() / 8);
        LodWorldManager.open(dimension, next.getMinY(), next.dimensionType().hasSkyLight(), directory(minecraft, dimension),
                config.getStorageWriteBufferMb(), workers, memory);
    }

    private static Path directory(Minecraft minecraft, String dimension) {
        IntegratedServer server = minecraft.getSingleplayerServer();
        if (server != null) {
            return StoragePathResolver.resolveClientWorldDir(server.getWorldPath(LevelResource.ROOT), dimension);
        }
        return StoragePathResolver.resolveMultiplayerCacheDir(minecraft.gameDirectory.toPath(), serverAddress(minecraft), dimension);
    }

    private static String serverAddress(Minecraft minecraft) {
        ServerData data = minecraft.getCurrentServer();
        return data != null ? data.ip : String.valueOf(minecraft.getConnection().getConnection().getRemoteAddress());
    }

    /** Where everything about the server the player is on is stored. */
    public static Path serverDirectory(Minecraft minecraft) {
        return StoragePathResolver.resolveServerDir(minecraft.gameDirectory.toPath(), serverAddress(minecraft));
    }

    private void closeRenderer() {
        if (renderer != null) {
            renderer.close();
            renderer = null;
        }
    }

    private void chunkLoaded(ChunkEvent.Load event) {
        if (event.getLevel() == Minecraft.getInstance().level && event.getChunk() != null) {
            intake.chunkLoaded(event.getChunk().getPos().x(), event.getChunk().getPos().z());
        }
    }

    private void chunkUnloaded(ChunkEvent.Unload event) {
        if (level == null || event.getLevel() != level) {
            return;
        }
        LevelChunk chunk = event.getChunk();
        intake.chunkUnloaded(chunk, level, config.isLodEnabled() ? LodWorldManager.active() : null);
        if (renderer != null) {
            renderer.chunkUnloaded(chunk.getPos().x(), chunk.getPos().z());
        }
    }

    /** Moves the fog that hides the edge of the loaded chunks out to the edge of the LOD. */
    private void openFog(ViewportEvent.RenderFog event) {
        if (!isShowing() || event.getType() != FogType.ATMOSPHERIC) {
            return;
        }
        var fog = event.getFogData();
        float edge = config.getLodRenderDistanceChunks() * 16f;
        fog.renderDistanceStart = edge * 0.9f;
        fog.renderDistanceEnd = edge;
        if (fog.environmentalEnd >= CLEAR_FOG_END / 2) {
            // Clear air: the haze ends with the terrain. Rain keeps its share of it.
            float weather = Math.min(1f, fog.environmentalEnd / CLEAR_FOG_END);
            fog.environmentalStart = Math.max(fog.environmentalStart, edge * 0.35f * weather + Math.min(0, fog.environmentalStart));
            fog.environmentalEnd = Math.max(fog.environmentalEnd, edge * weather);
        }
    }

    private void registerCommands(CommandDispatcher<CommandSourceStack> dispatcher) {
        var draw = Commands.literal("draw");
        for (LodRenderer.Way way : LodRenderer.Way.values()) {
            draw.then(Commands.literal(way.name().toLowerCase(Locale.ROOT)).executes(context -> {
                LodRenderer.way = way;
                context.getSource().sendSystemMessage(Component.literal("LOD: drawn " + way.description + " until the game is closed. The picture stays the same, only the speed changes."));
                return 1;
            }));
        }
        dispatcher.register(Commands.literal("ashfall_lod")
                .then(draw)
                .then(Commands.literal("status").executes(context -> {
                    String state = describe();
                    context.getSource().sendSystemMessage(Component.literal(state != null ? "LOD: " + state
                            : shaderPack && !ShaderPacks.isSupported() ? "This version of Iris cannot draw LODs with a shader pack." : "No LODs are drawn here."));
                    measure(GpuTimer.FRAMES, result -> context.getSource().sendSystemMessage(Component.literal("LOD: " + result)));
                    return 1;
                }))
                .then(Commands.literal("import").executes(context -> {
                    context.getSource().sendSystemMessage(Component.literal(startImport()));
                    return 1;
                }).then(Commands.literal("cancel").executes(context -> {
                    SavedChunkImporter running = importer;
                    if (running != null) {
                        running.cancel();
                    } else {
                        context.getSource().sendSystemMessage(Component.literal("No import is running."));
                    }
                    return 1;
                }))));
    }

    /** Reads the saved chunks of the current dimension, for worlds that were explored before the LOD was installed. */
    private String startImport() {
        SavedChunkImporter running = importer;
        if (running != null) {
            return "Already importing: " + running.progress();
        }
        Minecraft minecraft = Minecraft.getInstance();
        IntegratedServer server = minecraft.getSingleplayerServer();
        LodWorld world = LodWorldManager.active();
        if (server == null || level == null || world == null) {
            return "Only worlds on this computer can be imported.";
        }
        Path regions = DimensionType.getStorageFolder(level.dimension(), server.getWorldPath(LevelResource.ROOT)).resolve("region");
        if (!Files.isDirectory(regions)) {
            return "This dimension has no saved chunks yet.";
        }
        SavedChunkImporter started = new SavedChunkImporter(world, workers, PalettedContainerFactory.create(level.registryAccess()), level,
                DataFixers.getDataFixer(), regions);
        importer = started;
        started.start(result -> {
            importer = null;
            String text = String.format("LOD import %s: %d chunks added, %d already there, %d not finished by the world generator, %d unreadable",
                    result.cancelled() ? "stopped" : "finished", result.taken(), result.known(), result.unfinished(), result.failed());
            LOGGER.info(text);
            minecraft.execute(() -> {
                if (minecraft.player != null) {
                    minecraft.player.sendSystemMessage(Component.literal(text));
                }
            });
        });
        return "Importing the saved chunks of this dimension into the LOD.";
    }

    private void prepare(PrepareRenderBuffersEvent event) {
        LodWorld world = LodWorldManager.active();
        Minecraft minecraft = Minecraft.getInstance();
        if (!isShowing() || world == null || minecraft.level == null || minecraft.level != level) {
            closeRenderer();
            return;
        }
        try {
            ShaderPacks.Look look = ShaderPacks.isActive() ? ShaderPacks.look() : null;
            if (renderer != null && (!renderer.matches(world, minecraft, look) || noCulling && renderer.usesCulling())) {
                closeRenderer();
            }
            if (renderer == null) {
                renderer = new LodRenderer(world, workers, config, minecraft, look, noCulling ? null : vulkan());
                LOGGER.info("Drawing the LOD of {} with the {} renderer{}", world.dimensionId(),
                        com.mojang.blaze3d.systems.RenderSystem.getDevice().getDeviceInfo().backendName(),
                        look != null ? " and the shader pack" : "");
            }
            improvedFog = event.getOptionsRenderState().improvedFog;
            renderer.prepare(event.getLevelRenderer(), event.getLevelRenderState().cameraRenderState, event.getOptionsRenderState(), level,
                    SodiumRange.current());
        } catch (RuntimeException e) {
            giveUp(e);
            closeRenderer();
        }
    }

    private static @Nullable VulkanAccess vulkan() {
        try {
            return VulkanAccess.find();
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            LOGGER.warn("This version of the game has another Vulkan renderer than expected, so more LOD is drawn than necessary", e);
            return null;
        }
    }

    private void draw(Consumer<LodRenderer> how) {
        if (renderer == null || failed) {
            return;
        }
        try {
            how.accept(renderer);
        } catch (RuntimeException e) {
            // The renderer is closed before the next frame, its buffers may still be in use here.
            giveUp(e);
        }
    }

    /** Distant terrain is decoration, it must never take the game down. */
    private void giveUp(RuntimeException reason) {
        if (renderer != null && renderer.usesCulling()) {
            LOGGER.error("The graphics card cannot choose which LOD is visible. From now on more than that is drawn", reason);
            noCulling = true;
            return;
        }
        LOGGER.error("The LOD cannot be drawn and is off until the next world is entered", reason);
        failed = true;
    }
}
