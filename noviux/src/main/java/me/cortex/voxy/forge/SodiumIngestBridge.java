package me.cortex.voxy.forge;

import me.cortex.voxy.client.config.VoxyConfig;
import me.cortex.voxy.common.world.service.VoxelIngestService;
import me.cortex.voxy.commonImpl.VoxyCommon;
import me.cortex.voxy.commonImpl.WorldIdentifier;
import me.jellysquid.mods.sodium.client.world.cloned.ChunkRenderContext;
import me.jellysquid.mods.sodium.client.world.cloned.ClonedChunkSection;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.Holder;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.PalettedContainerRO;

/**
 * Integrates Embeddium's {@code RenderSectionManager} and {@code ChunkBuilderMeshingTask}
 * directly with {@link VoxelIngestService} using Embeddium's already-cloned {@link ClonedChunkSection}s.
 */
public final class SodiumIngestBridge {
    /** Center of Embeddium's 3x3x3 WorldSlice neighborhood: getLocalSectionIndex(1, 1, 1) = (1*3*3)+(1*3)+1 = 13. */
    private static final int CENTER_SECTION_INDEX = 13;

    private SodiumIngestBridge() {}

    public static boolean isSectionBuiltByEmbeddium(SectionPos pos) {
        if (pos == null) {
            return false;
        }
        var renderer = me.jellysquid.mods.sodium.client.render.SodiumWorldRenderer.instanceNullable();
        return renderer != null && renderer.isSectionReady(pos.x(), pos.y(), pos.z());
    }

    public static void onScheduleRebuild(int sx, int sy, int sz) {
        if (!VoxyConfig.CONFIG.ingestEnabled || VoxyCommon.getInstance() == null) {
            return;
        }
        ChunkIngestTracker.onScheduleRebuild(sx, sy, sz);
    }

    public static void onSectionBuilt(ClientLevel level, ChunkRenderContext renderContext, boolean isRebuild) {
        if (level == null || renderContext == null || !VoxyConfig.CONFIG.ingestEnabled) {
            return;
        }
        var instance = VoxyCommon.getInstance();
        if (instance == null || !instance.isRunning()) {
            return;
        }
        SectionPos origin = renderContext.getOrigin();
        if (origin == null) {
            return;
        }
        if (!ChunkIngestTracker.claimEmbeddiumSection(origin.x(), origin.y(), origin.z(), isRebuild)) {
            return;
        }

        ClonedChunkSection center = findCenterSection(renderContext, origin);
        if (center == null) {
            return;
        }

        WorldIdentifier worldId = WorldIdentifier.of(level);
        VoxelIngestService.tryIngestClonedSection(
                worldId,
                origin.x(),
                origin.y(),
                origin.z(),
                center.getBlockData(),
                center.getBiomeData(),
                center.getLightArray(LightLayer.BLOCK),
                center.getLightArray(LightLayer.SKY)
        );
    }

    public static void onSectionCleared(Level level, int sx, int sy, int sz, boolean isRebuild) {
        if (level == null || !VoxyConfig.CONFIG.ingestEnabled) {
            return;
        }
        var instance = VoxyCommon.getInstance();
        if (instance == null || !instance.isRunning()) {
            return;
        }
        if (!ChunkIngestTracker.claimClearedSection(sx, sy, sz, isRebuild)) {
            return;
        }

        SectionPos pos = SectionPos.of(sx, sy, sz);
        var lightEngine = level.getLightEngine();
        DataLayer bl = lightEngine.getLayerListener(LightLayer.BLOCK).getDataLayerData(pos);
        DataLayer sl = lightEngine.getLayerListener(LightLayer.SKY).getDataLayerData(pos);

        PalettedContainerRO<Holder<Biome>> biomeSnap = null;
        LevelChunk chunk = level.getChunkSource().getChunkNow(sx, sz);
        if (chunk != null) {
            int idx = chunk.getSectionIndexFromSectionY(sy);
            if (idx >= 0 && idx < chunk.getSections().length) {
                var sec = chunk.getSection(idx);
                if (sec != null) {
                    var b = sec.getBiomes();
                    biomeSnap = (b instanceof PalettedContainer<Holder<Biome>> pc) ? pc.copy() : b.recreate();
                }
            }
        }

        VoxelIngestService.tryIngestClonedSection(
                WorldIdentifier.of(level),
                sx,
                sy,
                sz,
                null,
                biomeSnap,
                bl,
                sl
        );
    }

    private static ClonedChunkSection findCenterSection(ChunkRenderContext ctx, SectionPos origin) {
        ClonedChunkSection[] sections = ctx.getSections();
        if (sections == null || sections.length == 0) {
            return null;
        }
        if (CENTER_SECTION_INDEX >= 0 && CENTER_SECTION_INDEX < sections.length) {
            ClonedChunkSection candidate = sections[CENTER_SECTION_INDEX];
            if (candidate != null && origin.equals(candidate.getPosition())) {
                return candidate;
            }
        }
        for (ClonedChunkSection s : sections) {
            if (s != null && origin.equals(s.getPosition())) {
                return s;
            }
        }
        return null;
    }
}
