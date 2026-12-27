package com.tvatech.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

/** One corner of a shape that lights itself. The only part of the big effects that depends on the game version. */
final class Ink {

    private Ink() {}

    static void vertex(VertexConsumer buffer, PoseStack.Pose pose, float x, float y, float z,
                       float u, float v, int argb) {
        buffer.vertex(pose.pose(), x, y, z)
                .color((argb >> 16) & 0xFF, (argb >> 8) & 0xFF, argb & 0xFF, argb >>> 24)
                .uv(u, v)
                .overlayCoords(0, 10)
                .uv2(240, 240)
                .normal(0.0F, 1.0F, 0.0F)
                .endVertex();
    }
}
