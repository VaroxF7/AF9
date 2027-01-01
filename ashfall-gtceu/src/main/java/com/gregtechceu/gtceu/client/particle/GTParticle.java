package com.gregtechceu.gtceu.client.particle;

import com.gregtechceu.gtceu.client.renderer.buffer.MultiBufferSource;
import com.mojang.blaze3d.vertex.PoseStack;
import lombok.Getter;

/**
 * A custom particle implementation with framework for more advanced rendering capabilities.
 */
public abstract class GTParticle {

    public double posX;
    public double posY;
    public double posZ;

    /**
     * render range. If the distance between particle and render view entity exceeds this value, the particle
     * will not be rendered. If render range is negative value or {@code NaN}, then the check is disabled and
     * the
     * particle will be rendered regardless of the distance.
     */
    @Getter
    private double renderRange = -1;
    /**
     * squared render range, or negative value if render distance check is disabled.
     */
    @Getter
    private double squaredRenderRange = -1;

    @Getter
    private boolean expired;

    protected GTParticle(double posX, double posY, double posZ) {
        this.posX = posX;
        this.posY = posY;
        this.posZ = posZ;
    }

    public boolean shouldRender(EffectRenderContext context) {
        if (squaredRenderRange < 0) return true;
        return context.cameraPos().distanceToSqr(posX, posY, posZ) <= squaredRenderRange;
    }

    public final boolean isAlive() {
        return !expired;
    }

    public final void setExpired() {
        if (this.expired) return;
        this.expired = true;
        onExpired();
    }

    /**
     * Sets the render range. If the distance between particle and render view entity exceeds this value, the particle
     * will not be rendered. If render range is negative value or {@code NaN}, then the check is disabled and the
     * particle will be rendered regardless of the distance.
     *
     * @param renderRange Render range
     */
    public final void setRenderRange(double renderRange) {
        this.renderRange = renderRange;
        if (renderRange >= 0) this.squaredRenderRange = renderRange * renderRange;
        else this.squaredRenderRange = -1;
    }

    /**
     * Update the particle. This method is called each tick.
     */
    public void onUpdate() {}

    /**
     * Called once on expiration.
     */
    protected void onExpired() {}

    /**
     * Draws the particle. The pose stack is at the origin of the world.
     *
     * @param poseStack pose stack
     * @param buffers   hands out the buffers to draw into
     * @param context   render context
     */
    public void renderParticle(PoseStack poseStack, MultiBufferSource buffers, EffectRenderContext context) {}
}
