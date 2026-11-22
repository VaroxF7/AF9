package me.cortex.voxy.forge.mixin;

import me.cortex.voxy.forge.SodiumIngestBridge;
import me.cortex.voxy.forge.SodiumMeshingTaskAccess;
import me.jellysquid.mods.sodium.client.render.chunk.compile.ChunkBuildContext;
import me.jellysquid.mods.sodium.client.render.chunk.compile.ChunkBuildOutput;
import me.jellysquid.mods.sodium.client.render.chunk.compile.tasks.ChunkBuilderMeshingTask;
import me.jellysquid.mods.sodium.client.util.task.CancellationToken;
import me.jellysquid.mods.sodium.client.world.cloned.ChunkRenderContext;
import net.minecraft.client.multiplayer.ClientLevel;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Feeds Embeddium's already-cloned {@code ClonedChunkSection} into Voxy's ingest queue when a
 * section mesh build completes without cancellation.
 */
@Pseudo
@Mixin(value = ChunkBuilderMeshingTask.class, remap = false)
public abstract class MixinChunkBuilderMeshingTask implements SodiumMeshingTaskAccess {
    @Shadow @Final private ChunkRenderContext renderContext;

    @Unique
    private ClientLevel voxy$level;

    @Unique
    private boolean voxy$rebuild;

    @Override
    public void voxy$setContext(ClientLevel level, boolean isRebuild) {
        this.voxy$level = level;
        this.voxy$rebuild = isRebuild;
    }

    @Inject(
            method = "execute(Lme/jellysquid/mods/sodium/client/render/chunk/compile/ChunkBuildContext;Lme/jellysquid/mods/sodium/client/util/task/CancellationToken;)Lme/jellysquid/mods/sodium/client/render/chunk/compile/ChunkBuildOutput;",
            at = @At("RETURN"),
            remap = false
    )
    private void voxy$onSectionBuilt(ChunkBuildContext buildContext, CancellationToken cancellationToken, CallbackInfoReturnable<ChunkBuildOutput> cir) {
        if (cir.getReturnValue() != null && this.voxy$level != null && this.renderContext != null) {
            SodiumIngestBridge.onSectionBuilt(this.voxy$level, this.renderContext, this.voxy$rebuild);
        }
    }
}
