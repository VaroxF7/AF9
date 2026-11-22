package me.cortex.voxy.forge.mixin;

import me.cortex.voxy.client.config.VoxyConfig;
import me.cortex.voxy.common.world.service.VoxelIngestService;
import me.cortex.voxy.commonImpl.VoxyCommon;
import me.cortex.voxy.commonImpl.WorldIdentifier;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkStatus;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Live block-edit ingest (port of Voxy's MixinClientLevel.setBlocksDirty hook): when a block next to a section border is removed, the section is
 * ingested again so the LOD of the neighbouring sections follows the edit. Vanilla target, so the SRG name is listed next to the mapped one
 * (this build has no mixin refmap). Client only, reads the client level, never touches a server.
 */
@Mixin(value = ClientLevel.class, remap = false)
public abstract class MixinClientLevel {
    @Inject(method = {"setBlocksDirty", "m_6550_"}, at = @At("TAIL"), remap = false)
    private void voxy$injectIngestOnStateChange(BlockPos pos, BlockState old, BlockState updated, CallbackInfo ci) {
        if (old == updated) return;
        if (!updated.isAir()) return;//only removals, like upstream
        if (VoxyCommon.getInstance() == null) return;
        if (!VoxyConfig.CONFIG.ingestEnabled) return;

        var self = (Level) (Object) this;
        var wi = WorldIdentifier.of(self);
        if (wi == null) return;

        int x = pos.getX() & 15;
        int y = pos.getY() & 15;
        int z = pos.getZ() & 15;
        if (x == 0 || x == 15 || y == 0 || y == 15 || z == 0 || z == 15) {//only when the change is on the border of the section
            var csp = SectionPos.of(pos);
            if (net.minecraftforge.fml.ModList.get().isLoaded("embeddium")
                    && me.cortex.voxy.forge.SodiumIngestBridge.isSectionBuiltByEmbeddium(csp)) {
                return;
            }
            var chunk = self.getChunk(pos.getX() >> 4, pos.getZ() >> 4, ChunkStatus.FULL, false);
            if (chunk != null) {
                int idx = chunk.getSectionIndexFromSectionY(csp.y());
                if (idx < 0 || idx >= chunk.getSections().length) return;
                var section = chunk.getSection(idx);
                var lp = self.getLightEngine();
                var blp = lp.getLayerListener(LightLayer.BLOCK).getDataLayerData(csp);
                var slp = lp.getLayerListener(LightLayer.SKY).getDataLayerData(csp);
                VoxelIngestService.rawIngest(wi, section, csp.x(), csp.y(), csp.z(), blp, slp);
            }
        }
    }
}
