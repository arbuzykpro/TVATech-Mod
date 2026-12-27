package com.tvatech.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

/**
 * Alioth: a storm cloud with a face, built from puffs of smoke that always
 * turn to the viewer and are drawn from the farthest to the nearest.
 *
 * <p>Local space is x to its left, y up from the ground and f towards what it
 * is hunting.</p>
 */
public final class AliothGeometry {

    private AliothGeometry() {}

    private static final int PUFFS = 210;
    /** Rest position, size, and how light it is, for every puff. */
    private static final float[][] CLOUD = new float[PUFFS][5];

    static {
        for (int i = 0; i < PUFFS; i++) {
            float a = LoomGeometry.hash(i, 1) * 6.2831855F;
            float up = LoomGeometry.hash(i, 2);
            float r = (float) Math.sqrt(LoomGeometry.hash(i, 3));
            float[] c = CLOUD[i];
            if (i < 70) {
                // the head: a skull-shaped lump, leaning forward
                float down = up * 2.0F - 1.0F;
                float wide = (float) Math.sqrt(1.0F - down * down);
                c[0] = LoomGeometry.cos(a) * wide * 3.7F;
                c[1] = 8.6F + down * 3.3F;
                c[2] = LoomGeometry.sin(a) * wide * 3.0F + 1.2F;
                c[3] = 1.7F + LoomGeometry.hash(i, 4) * 0.8F;
                c[4] = 0.5F + 0.5F * up;
            } else if (i < 90) {
                // the lower jaw
                c[0] = LoomGeometry.cos(a) * r * 2.8F;
                c[1] = 3.4F + up * 0.9F;
                c[2] = 1.6F + LoomGeometry.sin(a) * r * 2.4F;
                c[3] = 1.3F + LoomGeometry.hash(i, 4) * 0.6F;
                c[4] = 0.25F + 0.3F * up;
            } else {
                // the storm it drags behind it
                float back = (i - 90.0F) / (PUFFS - 90.0F);
                float spread = 4.5F + back * 7.5F;
                c[0] = LoomGeometry.cos(a) * r * spread;
                c[1] = 0.6F + up * (6.0F + back * 8.0F);
                c[2] = -1.5F - back * 15.0F + LoomGeometry.sin(a) * 2.0F;
                c[3] = 2.6F + LoomGeometry.hash(i, 4) * 2.2F;
                c[4] = up * 0.75F;
            }
        }
    }

    // Scratch space. Rendering is single-threaded.
    private static final float[][] AT = new float[PUFFS][4];
    private static final Integer[] ORDER = new Integer[PUFFS];

    /** The buffer must use the smoke texture. {@code cam} is the viewer, seen from the entity. */
    public static void smoke(VertexConsumer buffer, PoseStack.Pose pose, float yaw, float age, float hunger,
                             float camX, float camY, float camZ) {
        float turn = (float) Math.toRadians(yaw);
        float cos = LoomGeometry.cos(turn);
        float sin = LoomGeometry.sin(turn);
        float grow = LoomGeometry.clamp(age / 50.0F);
        for (int i = 0; i < PUFFS; i++) {
            float[] c = CLOUD[i];
            float wobble = i * 1.7F;
            float jaw = i >= 70 && i < 90 ? -hunger * 1.3F : 0.0F;
            float x = c[0] + 0.45F * LoomGeometry.sin(age * 0.05F + wobble);
            float y = (c[1] + jaw + 0.4F * LoomGeometry.sin(age * 0.043F + wobble * 1.3F)) * grow;
            float f = c[2] + 0.45F * LoomGeometry.cos(age * 0.047F + wobble * 0.7F) + hunger * (i < 90 ? 1.2F : 0.0F);
            float[] p = AT[i];
            p[0] = x * cos - f * sin;
            p[1] = y;
            p[2] = x * sin + f * cos;
            float dx = p[0] - camX;
            float dy = p[1] - camY;
            float dz = p[2] - camZ;
            p[3] = dx * dx + dy * dy + dz * dz;
            ORDER[i] = i;
        }
        java.util.Arrays.sort(ORDER, (a, b) -> Float.compare(AT[b][3], AT[a][3]));
        for (int i : ORDER) {
            float[] p = AT[i];
            float light = CLOUD[i][4];
            int color = LoomGeometry.mix(0xF0130A22, 0xF06B3A9C, light);
            // Lightning somewhere inside, now and then.
            float flash = LoomGeometry.hash((int) (age / 3.0F), i / 9);
            if (flash > 0.975F) {
                color = 0xF0D9A8FF;
            }
            float size = CLOUD[i][3] * grow;
            float near = (float) Math.sqrt(p[3]);
            // Standing inside a puff should not blot out the whole screen.
            float alpha = LoomGeometry.clamp((near - 0.6F) / 2.5F) * grow;
            color = color & 0xFFFFFF | (int) ((color >>> 24) * alpha) << 24;
            puff(buffer, pose, p[0], p[1], p[2], size, i * 0.9F + age * 0.008F * (i % 2 == 0 ? 1 : -1), camX, camY, camZ, color);
        }
    }

    /** The eyes and the glow in its throat. Plain white texture; drawn after the smoke, just in front of it. */
    public static void face(VertexConsumer buffer, PoseStack.Pose pose, float yaw, float age, float hunger) {
        float turn = (float) Math.toRadians(yaw);
        float cos = LoomGeometry.cos(turn);
        float sin = LoomGeometry.sin(turn);
        float grow = LoomGeometry.clamp((age - 30.0F) / 20.0F);
        if (grow <= 0.0F) {
            return;
        }
        float flicker = 0.85F + 0.15F * LoomGeometry.sin(age * 0.6F);
        float lean = hunger * 1.2F;
        int core = LoomGeometry.shade(0xFFFFD9F2, flicker);
        int glow = 0x90F0328C;
        for (int side = -1; side <= 1; side += 2) {
            eye(buffer, pose, cos, sin, side, 9.35F, 6.3F + lean, 1.45F, 0.75F * grow, glow);
            eye(buffer, pose, cos, sin, side, 9.35F, 6.36F + lean, 1.1F, 0.42F * grow, core);
        }
        // the throat: a ragged glowing grin that opens as it gets close
        float open = (0.35F + 1.5F * hunger) * grow;
        int teeth = 9;
        for (int i = 0; i < teeth; i++) {
            float x1 = (i / (float) teeth * 2.0F - 1.0F) * 2.7F;
            float x2 = ((i + 1.0F) / teeth * 2.0F - 1.0F) * 2.7F;
            float m1 = open * (1.0F - x1 * x1 / 7.6F);
            float m2 = open * (1.0F - x2 * x2 / 7.6F);
            float bite = i % 2 == 0 ? 0.55F : 1.0F;
            int throat = LoomGeometry.shade(0xE0C81E78, 0.7F + 0.3F * LoomGeometry.sin(age * 0.4F + i));
            corner(buffer, pose, cos, sin, x1, 5.9F + m1 * bite * 0.5F, 6.0F + lean, throat);
            corner(buffer, pose, cos, sin, x2, 5.9F + m2 * bite * 0.5F, 6.0F + lean, throat);
            corner(buffer, pose, cos, sin, x2, 5.9F - m2, 6.0F + lean, 0xE0501040);
            corner(buffer, pose, cos, sin, x1, 5.9F - m1, 6.0F + lean, 0xE0501040);
        }
    }

    /** An angry slit: low on the inside, high on the outside. */
    private static void eye(VertexConsumer buffer, PoseStack.Pose pose, float cos, float sin, int side, float y, float f,
                            float length, float height, int color) {
        float in = side * 0.75F;
        float out = side * (0.75F + length);
        corner(buffer, pose, cos, sin, in, y - 0.45F, f, color);
        corner(buffer, pose, cos, sin, side * (0.75F + length * 0.55F), y - height * 0.55F, f, color);
        corner(buffer, pose, cos, sin, out, y + 0.6F, f - 0.4F, color);
        corner(buffer, pose, cos, sin, side * (0.75F + length * 0.35F), y + height * 0.45F, f, color);
    }

    private static void corner(VertexConsumer buffer, PoseStack.Pose pose, float cos, float sin, float x, float y, float f,
                               int color) {
        Ink.vertex(buffer, pose, x * cos - f * sin, y, x * sin + f * cos, 0.5F, 0.5F, color);
    }

    private static void puff(VertexConsumer buffer, PoseStack.Pose pose, float x, float y, float z, float size, float roll,
                             float camX, float camY, float camZ, int color) {
        float ex = camX - x;
        float ey = camY - y;
        float ez = camZ - z;
        float flat = Math.max(1.0e-3F, (float) Math.sqrt(ex * ex + ez * ez));
        float full = Math.max(1.0e-3F, (float) Math.sqrt(ex * ex + ey * ey + ez * ez));
        float rx = -ez / flat;
        float rz = ex / flat;
        float ux = -ex * ey / (flat * full);
        float uy = flat / full;
        float uz = -ez * ey / (flat * full);
        float c = LoomGeometry.cos(roll) * size;
        float s = LoomGeometry.sin(roll) * size;
        for (int k = 0; k < 4; k++) {
            float a = k == 0 || k == 3 ? -1.0F : 1.0F;
            float b = k < 2 ? -1.0F : 1.0F;
            float r = a * c - b * s;
            float u = a * s + b * c;
            Ink.vertex(buffer, pose, x + rx * r + ux * u, y + uy * u, z + rz * r + uz * u,
                    a * 0.5F + 0.5F, b * 0.5F + 0.5F, color);
        }
    }
}
