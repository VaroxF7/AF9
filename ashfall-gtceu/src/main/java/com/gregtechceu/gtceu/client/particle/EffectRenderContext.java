package com.gregtechceu.gtceu.client.particle;

import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.world.phys.Vec3;

/**
 * What an effect that is drawn in the world needs to know about the camera.
 */
public record EffectRenderContext(Vec3 cameraPos, Frustum frustum, float partialTicks) {}
