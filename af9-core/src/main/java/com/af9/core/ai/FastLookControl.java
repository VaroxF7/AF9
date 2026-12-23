package com.af9.core.ai;

import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.control.LookControl;

import java.util.Optional;

/** Vanilla's head turning with {@link FastAtan2} for the two angles, worked out in every tick a mob looks at something. */
final class FastLookControl extends LookControl {

    private static final float DEGREES = 180.0F / (float) Math.PI;

    FastLookControl(Mob mob, LookControl before) {
        super(mob);
        if (before != null && before.isLookingAtTarget()) setLookAt(before.getWantedX(), before.getWantedY(), before.getWantedZ());
    }

    @Override
    protected Optional<Float> getXRotD() {
        double x = wantedX - mob.getX(), y = wantedY - mob.getEyeY(), z = wantedZ - mob.getZ();
        double distance = Math.sqrt(x * x + z * z);
        if (Math.abs(y) <= 1.0E-5F && distance <= 1.0E-5F) return Optional.empty();
        return Optional.of(-FastAtan2.atan2(y, distance) * DEGREES);
    }

    @Override
    protected Optional<Float> getYRotD() {
        double x = wantedX - mob.getX(), z = wantedZ - mob.getZ();
        if (Math.abs(z) <= 1.0E-5F && Math.abs(x) <= 1.0E-5F) return Optional.empty();
        return Optional.of(FastAtan2.atan2(z, x) * DEGREES - 90.0F);
    }
}
