package com.tvatech.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

/**
 * A nexus event: a rope of glowing strands that climbs out of the ground.
 * New timelines peel away from it, run alongside for a while, and split into
 * ever finer tips. It gets redder the closer it comes to the red line.
 */
public final class BranchGeometry {

    private BranchGeometry() {}

    /** A whole turn of sines, looked up instead of worked out: there are thousands in every frame. */
    private static final float[] SINES = new float[4096];

    static {
        for (int i = 0; i < SINES.length; i++) {
            SINES[i] = (float) Math.sin(i * Math.PI * 2.0 / SINES.length);
        }
    }

    /** How high the trunk stands when it is fully grown, in blocks. */
    static final float HEIGHT = 180.0F;
    /** How thick and wide everything is drawn. */
    private static final float SIZE = 2.3F;
    private static final int TRUNK_STEPS = 72;
    private static final int FORKS = 15;
    private static final int FORK_STEPS = 28;
    private static final int TWIGS = 3;
    private static final int TWIG_STEPS = 11;
    private static final int EMBERS = 80;
    private static final int CRACKS = 9;

    /** What stays the same for one frame. */
    private record Frame(VertexConsumer buffer, PoseStack.Pose pose, float age, int hot, boolean glow,
                         float camX, float camY, float camZ) {}

    /**
     * Plain white texture. {@code cam} is the viewer, seen from the entity.
     *
     * <p>Drawn in two goes: first the soft {@code glow}, then the strands. The strands
     * need a render type that writes depth, or clouds behind them end up in front.</p>
     */
    public static void draw(VertexConsumer buffer, PoseStack.Pose pose, boolean glow, float age, float growth, float mended,
                            float camX, float camY, float camZ) {
        float grown = (0.12F + 0.88F * growth) * LoomGeometry.clamp(age / 40.0F) * (1.0F - 0.75F * mended);
        // Amber like the Sacred Timeline at first, alarm red at the end, and calm again once mended.
        int hot = LoomGeometry.mix(LoomGeometry.mix(0xFFFFA840, 0xFFFF2A14, growth), 0xFFFFE2A0, mended);
        Frame frame = new Frame(buffer, pose, age, hot, glow, camX, camY, camZ);

        float[] trunk = new float[(TRUNK_STEPS + 1) * 3];
        for (int i = 0; i <= TRUNK_STEPS; i++) {
            float up = i / (float) TRUNK_STEPS;
            trunk[i * 3] = wander(1, up, age) * grown;
            trunk[i * 3 + 1] = up * HEIGHT * grown;
            trunk[i * 3 + 2] = wander(2, up, age) * grown;
        }
        float girth = SIZE * (0.3F + 0.7F * grown);
        limb(frame, trunk, 14, 0.78F * girth, 0.12F * girth, 2.7F * girth, 0, true);

        float[] base = new float[3];
        for (int f = 0; f < FORKS; f++) {
            // Forks sprout one after another.
            float out = LoomGeometry.clamp((growth * (FORKS + 3.0F) - f) / 3.0F) * (1.0F - mended);
            if (out > 0.02F) {
                fork(frame, trunk, base, f, out, girth, grown);
            }
        }
        if (glow) {
            ground(frame, growth, 1.0F - mended);
        } else {
            embers(frame, trunk, base, growth, grown);
        }
    }

    /** How far the trunk strays from straight up: slow bends with smaller kinks on top. */
    private static float wander(int seed, float up, float age) {
        return Math.min(1.0F, up * 1.6F) * 9.0F * SIZE * noise(seed, up * 2.6F + age * 0.0025F)
                + Math.min(1.0F, up * 5.0F) * 1.9F * SIZE * noise(seed + 10, up * 9.0F + age * 0.006F)
                + Math.min(1.0F, up * 9.0F) * 0.45F * SIZE * noise(seed + 20, up * 27.0F + age * 0.02F);
    }

    private static void fork(Frame frame, float[] trunk, float[] base, int f, float out, float girth, float grown) {
        float from = 0.09F + 0.055F * f + 0.03F * LoomGeometry.hash(f, 5);
        float angle = f * 2.4F + LoomGeometry.hash(f, 6);
        float reach = (12.0F + 13.0F * LoomGeometry.hash(f, 3)) * SIZE * (1.1F - 0.5F * from) * out * (0.4F + 0.6F * grown);
        float[] line = peel(trunk, base, FORK_STEPS, from, (0.10F + 0.12F * LoomGeometry.hash(f, 7)) * out,
                angle, reach, 0.42F, 100 + f * 10, frame.age);
        float thick = girth * (1.05F - 0.55F * from) * (0.4F + 0.6F * out);
        limb(frame, line, 5, 0.34F * thick, 0.095F * thick, 1.5F * thick, 100 + f * 10, false);

        for (int k = 0; k < TWIGS; k++) {
            float late = LoomGeometry.clamp(out * 2.2F - 0.6F - k * 0.2F);
            if (late <= 0.02F) {
                continue;
            }
            int seed = 101 + f * 10 + k * 3;
            float turn = (k % 2 == 0 ? 0.95F : -0.95F) * (0.6F + 0.7F * LoomGeometry.hash(seed, 1));
            float[] twig = peel(line, base, TWIG_STEPS, 0.28F + 0.2F * k, 0.3F * late, angle + turn,
                    reach * (0.55F - 0.1F * k) * late, 0.55F, seed, frame.age);
            limb(frame, twig, 2, 0.13F * thick, 0.075F * thick, 1.1F * thick, seed, false);
        }
    }

    /** A line that leaves its parent without a corner: at first alongside it, then further and further out. */
    private static float[] peel(float[] parent, float[] base, int steps, float from, float along, float angle,
                                float reach, float climb, int seed, float age) {
        float[] line = new float[(steps + 1) * 3];
        for (int i = 0; i <= steps; i++) {
            float t = i / (float) steps;
            sample(parent, from + along * t, base);
            float away = reach * (float) Math.pow(t, 1.6);
            float way = angle + 0.8F * t * noise(seed, t * 2.0F + age * 0.004F);
            float kink = reach * 0.09F * Math.min(1.0F, t * 3.0F);
            line[i * 3] = base[0] + cos(way) * away + kink * noise(seed + 1, t * 7.0F + age * 0.008F);
            line[i * 3 + 1] = base[1] + climb * away + kink * noise(seed + 2, t * 6.0F + age * 0.007F);
            line[i * 3 + 2] = base[2] + sin(way) * away + kink * noise(seed + 3, t * 7.0F + age * 0.008F);
        }
        return line;
    }

    /** A soft glow with a bundle of strands winding around each other inside it. */
    private static void limb(Frame frame, float[] line, int strands, float radius, float width, float glow, int seed,
                             boolean rooted) {
        int steps = line.length / 3 - 1;
        if (frame.glow) {
            glow(frame, line, strands > 2, glow, seed);
            return;
        }
        float[] widths = new float[steps + 1];
        int[] colors = new int[steps + 1];
        float[] strand = new float[line.length];
        for (int s = 0; s < strands; s++) {
            float phase = s * 6.2831855F / strands + LoomGeometry.hash(seed, s) * 0.9F;
            float loose = 0.45F + 0.75F * LoomGeometry.hash(seed + s, 11);
            // One white-hot strand, the rest in different shades of the same fire.
            int color = s == 0 ? LoomGeometry.mix(frame.hot, 0xFFFFFFFF, 0.82F)
                    : s % 3 == 1 ? LoomGeometry.shade(frame.hot, 0.72F)
                    : LoomGeometry.mix(frame.hot, 0xFFFFF0C0, 0.15F + 0.5F * LoomGeometry.hash(seed + s, 12));
            for (int i = 0; i <= steps; i++) {
                float t = i / (float) steps;
                float turn = phase + t * steps * 0.42F + frame.age * 0.018F;
                float spread = s == 0 ? radius * 0.2F : radius * loose * (1.0F - 0.6F * t)
                        * (0.75F + 0.45F * noise(seed + s, t * steps * 0.3F + frame.age * 0.012F));
                if (rooted) {
                    // Splays out where it breaks through the ground.
                    spread *= 1.0F + 1.3F * (float) Math.exp(-t * steps * 0.8F);
                }
                strand[i * 3] = line[i * 3] + cos(turn) * spread;
                strand[i * 3 + 1] = line[i * 3 + 1];
                strand[i * 3 + 2] = line[i * 3 + 2] + sin(turn) * spread;
                float beam = light(frame, t, steps, seed + s * 5);
                widths[i] = width * (s == 0 ? 1.25F : 0.55F + 0.6F * LoomGeometry.hash(seed + s, 13))
                        * (1.0F - 0.72F * t) * (1.0F + 0.5F * beam);
                colors[i] = alpha(LoomGeometry.mix(color, 0xFFFFFFFF, 0.55F * beam), end(t) * (s == 0 ? 1.0F : 0.86F));
            }
            strip(frame, strand, widths, colors, false);
        }
    }

    /** The haze around a limb. It is blurry anyway, so every other point of the line will do. */
    private static void glow(Frame frame, float[] line, boolean wide, float glow, int seed) {
        int steps = line.length / 3 - 1;
        int points = steps / 2 + 1;
        float[] rough = new float[points * 3];
        float[] widths = new float[points];
        int[] colors = new int[points];
        for (int layer = wide ? 0 : 1; layer < 2; layer++) {
            for (int k = 0; k < points; k++) {
                int i = k == points - 1 ? steps : k * 2;
                float t = i / (float) steps;
                System.arraycopy(line, i * 3, rough, k * 3, 3);
                widths[k] = glow * (layer == 0 ? 1.0F : 0.42F) * (1.0F - 0.7F * t);
                colors[k] = alpha(frame.hot, (layer == 0 ? 0.26F : 0.5F) * end(t)
                        * (0.75F + 0.25F * light(frame, t, steps, seed)));
            }
            strip(frame, rough, widths, colors, true);
        }
    }

    /** Lines thin out into nothing instead of being cut off. */
    private static float end(float t) {
        return LoomGeometry.clamp((1.0F - t) * 2.6F);
    }

    /** Pulses of light that run outwards along a line. */
    private static float light(Frame frame, float t, int steps, int seed) {
        float wave = 0.5F + 0.5F * sin(t * steps * 0.32F - frame.age * 0.13F + seed * 1.7F);
        wave *= wave;
        return wave * wave;
    }

    /** Sparks that come loose and drift up. */
    private static void embers(Frame frame, float[] trunk, float[] base, float growth, float grown) {
        float[] line = new float[6];
        float[] widths = new float[2];
        int[] colors = new int[2];
        int count = (int) (EMBERS * (0.35F + 0.65F * growth));
        for (int e = 0; e < count; e++) {
            float life = (frame.age * (0.006F + 0.008F * LoomGeometry.hash(e, 21)) + LoomGeometry.hash(e, 22)) % 1.0F;
            sample(trunk, 0.8F * LoomGeometry.hash(e, 23), base);
            float around = LoomGeometry.hash(e, 24) * 6.2831855F + life * 1.6F;
            float off = SIZE * (0.6F + life * (3.0F + 5.0F * LoomGeometry.hash(e, 25))) * (0.3F + 0.7F * grown);
            float size = 0.08F + 0.12F * LoomGeometry.hash(e, 26);
            line[0] = base[0] + cos(around) * off;
            line[1] = base[1] + life * 7.0F * SIZE;
            line[2] = base[2] + sin(around) * off;
            line[3] = line[0];
            line[4] = line[1] + size * 3.2F;
            line[5] = line[2];
            widths[0] = widths[1] = size;
            colors[0] = colors[1] = alpha(LoomGeometry.mix(frame.hot, 0xFFFFF0C0, 0.6F),
                    LoomGeometry.clamp(life * 6.0F) * (1.0F - life));
            strip(frame, line, widths, colors, false);
        }
    }

    /** Glowing cracks around the root, and faint waves running out over the ground. */
    private static void ground(Frame frame, float growth, float wild) {
        for (int c = 0; c < CRACKS; c++) {
            float angle = c * 6.2831855F / CRACKS + 0.5F * LoomGeometry.hash(c, 31);
            float reach = SIZE * (1.6F + 3.0F * LoomGeometry.hash(c, 32)) * (0.5F + 0.7F * growth) * (0.3F + 0.7F * wild);
            float px = 0.0F;
            float pz = 0.0F;
            for (int i = 1; i <= 6; i++) {
                float t = i / 6.0F;
                float way = angle + 0.75F * (LoomGeometry.hash(c * 7 + i, 33) - 0.5F);
                float nx = cos(way) * reach * t;
                float nz = sin(way) * reach * t;
                float beat = 0.7F + 0.3F * sin(frame.age * 0.16F - i);
                flat(frame, px, pz, nx, nz, 0.30F * (1.15F - t), 0.30F * (1.0F - t), 0.07F, alpha(frame.hot, 0.45F * beat));
                flat(frame, px, pz, nx, nz, 0.11F * (1.15F - t), 0.11F * (1.0F - t), 0.09F,
                        alpha(LoomGeometry.mix(frame.hot, 0xFFFFFFFF, 0.6F), beat));
                px = nx;
                pz = nz;
            }
        }
        for (int k = 0; k < 3; k++) {
            float t = (frame.age * 0.014F + k / 3.0F) % 1.0F;
            float r = 0.6F + t * SIZE * (3.0F + growth * 6.0F);
            int bright = alpha(frame.hot, 0.5F * (1.0F - t));
            int parts = 32;
            for (int i = 0; i < parts; i++) {
                float a = i * 6.2831855F / parts;
                float b = (i + 1) * 6.2831855F / parts;
                float in = r - 0.7F * Math.min(1.0F, r);
                spot(frame, cos(a) * in, 0.05F, sin(a) * in, frame.hot & 0xFFFFFF);
                spot(frame, cos(b) * in, 0.05F, sin(b) * in, frame.hot & 0xFFFFFF);
                spot(frame, cos(b) * r, 0.05F, sin(b) * r, bright);
                spot(frame, cos(a) * r, 0.05F, sin(a) * r, bright);
            }
        }
    }

    /** A strip lying on the ground. */
    private static void flat(Frame frame, float x1, float z1, float x2, float z2, float w1, float w2, float y, int color) {
        float dx = x2 - x1;
        float dz = z2 - z1;
        float length = Math.max(1.0e-4F, (float) Math.sqrt(dx * dx + dz * dz));
        float sx = -dz / length;
        float sz = dx / length;
        spot(frame, x1 - sx * w1, y, z1 - sz * w1, color);
        spot(frame, x1 + sx * w1, y, z1 + sz * w1, color);
        spot(frame, x2 + sx * w2, y, z2 + sz * w2, color);
        spot(frame, x2 - sx * w2, y, z2 - sz * w2, color);
    }

    /**
     * A strip through all the points that keeps its flat side towards the viewer.
     * A soft one is full in the middle and fades to nothing at both edges.
     */
    private static void strip(Frame frame, float[] line, float[] widths, int[] colors, boolean soft) {
        int last = line.length / 3 - 1;
        float ox = 0.0F;
        float oy = 0.0F;
        float oz = 0.0F;
        for (int i = 0; i <= last; i++) {
            int a = Math.max(0, i - 1) * 3;
            int b = Math.min(last, i + 1) * 3;
            int p = i * 3;
            float tx = line[b] - line[a];
            float ty = line[b + 1] - line[a + 1];
            float tz = line[b + 2] - line[a + 2];
            float ex = frame.camX - line[p];
            float ey = frame.camY - line[p + 1];
            float ez = frame.camZ - line[p + 2];
            float nx = ty * ez - tz * ey;
            float ny = tz * ex - tx * ez;
            float nz = tx * ey - ty * ex;
            float far = (float) Math.sqrt(ex * ex + ey * ey + ez * ez);
            // Up close the strands stay fine threads instead of turning into planks.
            float wide = soft ? widths[i] : Math.min(widths[i], 0.018F + 0.009F * far);
            float n = wide / Math.max(1.0e-4F, (float) Math.sqrt(nx * nx + ny * ny + nz * nz));
            nx *= n;
            ny *= n;
            nz *= n;
            if (i > 0 && (colors[i - 1] | colors[i]) >>> 24 != 0) {
                int q = p - 3;
                int c1 = colors[i - 1];
                int c2 = colors[i];
                if (soft) {
                    half(frame, line, q, p, -ox, -oy, -oz, -nx, -ny, -nz, c2, c1, c2 & 0xFFFFFF, c1 & 0xFFFFFF, true);
                    half(frame, line, q, p, ox, oy, oz, nx, ny, nz, c2, c1, c2 & 0xFFFFFF, c1 & 0xFFFFFF, false);
                } else if (far < 30.0F) {
                    // Close enough to see that it is round: white-hot along the middle, burning at the edges.
                    int m1 = LoomGeometry.mix(c1, c1 & 0xFF000000 | 0xFFE9B0, 0.7F);
                    int m2 = LoomGeometry.mix(c2, c2 & 0xFF000000 | 0xFFE9B0, 0.7F);
                    int e1 = LoomGeometry.mix(c1, c1 & 0xFF000000 | frame.hot & 0xFFFFFF, 0.75F);
                    int e2 = LoomGeometry.mix(c2, c2 & 0xFF000000 | frame.hot & 0xFFFFFF, 0.75F);
                    half(frame, line, q, p, -ox, -oy, -oz, -nx, -ny, -nz, m2, m1, e2, e1, true);
                    half(frame, line, q, p, ox, oy, oz, nx, ny, nz, m2, m1, e2, e1, false);
                } else {
                    spot(frame, line[q] - ox, line[q + 1] - oy, line[q + 2] - oz, c1);
                    spot(frame, line[q] + ox, line[q + 1] + oy, line[q + 2] + oz, c1);
                    spot(frame, line[p] + nx, line[p + 1] + ny, line[p + 2] + nz, c2);
                    spot(frame, line[p] - nx, line[p + 1] - ny, line[p + 2] - nz, c2);
                }
            }
            ox = nx;
            oy = ny;
            oz = nz;
        }
    }

    /**
     * From the middle of a strip to one of its edges. Both halves go the same way
     * round, because 26.3 shades the back of a face darker than its front.
     */
    private static void half(Frame frame, float[] line, int q, int p, float ox, float oy, float oz,
                             float nx, float ny, float nz, int mid2, int mid1, int edge2, int edge1, boolean left) {
        if (left) {
            spot(frame, line[p], line[p + 1], line[p + 2], mid2);
            spot(frame, line[p] + nx, line[p + 1] + ny, line[p + 2] + nz, edge2);
            spot(frame, line[q] + ox, line[q + 1] + oy, line[q + 2] + oz, edge1);
            spot(frame, line[q], line[q + 1], line[q + 2], mid1);
        } else {
            spot(frame, line[q], line[q + 1], line[q + 2], mid1);
            spot(frame, line[q] + ox, line[q + 1] + oy, line[q + 2] + oz, edge1);
            spot(frame, line[p] + nx, line[p + 1] + ny, line[p + 2] + nz, edge2);
            spot(frame, line[p], line[p + 1], line[p + 2], mid2);
        }
    }

    private static void spot(Frame frame, float x, float y, float z, int color) {
        Ink.vertex(frame.buffer, frame.pose, x, y, z, 0.5F, 0.5F, color);
    }

    /** The point a fraction of the way along a line; past its end the line carries on straight. */
    private static void sample(float[] line, float t, float[] into) {
        int steps = line.length / 3 - 1;
        float at = t * steps;
        int i = Math.max(0, Math.min(steps - 1, (int) at));
        float part = at - i;
        for (int axis = 0; axis < 3; axis++) {
            float a = line[i * 3 + axis];
            into[axis] = a + (line[i * 3 + 3 + axis] - a) * part;
        }
    }

    private static int alpha(int color, float alpha) {
        return color & 0xFFFFFF | (int) (LoomGeometry.clamp(alpha) * 255.0F) << 24;
    }

    private static float sin(float turn) {
        return SINES[(int) (turn * 651.8986F) & 4095];
    }

    private static float cos(float turn) {
        return SINES[(int) (turn * 651.8986F + 1024.0F) & 4095];
    }

    /** Smooth randomness between -1 and 1. */
    private static float noise(int seed, float x) {
        int i = (int) Math.floor(x);
        float part = x - i;
        part = part * part * (3.0F - 2.0F * part);
        float a = LoomGeometry.hash(i, seed);
        float b = LoomGeometry.hash(i + 1, seed);
        return (a + (b - a) * part) * 2.0F - 1.0F;
    }
}
