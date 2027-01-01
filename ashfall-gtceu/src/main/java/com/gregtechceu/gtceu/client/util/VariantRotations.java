package com.gregtechceu.gtceu.client.util;

import com.gregtechceu.gtceu.data.model.state.Variant;

import org.joml.Matrix3f;
import org.joml.Matrix3fc;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Converts model rotations. GregTech describes the orientation of a machine as a roll around its front (z), then a
 * tilt (x), then a turn (y). Blockstate files apply x first, then y, and z last, so the same angles mean something else
 * there. Every orientation can be expressed both ways.
 */
public final class VariantRotations {

    private static final Map<Variant.Rotation, Variant.Rotation> CACHE = new ConcurrentHashMap<>();

    private VariantRotations() {}

    /** Returns the angles which describe the given orientation in a blockstate file. */
    public static Variant.Rotation toVanilla(int x, int y, int z) {
        return CACHE.computeIfAbsent(new Variant.Rotation(normalize(x), normalize(y), normalize(z)),
                VariantRotations::find);
    }

    private static Variant.Rotation find(Variant.Rotation rotation) {
        if (rotation.z() == 0) return rotation;
        Matrix3f target = new Matrix3f().rotateY(rad(rotation.y())).rotateX(rad(rotation.x())).rotateZ(rad(rotation.z()));
        for (int z = 0; z < 360; z += 90) {
            for (int y = 0; y < 360; y += 90) {
                for (int x = 0; x < 360; x += 90) {
                    Matrix3fc candidate = new Matrix3f().rotateZ(rad(z)).rotateY(rad(y)).rotateX(rad(x));
                    if (candidate.equals(target, 0.01F)) return new Variant.Rotation(x, y, z);
                }
            }
        }
        throw new IllegalArgumentException("Not a multiple of 90 degrees: " + rotation);
    }

    // blockstate angles turn clockwise when looking along the axis
    private static float rad(int degrees) {
        return (float) Math.toRadians(-degrees);
    }

    private static int normalize(int angle) {
        return Math.floorMod(angle, 360);
    }
}
