package com.tvatech.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

/** One corner of a shape that lights itself. The only part of the big effects that depends on the game version. */
final class Ink {

    private Ink() {}

    static void vertex(VertexConsumer buffer, PoseStack.Pose pose, float x, float y, float z,
                       float u, float v, int argb) {
        buffer.addVertex(pose, x, y, z)
                .setColor((argb >> 16) & 0xFF, (argb >> 8) & 0xFF, argb & 0xFF, argb >>> 24)
                .setUv(u, v)
                .setUv1(0, 10)
                .setUv2(240, 240)
                .setNormal(0.0F, 1.0F, 0.0F);
    }
}
