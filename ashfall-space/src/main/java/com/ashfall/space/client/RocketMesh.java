package com.ashfall.space.client;

import java.io.IOException;
import java.io.Reader;
import java.io.UncheckedIOException;

import com.google.gson.JsonArray;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;

/** A model made of free quads, written by tools/textures/space/rocket.py. Eight numbers a corner: position, texture, normal. */
public record RocketMesh(float[] corners) {
    private static final int STRIDE = 8;

    public static RocketMesh load(ResourceManager resources, Identifier file) {
        try (Reader reader = resources.openAsReader(file)) {
            JsonArray quads = JsonParser.parseReader(reader).getAsJsonObject().getAsJsonArray("quads");
            float[] out = new float[quads.size() * 4 * STRIDE];
            int n = 0;
            for (var quad : quads) {
                for (var corner : quad.getAsJsonArray()) {
                    for (var number : corner.getAsJsonArray()) {
                        out[n++] = number.getAsFloat();
                    }
                }
            }
            return new RocketMesh(out);
        } catch (IOException e) {
            throw new UncheckedIOException("Rocket model " + file, e);
        }
    }

    public void draw(PoseStack.Pose pose, VertexConsumer buffer, int light, int overlay) {
        float[] c = this.corners;
        for (int i = 0; i < c.length; i += STRIDE) {
            buffer.addVertex(pose, c[i], c[i + 1], c[i + 2]).setColor(-1).setUv(c[i + 3], c[i + 4]).setOverlay(overlay).setLight(light).setNormal(pose, c[i + 5], c[i + 6], c[i + 7]);
        }
    }
}
