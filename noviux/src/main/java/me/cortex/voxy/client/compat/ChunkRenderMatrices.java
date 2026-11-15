package me.cortex.voxy.client.compat;

import org.joml.Matrix4f;

/** Replacement for Sodium's ChunkRenderMatrices. */
public record ChunkRenderMatrices(Matrix4f projection, Matrix4f modelView) {}
