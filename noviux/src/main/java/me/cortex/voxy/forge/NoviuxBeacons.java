package me.cortex.voxy.forge;

import com.mojang.blaze3d.vertex.PoseStack;
import me.cortex.voxy.client.config.VoxyConfig;
import me.cortex.voxy.common.Logger;
import me.cortex.voxy.commonImpl.VoxyCommon;
import me.cortex.voxy.commonImpl.WorldIdentifier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BeaconRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BeaconBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

import java.io.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Noviux beacon beams: beams of beacons that are out of vanilla range, drawn out to the LOD distance (like Distant Horizons draws its beacon beams).
 *
 * Event driven, nothing is scanned: the vanilla beacon renderer is replaced by a thin subclass that, whenever the game renders a beacon it has loaded
 * (the player is near it and the chunk came from the server or the save), remembers the beacon position and its beam sections (colours from tinted glass).
 * An activated beacon is therefore picked up the moment the player sees it light up, a deactivated or broken one is dropped the same way. The remembered
 * beacons are stored per world (client side file next to the LOD store) so they are still there next session.
 * Beacons whose block entity is loaded are left to vanilla (it draws them out to 256 blocks); everything else gets its beam from here.
 * Purely cosmetic and client only: reads what the client already has, never touches or ticks the server.
 */
public final class NoviuxBeacons {
    private NoviuxBeacons() {}

    /** a remembered beacon: position and beam sections (height, rgb) */
    private record Beacon(long pos, int[] heights, float[][] colors) {}

    private static final ConcurrentHashMap<Long, Beacon> BEACONS = new ConcurrentHashMap<>();
    private static ClientLevel level;
    private static Path file;
    private static volatile boolean dirty;
    private static long lastSaveMs;

    // ---- registration ----

    static void init(net.minecraftforge.eventbus.api.IEventBus modBus) {
        modBus.addListener(NoviuxBeacons::registerRenderer);
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(NoviuxBeacons.class);
    }

    private static void registerRenderer(EntityRenderersEvent.RegisterRenderers e) {
        e.registerBlockEntityRenderer(BlockEntityType.BEACON, Renderer::new);
    }

    /** the vanilla beacon renderer plus a hook that remembers what it draws */
    public static final class Renderer extends BeaconRenderer {
        public Renderer(BlockEntityRendererProvider.Context ctx) { super(ctx); }

        @Override
        public void render(BeaconBlockEntity be, float partial, PoseStack pose, MultiBufferSource buf, int light, int overlay) {
            super.render(be, partial, pose, buf, light, overlay);
            try {
                remember(be);
            } catch (Throwable t) {
                Logger.error("noviux beacon record failed", t);
            }
        }
    }

    private static void remember(BeaconBlockEntity be) {
        var lvl = be.getLevel();
        if (!(lvl instanceof ClientLevel cl)) return;
        switchLevel(cl);
        long key = be.getBlockPos().asLong();
        var sections = be.getBeamSections();
        if (sections.isEmpty()) {
            if (BEACONS.remove(key) != null) dirty = true;
            return;
        }
        int n = sections.size();
        int[] h = new int[n];
        float[][] c = new float[n][];
        for (int i = 0; i < n; i++) {
            h[i] = sections.get(i).getHeight();
            c[i] = sections.get(i).getColor().clone();
        }
        var old = BEACONS.get(key);
        if (old != null && java.util.Arrays.equals(old.heights, h) && java.util.Arrays.deepEquals(old.colors, c)) return;
        BEACONS.put(key, new Beacon(key, h, c));
        dirty = true;
    }

    // ---- per world storage ----

    private static void switchLevel(ClientLevel cl) {
        if (cl == level) return;
        save(true);
        level = cl;
        BEACONS.clear();
        dirty = false;
        file = null;
        try {
            var inst = VoxyCommon.getInstance();
            var wi = WorldIdentifier.of(cl);
            if (inst instanceof me.cortex.voxy.client.VoxyClientInstance ci && wi != null) {
                file = ci.getStorageBasePath().resolve(wi.getWorldId()).resolve("noviux-beacons.bin");
                load();
            }
        } catch (Throwable t) {
            Logger.error("noviux beacon store open failed", t);
        }
    }

    private static void load() {
        if (file == null || !Files.exists(file)) return;
        try (var in = new DataInputStream(new BufferedInputStream(Files.newInputStream(file)))) {
            if (in.readInt() != 1) return;
            int count = in.readInt();
            for (int i = 0; i < count; i++) {
                long pos = in.readLong();
                int n = in.readInt();
                if (n < 1 || n > 64) return;
                int[] h = new int[n];
                float[][] c = new float[n][3];
                for (int s = 0; s < n; s++) {
                    h[s] = in.readInt();
                    c[s][0] = in.readFloat(); c[s][1] = in.readFloat(); c[s][2] = in.readFloat();
                }
                BEACONS.put(pos, new Beacon(pos, h, c));
            }
        } catch (Throwable t) {
            Logger.error("noviux beacon store read failed", t);
        }
    }

    private static void save(boolean force) {
        if (!dirty || file == null) return;
        long now = System.currentTimeMillis();
        if (!force && now - lastSaveMs < 10_000) return;
        lastSaveMs = now;
        dirty = false;
        List<Beacon> snap = new ArrayList<>(BEACONS.values());
        try {
            Files.createDirectories(file.getParent());
            Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
            try (var out = new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(tmp)))) {
                out.writeInt(1);
                out.writeInt(snap.size());
                for (var b : snap) {
                    out.writeLong(b.pos);
                    out.writeInt(b.heights.length);
                    for (int s = 0; s < b.heights.length; s++) {
                        out.writeInt(b.heights[s]);
                        out.writeFloat(b.colors[s][0]); out.writeFloat(b.colors[s][1]); out.writeFloat(b.colors[s][2]);
                    }
                }
            }
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
        } catch (Throwable t) {
            Logger.error("noviux beacon store write failed", t);
        }
    }

    @SubscribeEvent
    public static void onLogout(net.minecraftforge.client.event.ClientPlayerNetworkEvent.LoggingOut e) {
        save(true);
        level = null;
        BEACONS.clear();
        file = null;
        dirty = false;
    }

    // ---- drawing the beams of beacons that vanilla does not draw ----

    @SubscribeEvent
    public static void onRender(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES) return;
        if (!VoxyConfig.CONFIG.beaconBeams || BEACONS.isEmpty()) return;
        var mc = Minecraft.getInstance();
        var cl = mc.level;
        if (cl == null) return;
        switchLevel(cl);//loads the remembered beacons of this world the first frame, no need to see a beacon first
        if (BEACONS.isEmpty()) return;
        if (me.cortex.voxy.client.core.util.IrisUtil.irisShadowActive()) return;
        try {
            draw(event, mc, cl);
        } catch (Throwable t) {
            Logger.error("noviux beacon draw failed", t);
        }
        save(false);
    }

    private static void draw(RenderLevelStageEvent event, Minecraft mc, ClientLevel cl) {
        var cam = event.getCamera().getPosition();
        float limit = NoviuxClouds.cloudLimitBlocks();
        var pose = event.getPoseStack();
        var bufs = mc.renderBuffers().bufferSource();
        long time = cl.getGameTime();
        float partial = event.getPartialTick();
        boolean drew = false;
        //the vanilla projection ends its far plane at about 4 render distances, which would cut the beams at long LOD distances: draw with the same
        //projection but a far plane out to the LOD edge. Depth stays consistent with the vanilla depth buffer (both are about 1 - near/distance).
        var oldProj = new org.joml.Matrix4f(com.mojang.blaze3d.systems.RenderSystem.getProjectionMatrix());
        var oldSort = com.mojang.blaze3d.systems.RenderSystem.getVertexSorting();
        var m = event.getProjectionMatrix();
        if (Math.abs(m.m00()) > 1e-6f && Math.abs(m.m11()) > 1e-6f) {
            var ext = new org.joml.Matrix4f().setPerspective(2.0f * (float) Math.atan(1.0 / m.m11()), m.m11() / m.m00(), 0.05f, limit + 2048f);
            com.mojang.blaze3d.systems.RenderSystem.setProjectionMatrix(ext, com.mojang.blaze3d.vertex.VertexSorting.DISTANCE_TO_ORIGIN);
        }
        try {
        var it = BEACONS.values().iterator();
        while (it.hasNext()) {
            var b = it.next();
            var pos = BlockPos.of(b.pos);
            if (cl.hasChunkAt(pos)) {
                //loaded chunk: vanilla draws it while its block entity exists; a beacon block that is gone is forgotten
                if (!cl.getBlockState(pos).is(Blocks.BEACON)) { it.remove(); dirty = true; continue; }
            }
            double dx = pos.getX() + 0.5 - cam.x, dz = pos.getZ() + 0.5 - cam.z, dy = pos.getY() - cam.y;
            double dist = Math.sqrt(dx * dx + dz * dz);
            //vanilla draws a loaded beacon out to its own view distance (256 blocks)
            if (dist <= 250.0 && cl.hasChunkAt(pos) && cl.getBlockEntity(pos) != null) continue;
            if (dist > limit) continue;
            //the beam is widened with distance so it stays visible and does not alias (like Distant Horizons)
            float s = (float) Math.max(1.0, Math.min(24.0, Math.sqrt(dx * dx + dy * dy + dz * dz) / 160.0));
            pose.pushPose();
            pose.translate(pos.getX() - cam.x, pos.getY() - cam.y, pos.getZ() - cam.z);
            int y = 0;
            for (int i = 0; i < b.heights.length; i++) {
                boolean last = i == b.heights.length - 1;
                BeaconRenderer.renderBeaconBeam(pose, bufs, BeaconRenderer.BEAM_LOCATION, partial, 1.0f, time, y,
                        last ? 1024 : b.heights[i], b.colors[i], 0.2f * s, 0.25f * s);
                y += b.heights[i];
            }
            pose.popPose();
            drew = true;
        }
        if (drew) {
            bufs.endBatch(RenderType.beaconBeam(BeaconRenderer.BEAM_LOCATION, false));
            bufs.endBatch(RenderType.beaconBeam(BeaconRenderer.BEAM_LOCATION, true));
        }
        } finally {
            com.mojang.blaze3d.systems.RenderSystem.setProjectionMatrix(oldProj, oldSort);
        }
    }
}
