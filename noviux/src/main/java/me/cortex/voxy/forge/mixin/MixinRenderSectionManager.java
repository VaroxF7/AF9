package me.cortex.voxy.forge.mixin;

import me.cortex.voxy.forge.SodiumIngestBridge;
import me.cortex.voxy.forge.SodiumMeshingTaskAccess;
import me.jellysquid.mods.sodium.client.render.chunk.ChunkUpdateType;
import me.jellysquid.mods.sodium.client.render.chunk.RenderSection;
import me.jellysquid.mods.sodium.client.render.chunk.RenderSectionManager;
import me.jellysquid.mods.sodium.client.render.chunk.compile.tasks.ChunkBuilderMeshingTask;
import net.minecraft.client.multiplayer.ClientLevel;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Hooks Embeddium's {@link RenderSectionManager} rebuild lifecycle so Voxy ingests
 * cloned section snapshots from Embeddium builds and handles sections cleared to air.
 */
@Pseudo
@Mixin(value = RenderSectionManager.class, remap = false)
public abstract class MixinRenderSectionManager {
    @Shadow @Final private ClientLevel world;

    @Inject(
            method = "scheduleRebuild",
            at = @At(value = "INVOKE", target = "Lme/jellysquid/mods/sodium/client/world/cloned/ClonedChunkSectionCache;invalidate(III)V"),
            remap = false
    )
    private void voxy$onScheduleRebuild(int x, int y, int z, boolean important, CallbackInfo ci) {
        SodiumIngestBridge.onScheduleRebuild(x, y, z);
    }

    @Redirect(
            method = "submitRebuildTasks",
            at = @At(
                    value = "INVOKE",
                    target = "Lme/jellysquid/mods/sodium/client/render/chunk/RenderSectionManager;createRebuildTask(Lme/jellysquid/mods/sodium/client/render/chunk/RenderSection;I)Lme/jellysquid/mods/sodium/client/render/chunk/compile/tasks/ChunkBuilderMeshingTask;"
            ),
            remap = false
    )
    private ChunkBuilderMeshingTask voxy$captureRebuildContext(RenderSectionManager self, RenderSection section, int frame) {
        ChunkUpdateType pending = section.getPendingUpdate();
        boolean isRebuild = pending != null && pending != ChunkUpdateType.INITIAL_BUILD;
        ChunkBuilderMeshingTask task = self.createRebuildTask(section, frame);
        if (task != null) {
            ((SodiumMeshingTaskAccess) task).voxy$setContext(this.world, isRebuild);
        } else if (pending != null && !pending.isSort()) {
            SodiumIngestBridge.onSectionCleared(this.world, section.getChunkX(), section.getChunkY(), section.getChunkZ(), isRebuild);
        }
        return task;
    }
}
