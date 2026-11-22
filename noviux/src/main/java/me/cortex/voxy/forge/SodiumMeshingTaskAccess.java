package me.cortex.voxy.forge;

import net.minecraft.client.multiplayer.ClientLevel;

/** Internal accessor implemented by {@code ChunkBuilderMeshingTask} via mixin. */
public interface SodiumMeshingTaskAccess {
    void voxy$setContext(ClientLevel level, boolean isRebuild);
}
