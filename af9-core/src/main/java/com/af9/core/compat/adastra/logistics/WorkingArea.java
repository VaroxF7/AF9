package com.af9.core.compat.adastra.logistics;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;

/** A block that works on what is inside a box round it and can show that box. */
public interface WorkingArea {

    boolean isWorkingAreaVisible();

    void setWorkingAreaVisible(boolean visible);

    /** The box in world coordinates. */
    AABB getWorkingArea();

    /** The box as if the block stood at {@code pos} (the renderer draws it relative to the block). */
    AABB getWorkingArea(BlockPos pos);

    /** The box of a range: that far to every side and half of it up (Giselle's {@code IRangedWorkingAreaBlockEntity}). */
    static AABB boxOf(BlockPos pos, double range) {
        double half = range / 2.0D;
        return new AABB(pos).inflate(range, half, range).move(0.0D, half, 0.0D);
    }
}
