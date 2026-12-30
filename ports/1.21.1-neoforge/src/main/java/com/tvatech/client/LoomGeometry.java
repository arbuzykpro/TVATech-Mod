package com.tvatech.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

/**
 * The Temporal Loom at work: three brass rings turning around a knot of light,
 * with the threads of time running through it from side to side.
 *
 * <p>Drawn with the plain white texture. The origin is the top of the loom's
 * block; {@code load} is how full it is, 1 being all it can take.</p>
 */
public final class LoomGeometry {

    private LoomGeometry() {}

    private static final float CENTRE = 2.3F;
    private static final float BIG = 5.0F;
    private static final int THREADS = 22;
    private static final int STEPS = 26;
    private static final int SEGMENTS = 44;

    public static void draw(VertexConsumer buffer, PoseStack.Pose pose, float age, float load, float camX, float camY,
                            float camZ) {
        if (load >= 10.0F) {
            // The one in the TVA is five times the size.
            pose.pose().scale(BIG);
            draw(buffer, pose, age * 0.6F, load - 10.0F, camX / BIG, camY / BIG, camZ / BIG);
            pose.pose().scale(1.0F / BIG);
            return;
        }
        float strain = clamp((load - 0.75F) / 0.35F);
        float shake = load > 1.0F ? 0.07F : 0.0F;
        float ox = shake * sin(age * 2.9F);
        float oy = CENTRE + shake * sin(age * 3.7F);
        float oz = shake * sin(age * 3.3F);
        float speed = 0.03F + 0.05F * clamp(load) + 0.12F * strain;
        float t = age * speed;

        ring(buffer, pose, ox, oy, oz, 2.15F, 0.16F, t, 0.35F, mix(0xFFC98A34, 0xFFE0482A, strain));
        ring(buffer, pose, ox, oy, oz, 1.8F, 0.13F, -t * 1.4F, 1.25F, mix(0xFFE8B65A, 0xFFFF6A3A, strain));
        ring(buffer, pose, ox, oy, oz, 1.45F, 0.10F, t * 2.1F, 2.2F, mix(0xFFFFDf9A, 0xFFFFA070, strain));

        for (int i = 0; i < THREADS; i++) {
            thread(buffer, pose, ox, oy, oz, i, age, load, strain, camX, camY, camZ);
        }
        float pulse = 0.36F + 0.05F * sin(age * 0.2F) + 0.16F * clamp(load) + 0.12F * strain * sin(age * 0.9F);
        ball(buffer, pose, ox, oy, oz, pulse * 1.7F, age * 0.05F, mix(0x5038E0C8, 0x70FF5020, strain));
        ball(buffer, pose, ox, oy, oz, pulse * 1.25F, -age * 0.07F, mix(0x905CF5DC, 0xA0FF8040, strain));
        ball(buffer, pose, ox, oy, oz, pulse * 0.8F, age * 0.1F, mix(0xFFEFFFFA, 0xFFFFF0D0, strain));
    }

    /** A flat hoop with an edge, so it has a body from every side. */
    private static void ring(VertexConsumer buffer, PoseStack.Pose pose, float ox, float oy, float oz, float radius,
                             float width, float spin, float tilt, int color) {
        for (int i = 0; i < SEGMENTS; i++) {
            float a = i * 6.2831855F / SEGMENTS;
            float b = (i + 1) * 6.2831855F / SEGMENTS;
            float notch = i % 11 == 0 ? 1.5F : 1.0F;
            float shine = 0.62F + 0.38F * sin(a * 2.0F + spin * 3.0F);
            hoop(buffer, pose, ox, oy, oz, a, b, radius, radius, -width * notch, width * notch, spin, tilt, shade(color, shine));
            hoop(buffer, pose, ox, oy, oz, a, b, radius - width * notch, radius, width * notch, width * notch, spin, tilt,
                    shade(color, shine * 0.8F));
            hoop(buffer, pose, ox, oy, oz, a, b, radius - width * notch, radius, -width * notch, -width * notch, spin, tilt,
                    shade(color, shine * 0.55F));
        }
    }

    private static void hoop(VertexConsumer buffer, PoseStack.Pose pose, float ox, float oy, float oz, float a, float b,
                             float r1, float r2, float h1, float h2, float spin, float tilt, int color) {
        spot(buffer, pose, ox, oy, oz, a, r1, h1, spin, tilt, color);
        spot(buffer, pose, ox, oy, oz, b, r1, h1, spin, tilt, color);
        spot(buffer, pose, ox, oy, oz, b, r2, h2, spin, tilt, color);
        spot(buffer, pose, ox, oy, oz, a, r2, h2, spin, tilt, color);
    }

    private static void spot(VertexConsumer buffer, PoseStack.Pose pose, float ox, float oy, float oz, float angle,
                             float radius, float height, float spin, float tilt, int color) {
        float x = cos(angle) * radius;
        float y = height;
        float z = sin(angle) * radius;
        // Around its own diameter, then leaning.
        float y2 = y * cos(spin) - z * sin(spin);
        float z2 = y * sin(spin) + z * cos(spin);
        float x3 = x * cos(tilt) - y2 * sin(tilt);
        float y3 = x * sin(tilt) + y2 * cos(tilt);
        Ink.vertex(buffer, pose, ox + x3, oy + y3, oz + z2, 0.5F, 0.5F, color);
    }

    /** One strand of time: fans out at both ends, squeezes through the middle. */
    private static void thread(VertexConsumer buffer, PoseStack.Pose pose, float ox, float oy, float oz, int i, float age,
                               float load, float strain, float camX, float camY, float camZ) {
        float around = i * 6.2831855F / THREADS;
        float phase = hash(i, 3) * 6.28F;
        int color = i % 5 == 0 ? 0xFFFFC866 : i % 3 == 0 ? 0xFFB8FFF0 : 0xFF48E6CF;
        color = mix(color, i % 2 == 0 ? 0xFFFF4A20 : 0xFFFFB040, strain);
        float thick = 0.022F + 0.02F * hash(i, 4);
        float[] a = new float[3];
        float[] b = new float[3];
        at(a, 0, i, around, phase, age, strain);
        for (int s = 0; s < STEPS; s++) {
            at(b, s + 1, i, around, phase, age, strain);
            // Turn the ribbon towards the viewer.
            float tx = b[0] - a[0];
            float ty = b[1] - a[1];
            float tz = b[2] - a[2];
            float ex = camX - ox - a[0];
            float ey = camY - oy - a[1];
            float ez = camZ - oz - a[2];
            float nx = ty * ez - tz * ey;
            float ny = tz * ex - tx * ez;
            float nz = tx * ey - ty * ex;
            float n = thick / Math.max(1.0e-4F, (float) Math.sqrt(nx * nx + ny * ny + nz * nz));
            int c1 = faded(color, s, age, i, load);
            int c2 = faded(color, s + 1, age, i, load);
            Ink.vertex(buffer, pose, ox + a[0] - nx * n, oy + a[1] - ny * n, oz + a[2] - nz * n, 0.5F, 0.5F, c1);
            Ink.vertex(buffer, pose, ox + a[0] + nx * n, oy + a[1] + ny * n, oz + a[2] + nz * n, 0.5F, 0.5F, c1);
            Ink.vertex(buffer, pose, ox + b[0] + nx * n, oy + b[1] + ny * n, oz + b[2] + nz * n, 0.5F, 0.5F, c2);
            Ink.vertex(buffer, pose, ox + b[0] - nx * n, oy + b[1] - ny * n, oz + b[2] - nz * n, 0.5F, 0.5F, c2);
            float[] swap = a;
            a = b;
            b = swap;
        }
    }

    private static void at(float[] out, int step, int i, float around, float phase, float age, float strain) {
        float s = step * 2.0F / STEPS - 1.0F;
        float open = 0.12F + 1.0F * s * s;
        float twist = around + s * 1.6F + age * 0.01F;
        float wave = (0.05F + 0.12F * strain) * sin(s * 7.0F + age * 0.18F + phase);
        out[0] = s * 3.6F;
        out[1] = cos(twist) * open * 0.75F + wave;
        out[2] = sin(twist) * open + wave * 0.6F;
    }

    /** Fades out at the ends, with brighter beads travelling along. */
    private static int faded(int color, int step, float age, int i, float load) {
        float s = Math.abs(step * 2.0F / STEPS - 1.0F);
        float bead = Math.max(0.0F, sin(step * 0.7F - age * (0.15F + 0.2F * clamp(load)) + i * 1.7F));
        float alpha = clamp((1.0F - s) * 2.2F) * (0.55F + 0.45F * bead);
        return color & 0xFFFFFF | (int) (alpha * 255.0F) << 24;
    }

    private static void ball(VertexConsumer buffer, PoseStack.Pose pose, float ox, float oy, float oz, float radius,
                             float turn, int color) {
        int rows = 8;
        int cols = 14;
        for (int r = 0; r < rows; r++) {
            float p1 = 3.1415927F * r / rows;
            float p2 = 3.1415927F * (r + 1) / rows;
            for (int c = 0; c < cols; c++) {
                float a = turn + 6.2831855F * c / cols;
                float b = turn + 6.2831855F * (c + 1) / cols;
                globe(buffer, pose, ox, oy, oz, radius, p1, a, color);
                globe(buffer, pose, ox, oy, oz, radius, p2, a, color);
                globe(buffer, pose, ox, oy, oz, radius, p2, b, color);
                globe(buffer, pose, ox, oy, oz, radius, p1, b, color);
            }
        }
    }

    private static void globe(VertexConsumer buffer, PoseStack.Pose pose, float ox, float oy, float oz, float radius,
                              float down, float around, int color) {
        Ink.vertex(buffer, pose, ox + radius * sin(down) * cos(around), oy + radius * cos(down),
                oz + radius * sin(down) * sin(around), 0.5F, 0.5F, color);
    }

    // ------------------------------------------------------------------

    static int mix(int a, int b, float t) {
        int out = 0;
        for (int shift = 0; shift < 32; shift += 8) {
            int x = a >>> shift & 0xFF;
            int y = b >>> shift & 0xFF;
            out |= Math.round(x + (y - x) * t) << shift;
        }
        return out;
    }

    static int shade(int argb, float light) {
        int r = Math.min(255, (int) ((argb >> 16 & 0xFF) * light));
        int g = Math.min(255, (int) ((argb >> 8 & 0xFF) * light));
        int b = Math.min(255, (int) ((argb & 0xFF) * light));
        return argb & 0xFF000000 | r << 16 | g << 8 | b;
    }

    static float hash(int a, int b) {
        int h = a * 374761393 + b * 668265263;
        h = (h ^ h >>> 13) * 1274126177;
        return ((h ^ h >>> 16) & 0xFFFF) / 65535.0F;
    }

    static float clamp(float v) {
        return Math.max(0.0F, Math.min(1.0F, v));
    }

    static float sin(float v) {
        return (float) Math.sin(v);
    }

    static float cos(float v) {
        return (float) Math.cos(v);
    }
}
