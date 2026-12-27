package com.tvatech.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

/**
 * The spaghettification: a player cut into one-pixel strands of their own skin
 * and drawn, feet first, into a crack in time.
 *
 * <p>Local space is x towards the victim's left, y up from the feet and f out
 * of their chest. Each strand runs the full height of the body part it was cut
 * from. How far a point has travelled depends only on time, its height and its
 * column, so strands of the legs and chest line up into one long noodle.</p>
 */
public final class NoodleGeometry {

    private NoodleGeometry() {}

    /** One skin pixel, at the size players are drawn. */
    private static final float PIXEL = 0.9375F / 16.0F;
    private static final float TALL = 32.0F;

    /** The crack, relative to the victim's feet. Mirrored by {@code side}. */
    private static final float CRACK_X = 1.75F;
    private static final float CRACK_Y = 1.35F;
    private static final float CRACK_F = -0.5F;

    // Timing in ticks. The last strand is in at 4 + 32 + 5 + 27 = 68.
    private static final float FIRST = 4.0F;
    private static final float CLIMB = 32.0F;
    private static final float JITTER = 5.0F;
    private static final float PULL = 27.0F;
    private static final float CLOSE_AT = 68.0F;
    private static final float CLOSE_TICKS = 10.0F;

    /** Texture u, v; width, height, depth; left edge x, foot y; overlay u, v. All in pixels. */
    private static final int[][] WIDE = parts(4);
    private static final int[][] SLIM = parts(3);

    private static int[][] parts(int arm) {
        return new int[][]{
                {0, 0, 8, 8, 8, -4, 24, 32, 0},
                {16, 16, 8, 12, 4, -4, 12, 16, 32},
                {40, 16, arm, 12, 4, -4 - arm, 12, 40, 32},
                {32, 48, arm, 12, 4, 4, 12, 48, 48},
                {0, 16, 4, 12, 4, -4, 0, 0, 32},
                {16, 48, 4, 12, 4, 0, 0, 0, 48},
        };
    }

    // Scratch space for one strand. Rendering is single-threaded.
    private static final float[][] POINT = new float[13][3];
    private static final float[] PULLED = new float[13];
    private static final float[][] ACROSS = new float[13][3];
    private static final float[][] OUT = new float[13][3];

    private record Target(VertexConsumer buffer, PoseStack.Pose pose, float cos, float sin, int light) {

        void vertex(float x, float y, float f, float u, float v, float nx, float ny, float nf, int argb) {
            buffer.vertex(pose.pose(), x * cos - f * sin, y, x * sin + f * cos)
                    .color((argb >> 16) & 0xFF, (argb >> 8) & 0xFF, argb & 0xFF, argb >>> 24)
                    .uv(u, v)
                    .overlayCoords(0, 10)
                    .uv2(light & 0xFFFF, light >>> 16 & 0xFFFF)
                    .normal(nx * cos - nf * sin, ny, nx * sin + nf * cos)
                    .endVertex();
        }
    }

    // ------------------------------------------------------------------
    // Strands
    // ------------------------------------------------------------------

    /** Draws whatever is left of the body. The buffer must use the victim's skin. */
    public static void strands(VertexConsumer buffer, PoseStack.Pose pose, float yaw, int side,
                               boolean slim, float age, int light) {
        Target target = target(buffer, pose, yaw, light);
        for (int[] part : slim ? SLIM : WIDE) {
            for (int i = 0; i < part[2]; i++) {
                for (int k = 0; k < part[4]; k++) {
                    strand(target, part, i, k, side, age);
                }
            }
        }
    }

    /** i counts columns from the victim's right, k from the front to the back. */
    private static void strand(Target target, int[] part, int i, int k, int side, float age) {
        int width = part[2];
        int height = part[3];
        int depth = part[4];
        float x = part[5] + i + 0.5F;
        float f = depth / 2.0F - k - 0.5F;
        for (int n = 0; n <= height; n++) {
            PULLED[n] = place(POINT[n], x, part[6] + n, f, side, age);
        }
        for (int n = 0; n <= height; n++) {
            frame(n, height);
        }

        boolean front = k == 0;
        boolean back = k == depth - 1;
        boolean right = i == 0;
        boolean left = i == width - 1;
        // Columns of the unfolded box, going round: right, front, left, back.
        int frontU = depth + i;
        int backU = 2 * depth + width + width - 1 - i;
        int rightU = depth - 1 - k;
        int leftU = depth + width + k;
        // Cut surfaces take the colour of the nearest bit of skin.
        int inner = front ? frontU : back ? backU : right ? rightU : left ? leftU
                : k < depth / 2 ? frontU : backU;

        for (int n = 0; n < height; n++) {
            if (PULLED[n] >= 1.0F && PULLED[n + 1] >= 1.0F) {
                continue;
            }
            int row = depth + height - n;
            face(target, part, n, -1, 1, 1, 1, 0, 1, front ? frontU : inner, row, false);
            face(target, part, n, 1, 1, 1, -1, 1, 0, left ? leftU : inner, row, false);
            face(target, part, n, 1, -1, -1, -1, 0, -1, back ? backU : inner, row, false);
            face(target, part, n, -1, -1, -1, 1, -1, 0, right ? rightU : inner, row, false);
            // The skin's second layer only exists on the outside.
            if (front) {
                face(target, part, n, -1, 1, 1, 1, 0, 1, frontU, row, true);
            }
            if (left) {
                face(target, part, n, 1, 1, 1, -1, 1, 0, leftU, row, true);
            }
            if (back) {
                face(target, part, n, 1, -1, -1, -1, 0, -1, backU, row, true);
            }
            if (right) {
                face(target, part, n, -1, -1, -1, 1, -1, 0, rightU, row, true);
            }
        }
        cap(target, part, 0, depth + width + i, depth - 1 - k, -1.0F, false);
        cap(target, part, height, depth + i, depth - 1 - k, 1.0F, false);
        cap(target, part, height, depth + i, depth - 1 - k, 1.0F, true);
    }

    /** One side of one segment, between the ring corners (a1, b1) and (a2, b2). */
    private static void face(Target target, int[] part, int n, int a1, int b1, int a2, int b2,
                             int na, int nb, int column, int row, boolean overlay) {
        int u = (overlay ? part[7] : part[0]) + column;
        int v = (overlay ? part[8] : part[1]) + row;
        corner(target, n, a1, b1, na, nb, u, v, overlay);
        corner(target, n, a2, b2, na, nb, u + 1, v, overlay);
        corner(target, n + 1, a2, b2, na, nb, u + 1, v - 1, overlay);
        corner(target, n + 1, a1, b1, na, nb, u, v - 1, overlay);
    }

    private static void corner(Target target, int n, float a, float b, int na, int nb,
                               float u, float v, boolean overlay) {
        float half = PIXEL * 0.5F * thickness(PULLED[n]);
        float lift = overlay ? half * 0.9F : 0.0F;
        float across = a * half + na * lift;
        float out = b * half + nb * lift;
        float[] p = POINT[n];
        float[] s = ACROSS[n];
        float[] o = OUT[n];
        target.vertex(p[0] + s[0] * across + o[0] * out,
                p[1] + s[1] * across + o[1] * out,
                p[2] + s[2] * across + o[2] * out,
                u / 64.0F, v / 64.0F,
                s[0] * na + o[0] * nb, s[1] * na + o[1] * nb, s[2] * na + o[2] * nb, 0xFFFFFFFF);
    }

    private static void cap(Target target, int[] part, int n, int column, int row, float up, boolean overlay) {
        if (PULLED[n] >= 1.0F) {
            return;
        }
        float u = ((overlay ? part[7] : part[0]) + column + 0.5F) / 64.0F;
        float v = ((overlay ? part[8] : part[1]) + row + 0.5F) / 64.0F;
        float half = PIXEL * 0.5F * thickness(PULLED[n]);
        float lift = overlay ? half * 0.9F : 0.0F;
        float[] p = POINT[n];
        float[] s = ACROSS[n];
        float[] o = OUT[n];
        for (int c = 0; c < 4; c++) {
            float a = (c == 0 || c == 3 ? -1.0F : 1.0F) * half;
            float b = (c < 2 ? 1.0F : -1.0F) * half;
            target.vertex(p[0] + s[0] * a + o[0] * b, p[1] + s[1] * a + o[1] * b + lift,
                    p[2] + s[2] * a + o[2] * b, u, v, 0.0F, up, 0.0F, 0xFFFFFFFF);
        }
    }

    private static float thickness(float pulled) {
        return 1.0F - 0.5F * smooth(pulled * 4.0F) - 0.3F * smooth(pulled);
    }

    /** Where a point of the body is now. Returns how far along it is, 0 to 1. */
    private static float place(float[] into, float x, float height, float f, int side, float age) {
        int column = Math.round(x * 2.0F) * 31 + Math.round(f * 2.0F);
        float phase = hash(column, 1) * 6.28F;
        float start = FIRST + height / TALL * CLIMB + hash(column, 2) * JITTER;
        float t = clamp((age - start) / PULL, 0.0F, 1.0F);
        float e = t * t * (1.8F - 0.8F * t);

        float x0 = x * PIXEL;
        float y0 = height * PIXEL;
        float f0 = f * PIXEL;
        // Strands first splay out from the body, then swing over to the crack.
        float x1 = x0 * 3.4F + side * 0.35F;
        float y1 = y0 * 0.75F + 0.15F + (hash(column, 3) - 0.5F) * 0.7F;
        float f1 = f0 * 4.5F + 0.25F + (hash(column, 4) - 0.5F) * 0.5F;
        float x2 = side * CRACK_X;
        float y2 = CRACK_Y + (hash(column, 5) - 0.5F) * 0.9F;
        float f2 = CRACK_F;

        float a = (1.0F - e) * (1.0F - e);
        float b = 2.0F * e * (1.0F - e);
        float c = e * e;
        float sway = sin(e * 3.1416F) * 0.13F;
        // A nervous shiver runs through whatever has not let go yet.
        float shiver = t > 0.0F ? 0.0F : 0.012F * smooth((age - start + 14.0F) / 14.0F);
        into[0] = a * x0 + b * x1 + c * x2 + shiver * sin(age * 2.9F + height);
        into[1] = a * y0 + b * y1 + c * y2 + sway * sin(age * 0.42F + height * 0.42F + phase);
        into[2] = a * f0 + b * f1 + c * f2 + sway * sin(age * 0.35F + height * 0.33F + phase * 2.0F)
                + shiver * sin(age * 2.3F + height * 1.7F);
        return t;
    }

    /** Turns the strand's square cross-section to follow the way the strand runs. */
    private static void frame(int n, int last) {
        float[] from = POINT[Math.max(0, n - 1)];
        float[] to = POINT[Math.min(last, n + 1)];
        float tx = to[0] - from[0];
        float ty = to[1] - from[1];
        float tf = to[2] - from[2];
        float length = (float) Math.sqrt(tx * tx + ty * ty + tf * tf);
        if (length < 1.0E-5F) {
            tx = 0.0F;
            ty = 1.0F;
            tf = 0.0F;
        } else {
            tx /= length;
            ty /= length;
            tf /= length;
        }
        // The shortest rotation taking "up" to the tangent, applied to both axes.
        float k = 1.0F / Math.max(0.05F, 1.0F + ty);
        ACROSS[n][0] = 1.0F - tx * tx * k;
        ACROSS[n][1] = -tx;
        ACROSS[n][2] = -tx * tf * k;
        OUT[n][0] = -tx * tf * k;
        OUT[n][1] = -tf;
        OUT[n][2] = 1.0F - tf * tf * k;
        normalize(ACROSS[n]);
        normalize(OUT[n]);
    }

    private static void normalize(float[] v) {
        float length = Math.max(1.0E-4F, (float) Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]));
        v[0] /= length;
        v[1] /= length;
        v[2] /= length;
    }

    // ------------------------------------------------------------------
    // The crack
    // ------------------------------------------------------------------

    private static final int STEPS = 18;
    /** Across the crack: glow, hot rim, dark inside, and back out again. */
    private static final float[] REACH = {-0.34F, -0.10F, -0.025F, 0.0F, 0.0F, 0.025F, 0.10F, 0.34F};
    private static final int[] TINT = {0x00FF7A1E, 0x70FF9A34, 0xFFFFE9C0, 0xFF1A0705,
            0xFF1A0705, 0xFFFFE9C0, 0x70FF9A34, 0x00FF7A1E};

    /** Draws the crack, turned towards the camera. The buffer must use a white texture. */
    public static void crack(VertexConsumer buffer, PoseStack.Pose pose, float yaw, int side, float age,
                             float camX, float camZ) {
        float open = smooth(age / 9.0F) * (1.0F - smooth((age - CLOSE_AT) / CLOSE_TICKS));
        if (open <= 0.0F) {
            return;
        }
        Target target = target(buffer, pose, yaw, 0xF000F0);
        // The camera, seen from the crack, in local space.
        float viewX = camX * target.cos + camZ * target.sin - side * CRACK_X;
        float viewF = camZ * target.cos - camX * target.sin - CRACK_F;
        float distance = Math.max(0.01F, (float) Math.sqrt(viewX * viewX + viewF * viewF));
        float ax = viewF / distance;
        float af = -viewX / distance;

        float flicker = 1.0F + 0.12F * sin(age * 1.7F) + 0.08F * sin(age * 2.9F);
        tear(target, side * CRACK_X, CRACK_Y, CRACK_F, ax, af, 0.0F, 1.05F * open, 0.17F * open * flicker, open, 7);
        for (int i = 0; i < 4; i++) {
            float lean = (i % 2 == 0 ? 1.0F : -1.0F) * (0.7F + hash(i, 11) * 0.5F);
            float height = (hash(i, 12) - 0.5F) * 0.9F * open;
            float reach = (0.22F + hash(i, 13) * 0.2F) * open;
            float along = lean * reach * 0.8F;
            tear(target, side * CRACK_X + ax * along, CRACK_Y + height, CRACK_F + af * along,
                    ax, af, lean, reach, 0.02F * open * flicker, open, 20 + i);
        }
    }

    /** One jagged tear, leaning sideways by {@code lean} for each unit of height. */
    private static void tear(Target target, float x, float y, float f, float ax, float af, float lean,
                             float halfHeight, float halfWidth, float open, int seed) {
        for (int j = 0; j < STEPS; j++) {
            for (int c = 0; c + 1 < REACH.length; c++) {
                tearVertex(target, x, y, f, ax, af, lean, halfHeight, halfWidth, open, seed, j, c);
                tearVertex(target, x, y, f, ax, af, lean, halfHeight, halfWidth, open, seed, j, c + 1);
                tearVertex(target, x, y, f, ax, af, lean, halfHeight, halfWidth, open, seed, j + 1, c + 1);
                tearVertex(target, x, y, f, ax, af, lean, halfHeight, halfWidth, open, seed, j + 1, c);
            }
        }
    }

    private static void tearVertex(Target target, float x, float y, float f, float ax, float af, float lean,
                                   float halfHeight, float halfWidth, float open, int seed, int j, int c) {
        float h = j * 2.0F / STEPS - 1.0F;
        float taper = 1.0F - h * h;
        float zigzag = (hash(j, seed) - 0.5F) * 0.22F * halfHeight * taper;
        float half = halfWidth * taper * (0.6F + 0.8F * hash(j, seed + 50));
        float across = zigzag + lean * h * halfHeight + REACH[c] * taper * open + (c < 4 ? -half : half);
        target.vertex(x + ax * across, y + h * halfHeight, f + af * across,
                0.5F, 0.5F, 0.0F, 1.0F, 0.0F, TINT[c]);
    }

    // ------------------------------------------------------------------
    // Maths
    // ------------------------------------------------------------------

    private static Target target(VertexConsumer buffer, PoseStack.Pose pose, float yaw, int light) {
        double angle = Math.toRadians(yaw);
        return new Target(buffer, pose, (float) Math.cos(angle), (float) Math.sin(angle), light);
    }

    private static float hash(int seed, int salt) {
        int h = seed * 0x27D4EB2D + salt * 0x165667B1;
        h = (h ^ h >>> 15) * 0x2C1B3C6D;
        h ^= h >>> 13;
        return (h & 0xFFFF) / 65536.0F;
    }

    private static float sin(float value) {
        return (float) Math.sin(value);
    }

    private static float smooth(float value) {
        float t = clamp(value, 0.0F, 1.0F);
        return t * t * (3.0F - 2.0F * t);
    }

    private static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }
}
