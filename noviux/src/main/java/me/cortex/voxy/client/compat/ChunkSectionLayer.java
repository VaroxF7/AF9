package me.cortex.voxy.client.compat;

/** 1.20.1 has no ChunkSectionLayer enum; Voxy only needs this classification. */
public enum ChunkSectionLayer {
    SOLID, CUTOUT, TRANSLUCENT
}
