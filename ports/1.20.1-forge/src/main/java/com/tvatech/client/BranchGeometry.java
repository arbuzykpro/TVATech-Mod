package com.tvatech.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

/**
 * A nexus event: a glowing trunk of time that climbs out of the ground, forks
 * again and again, and gets redder the closer it comes to the red line.
 */
public final class BranchGeometry {

    private BranchGeometry() {}

    /** How high the trunk stands when it is fully grown, in blocks. */
    static final float HEIGHT = 74.0F;
    private static final int STEPS = 26;
    private static final int FORKS = 9;
    private static final int FORK_STEPS = 12;

    /** Where the trunk is at a height between 0 and 1. */
    private static float sway(float up, float age, int axis) {
        float phase = axis * 2.1F;
        return up * 7.0F * LoomGeometry.sin(up * 5.0F + phase + age * 0.012F)
                + up * 1.4F * LoomGeometry.sin(up * 17.0F + phase + age * 0.05F);
    }

    /** Plain white texture. {@code cam} is the viewer, seen from the entity. */
    public static void draw(VertexConsumer buffer, PoseStack.Pose pose, float age, float growth, float mended,
                            float camX, float camZ) {
        float grown = (0.12F + 0.88F * growth) * LoomGeometry.clamp(age / 40.0F) * (1.0F - 0.75F * mended);
        float pulse = 0.8F + 0.2F * LoomGeometry.sin(age * (0.12F + growth * 0.3F));
        // Amber like the Sacred Timeline at first, alarm red at the end, and calm again once mended.
        int hot = LoomGeometry.mix(LoomGeometry.mix(0xFFFFC870, 0xFFFF3A20, growth), 0xFFFFF0C8, mended);
        int core = LoomGeometry.shade(hot, pulse);
        int glow = core & 0xFFFFFF | 0x38000000;
        float tall = HEIGHT * grown;
        for (int layer = 0; layer < 2; layer++) {
            float wide = layer == 0 ? 1.5F : 0.36F;
            int color = layer == 0 ? glow : core;
            for (int i = 0; i < STEPS; i++) {
                float a = i / (float) STEPS;
                float b = (i + 1.0F) / STEPS;
                ribbon(buffer, pose, sway(a, age, 0) * grown, a * tall, sway(a, age, 1) * grown,
                        sway(b, age, 0) * grown, b * tall, sway(b, age, 1) * grown,
                        wide * (1.0F - a * 0.75F), wide * (1.0F - b * 0.75F), camX, camZ, color);
            }
            for (int fork = 0; fork < FORKS; fork++) {
                float from = 0.18F + 0.09F * fork;
                // Forks sprout one after another.
                float out = LoomGeometry.clamp((growth * (FORKS + 2.0F) - fork) / 2.0F) * (1.0F - mended);
                if (out <= 0.0F) {
                    continue;
                }
                float angle = fork * 2.4F + 0.3F * LoomGeometry.sin(age * 0.01F + fork);
                float reach = (9.0F + 8.0F * LoomGeometry.hash(fork, 3)) * out;
                float rootX = sway(from, age, 0) * grown;
                float rootZ = sway(from, age, 1) * grown;
                float px = rootX;
                float py = from * tall;
                float pz = rootZ;
                for (int i = 1; i <= FORK_STEPS; i++) {
                    float t = i / (float) FORK_STEPS;
                    float curl = angle + t * 1.1F + 0.2F * LoomGeometry.sin(age * 0.03F + t * 6.0F + fork);
                    float nx = rootX + LoomGeometry.cos(curl) * reach * t;
                    float ny = from * tall + reach * (0.35F * t + 0.75F * t * t);
                    float nz = rootZ + LoomGeometry.sin(curl) * reach * t;
                    ribbon(buffer, pose, px, py, pz, nx, ny, nz, wide * 0.6F * (1.05F - t + 1.0F / FORK_STEPS),
                            wide * 0.6F * (1.05F - t), camX, camZ, color);
                    px = nx;
                    py = ny;
                    pz = nz;
                }
            }
        }
        rings(buffer, pose, age, growth, core);
    }

    /** Waves running out over the ground from where it broke through. */
    private static void rings(VertexConsumer buffer, PoseStack.Pose pose, float age, float growth, int core) {
        for (int k = 0; k < 3; k++) {
            float t = (age * 0.02F + k / 3.0F) % 1.0F;
            float r = 0.6F + t * (3.0F + growth * 5.0F);
            int color = core & 0xFFFFFF | (int) (150.0F * (1.0F - t)) << 24;
            int parts = 28;
            for (int i = 0; i < parts; i++) {
                float a = i * 6.2831855F / parts;
                float b = (i + 1) * 6.2831855F / parts;
                float in = r - 0.14F;
                Ink.vertex(buffer, pose, LoomGeometry.cos(a) * in, 0.12F, LoomGeometry.sin(a) * in, 0.5F, 0.5F, color);
                Ink.vertex(buffer, pose, LoomGeometry.cos(b) * in, 0.12F, LoomGeometry.sin(b) * in, 0.5F, 0.5F, color);
                Ink.vertex(buffer, pose, LoomGeometry.cos(b) * r, 0.12F, LoomGeometry.sin(b) * r, 0.5F, 0.5F, color);
                Ink.vertex(buffer, pose, LoomGeometry.cos(a) * r, 0.12F, LoomGeometry.sin(a) * r, 0.5F, 0.5F, color);
            }
        }
    }

    /** A strip between two points that keeps its flat side towards the viewer. */
    private static void ribbon(VertexConsumer buffer, PoseStack.Pose pose, float x1, float y1, float z1,
                               float x2, float y2, float z2, float w1, float w2, float camX, float camZ, int color) {
        float ex = camX - x1;
        float ez = camZ - z1;
        float flat = Math.max(1.0e-3F, (float) Math.sqrt(ex * ex + ez * ez));
        float rx = -ez / flat;
        float rz = ex / flat;
        // Strips that run sideways need some height as well, or they vanish edge-on.
        float dx = x2 - x1;
        float dy = y2 - y1;
        float dz = z2 - z1;
        float length = Math.max(1.0e-3F, (float) Math.sqrt(dx * dx + dy * dy + dz * dz));
        float side = (dx * rx + dz * rz) / length;
        float up = -side;
        float across = dy / length;
        rx *= across;
        rz *= across;
        Ink.vertex(buffer, pose, x1 - rx * w1, y1 - up * w1, z1 - rz * w1, 0.5F, 0.5F, color);
        Ink.vertex(buffer, pose, x1 + rx * w1, y1 + up * w1, z1 + rz * w1, 0.5F, 0.5F, color);
        Ink.vertex(buffer, pose, x2 + rx * w2, y2 + up * w2, z2 + rz * w2, 0.5F, 0.5F, color);
        Ink.vertex(buffer, pose, x2 - rx * w2, y2 - up * w2, z2 - rz * w2, 0.5F, 0.5F, color);
    }
}
