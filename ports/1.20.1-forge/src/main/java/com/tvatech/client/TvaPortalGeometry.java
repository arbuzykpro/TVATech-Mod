package com.tvatech.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.tvatech.entity.TvaPortalEntity;
import com.tvatech.system.TvaPortalStyle;

/**
 * Draws the TVA time door: a tall pane of molten light with a tunnel behind it.
 *
 * <p>The door is <b>one</b> mesh of concentric rounded rectangles that never
 * overlaps itself, drawn in two passes: the solid pane first, which must be
 * given a render type that writes depth or water and clouds behind the door
 * are painted over it, and then the glow around it, which must not. Stacked translucent sheets
 * get re-sorted by distance and flicker or cancel out depending on the viewing
 * angle; a single skin looks the same from everywhere. The pane is also
 * opaque, so it reads against sky, snow and darkness alike.</p>
 *
 * <p>Depth is faked per vertex: each point is traced from the camera through
 * the pane onto receding copies of the door frame, so the tunnel shifts as you
 * walk around it.</p>
 *
 * <p>Only {@link VertexConsumer} is used, so this file is identical in every
 * port. Render thread only: the mesh is built in reused scratch arrays.</p>
 */
public final class TvaPortalGeometry {

    private TvaPortalGeometry() {}

    private static final float TAU = (float) (Math.PI * 2.0);

    /** Points around the outline. */
    private static final int SEGMENTS = 112;
    /** Rings of the pane, as a fraction of the way from centre to edge. */
    private static final float[] PANE = {
            0.0F, 0.06F, 0.12F, 0.18F, 0.24F, 0.30F, 0.36F, 0.42F, 0.48F, 0.54F,
            0.60F, 0.66F, 0.72F, 0.78F, 0.83F, 0.875F, 0.91F, 0.94F, 0.965F, 0.985F, 1.0F
    };
    /** Rings of the halo, in blocks beyond the edge. */
    private static final float[] HALO = {0.015F, 0.04F, 0.08F, 0.13F, 0.20F, 0.30F};
    private static final int RINGS = PANE.length + HALO.length;

    private static final int TUNNEL_FRAMES = 6;
    private static final float FRAME_SPACING = 0.55F;
    private static final int EMBERS = 26;

    /** Never fully closed while it exists, so a door is visible from frame one. */
    private static final float MIN_PROGRESS = 0.05F;

    private static final float[] OUT_X = new float[SEGMENTS];
    private static final float[] OUT_Y = new float[SEGMENTS];
    private static final float[] NORMAL_X = new float[SEGMENTS];
    private static final float[] NORMAL_Y = new float[SEGMENTS];
    private static final float[] MESH_X = new float[RINGS * SEGMENTS];
    private static final float[] MESH_Y = new float[RINGS * SEGMENTS];
    private static final int[] MESH_COLOR = new int[RINGS * SEGMENTS];

    /** The door's outline and mood at one instant of its animation. */
    private static final class Shape {
        float halfW;
        float halfH;
        float corner;
        float alpha = 1.0F;
        /** Extra brightness, for the flash as the door snaps open. */
        float heat;
        float twist;
        float haloScale = 1.0F;
        /** Everything above this height (from the centre) is not painted yet. */
        float reveal = Float.MAX_VALUE;
    }

    /** Where the vertices go, and how door space maps onto the world. */
    private record Target(VertexConsumer buffer, PoseStack.Pose pose,
                          float cos, float sin, float centreY) {

        /** x runs along the door, y up from its centre, z out of its front. */
        void vertex(float x, float y, float z, int argb) {
            buffer.vertex(pose.pose(), x * cos + z * sin, centreY + y, z * cos - x * sin)
                    .color((argb >> 16) & 0xFF, (argb >> 8) & 0xFF, argb & 0xFF, argb >>> 24)
                    .uv(0.5F, 0.5F)
                    .overlayCoords(0, 10)
                    .uv2(240, 240)
                    // Straight up: entity shaders shade by normal, and a real
                    // one would darken the door depending on where it faces.
                    .normal(0.0F, 1.0F, 0.0F)
                    .endVertex();
        }
    }

    /**
     * @param age      ticks this door has existed for, driving the motion
     * @param grounded whether there is a floor to throw light on
     * @param camX     camera position relative to the door's foot, world axes
     * @param glow     false for the pane, true for the halo, embers and floor light
     */
    public static void render(VertexConsumer buffer, PoseStack.Pose pose, float yawDegrees, int rgb,
                              int openAnim, int closeAnim, int openTicks, int closeTicks,
                              byte phase, float phaseAge, float width, float height,
                              float age, boolean grounded, float camX, float camY, float camZ,
                              boolean glow) {
        boolean closing = phase == TvaPortalEntity.PHASE_CLOSING;
        float progress = 1.0F;
        if (closing) {
            progress = 1.0F - phaseAge / closeTicks;
            if (progress <= 0.0F) {
                return;
            }
        } else if (phase == TvaPortalEntity.PHASE_OPENING) {
            progress = phaseAge / openTicks;
        }
        progress = clamp(progress, MIN_PROGRESS, 1.0F);

        Shape shape = shape(closing ? closeAnim : openAnim, progress, width * 0.5F, height * 0.5F);

        float yaw = (float) Math.toRadians(yawDegrees);
        float cos = (float) Math.cos(yaw);
        float sin = (float) Math.sin(yaw);
        float centreY = height * 0.5F;
        Target target = new Target(buffer, pose, cos, sin, centreY);

        // The camera, in door space.
        float eyeX = camX * cos - camZ * sin;
        float eyeY = camY - centreY;
        float eyeZ = camX * sin + camZ * cos;

        // The two passes meet at the outermost ring of the pane.
        int edge = PANE.length - 1;
        int firstRing = glow ? edge : 0;
        int lastRing = glow ? RINGS - 1 : edge;
        outline(shape);
        buildMesh(shape, rgb, age, eyeX, eyeY, eyeZ, firstRing, lastRing);
        if (glow && grounded) {
            floorLight(target, shape, rgb, centreY, progress, age, camY > 0.0F);
        }
        emitMesh(target, eyeZ >= 0.0F, firstRing, lastRing);
        if (glow) {
            embers(target, shape, rgb, age, progress, eyeX, eyeY, eyeZ);
        }
    }

    // ------------------------------------------------------------------
    // Opening and closing
    // ------------------------------------------------------------------

    private static Shape shape(int anim, float p, float halfW, float halfH) {
        Shape s = new Shape();
        float ease = easeOut(p);
        s.heat = (1.0F - p) * (1.0F - p) * 0.8F;
        float w = 1.0F;
        float h = 1.0F;
        float round = 0.0F;
        switch (anim) {
            case TvaPortalStyle.SLIT -> {
                // A line of light shoots up, then is pulled open sideways.
                h = easeOut(clamp(p / 0.4F, 0.05F, 1.0F));
                w = Math.max(0.03F, smooth((p - 0.3F) / 0.7F));
            }
            case TvaPortalStyle.EXPAND -> {
                // The same, lying down: a bright seam that unfolds vertically.
                w = easeOut(clamp(p / 0.4F, 0.05F, 1.0F));
                h = Math.max(0.02F, smooth((p - 0.3F) / 0.7F));
            }
            case TvaPortalStyle.WIPE -> {
                // Painted from the floor up behind a white-hot edge.
                s.reveal = p >= 1.0F ? Float.MAX_VALUE : -halfH + (halfH * 2.0F + 0.3F) * smooth(p);
                s.heat = 0.0F;
            }
            case TvaPortalStyle.BLOOM -> {
                // Condenses out of a wide, soft glow.
                w = 1.35F - 0.35F * ease;
                h = 1.15F - 0.15F * ease;
                s.alpha = Math.max(0.15F, ease);
                s.haloScale = 1.0F + (1.0F - ease) * 3.0F;
            }
            case TvaPortalStyle.SPIRAL -> {
                w = ease;
                h = ease;
                round = 1.0F - ease;
                s.twist = (1.0F - ease) * 5.0F;
            }
            default -> {
                // IRIS: a round aperture that overshoots and squares itself off.
                float back = p - 1.0F;
                float s1 = 1.0F + 2.4F * back * back * back + 1.4F * back * back;
                w = clamp(s1, 0.04F, 1.1F);
                h = w;
                round = 1.0F - smooth(p);
                s.twist = (1.0F - ease) * 0.6F;
            }
        }
        s.halfW = halfW * w;
        s.halfH = halfH * h;
        // Rounder outlines tend towards a circle rather than a pill.
        s.halfH += (s.halfW - s.halfH) * round * 0.8F;
        float limit = Math.min(s.halfW, s.halfH);
        s.corner = limit * (0.24F + 0.76F * round);
        return s;
    }

    // ------------------------------------------------------------------
    // The door itself
    // ------------------------------------------------------------------

    /** Walks the rounded rectangle at even spacing, counter-clockwise. */
    private static void outline(Shape s) {
        float straightX = s.halfW - s.corner;
        float straightY = s.halfH - s.corner;
        float arc = s.corner * TAU / 4.0F;
        float total = 4.0F * (straightX + straightY + arc);
        for (int i = 0; i < SEGMENTS; i++) {
            float d = total * i / SEGMENTS;
            float quarter = total / 4.0F;
            // Two different kinds of quarter: starting mid-side, going round a corner.
            int q = Math.min(3, (int) (d / quarter));
            float along = d - q * quarter;
            boolean fromSide = (q & 1) == 0;
            float first = fromSide ? straightY : straightX;
            float second = fromSide ? straightX : straightY;
            float px;
            float py;
            float nx;
            float ny;
            if (along < first) {
                px = second + s.corner;
                py = along;
                nx = 1.0F;
                ny = 0.0F;
            } else if (along < first + arc) {
                float a = (along - first) / Math.max(arc, 1.0E-5F) * TAU / 4.0F;
                nx = (float) Math.cos(a);
                ny = (float) Math.sin(a);
                px = second + s.corner * nx;
                py = first + s.corner * ny;
            } else {
                px = second - (along - first - arc);
                py = first + s.corner;
                nx = 0.0F;
                ny = 1.0F;
            }
            // Turn that quarter into place.
            switch (q) {
                case 0 -> set(i, px, py, nx, ny);
                case 1 -> set(i, -py, px, -ny, nx);
                case 2 -> set(i, -px, -py, -nx, -ny);
                default -> set(i, py, -px, ny, -nx);
            }
        }
    }

    private static void set(int i, float x, float y, float nx, float ny) {
        OUT_X[i] = x;
        OUT_Y[i] = y;
        NORMAL_X[i] = nx;
        NORMAL_Y[i] = ny;
    }

    private static void buildMesh(Shape s, int rgb, float age,
                                  float eyeX, float eyeY, float eyeZ,
                                  int firstRing, int lastRing) {
        float twistCos = (float) Math.cos(s.twist);
        float twistSin = (float) Math.sin(s.twist);
        float eyeDistance = Math.max(0.35F, Math.abs(eyeZ));
        float pulse = 0.94F + 0.06F * sin(age * 0.13F);
        // Keeps the liquid edge from swallowing a door that is still a sliver.
        float ripple = Math.min(1.0F, Math.min(s.halfW, s.halfH) / 0.4F) * 0.012F;

        for (int i = 0; i < SEGMENTS; i++) {
            float turn = TAU * i / SEGMENTS;
            float wobble = ripple * (sin(turn * 5.0F + age * 0.11F)
                    + 0.7F * sin(turn * 9.0F - age * 0.16F)
                    + 0.5F * sin(turn * 14.0F + age * 0.23F));
            for (int ring = firstRing; ring <= lastRing; ring++) {
                boolean pane = ring < PANE.length;
                float scale = pane ? PANE[ring] : 1.0F;
                float beyond = pane ? 0.0F : HALO[ring - PANE.length] * s.haloScale;
                float push = wobble * scale * scale * scale + beyond;
                float x = OUT_X[i] * scale + NORMAL_X[i] * push;
                float y = OUT_Y[i] * scale + NORMAL_Y[i] * push;

                int color = pane
                        ? paneColor(s, rgb, age, pulse, x, y, scale, eyeX, eyeY, eyeDistance)
                        : haloColor(s, rgb, pulse, turn, age, beyond / s.haloScale);
                color = applyReveal(s, rgb, y, color);

                int at = ring * SEGMENTS + i;
                MESH_X[at] = x * twistCos - y * twistSin;
                MESH_Y[at] = x * twistSin + y * twistCos;
                MESH_COLOR[at] = color;
            }
        }
    }

    private static int paneColor(Shape s, int rgb, float age, float pulse, float x, float y,
                                 float scale, float eyeX, float eyeY, float eyeDistance) {
        // How far the line of sight slides sideways per block of depth.
        float slideX = clamp((x - eyeX) / eyeDistance, -1.3F, 1.3F);
        float slideY = clamp((y - eyeY) / eyeDistance, -1.3F, 1.3F);

        // Copies of the frame, travelling away down the tunnel.
        float frames = 0.0F;
        float travel = age * 0.022F;
        travel -= (float) Math.floor(travel);
        for (int i = 0; i < TUNNEL_FRAMES; i++) {
            float depth = (i + travel) * FRAME_SPACING;
            float d = distance(x + slideX * depth, y + slideY * depth,
                    s.halfW * 0.95F, s.halfH * 0.95F, s.corner) / 0.04F;
            float fade = Math.min(1.0F, depth * 2.5F)
                    * (1.0F - depth / (TUNNEL_FRAMES * FRAME_SPACING));
            frames += fade * (float) Math.exp(-d * d);
        }

        // Slow molten currents, one near the surface and one deep inside.
        float near = current(x + slideX * 0.25F, y + slideY * 0.25F, age);
        float deep = current((x + slideX * 1.4F) * 0.7F + 3.0F, (y + slideY * 1.4F) * 0.7F, age * 0.6F);

        // The light at the far end.
        float farX = (x + slideX * 3.2F) / 1.1F;
        float farY = (y + slideY * 3.2F) / 1.7F;
        float core = (float) Math.exp(-(farX * farX + farY * farY));

        float rim = smooth((scale - 0.90F) / 0.08F);
        float inner = scale * scale * scale * scale * 0.14F;
        float light = (0.02F + 0.20F * near + 0.16F * deep + 0.48F * frames
                + 0.50F * core + inner) * pulse;
        light = Math.max(light, rim * 1.12F) + s.heat;
        return shade(rgb, light, s.alpha);
    }

    private static int haloColor(Shape s, int rgb, float pulse, float turn, float age, float beyond) {
        float reach = HALO[HALO.length - 1];
        float left = 1.0F - beyond / reach;
        float flicker = 0.85F + 0.15F * sin(turn * 7.0F - age * 0.19F);
        float hot = (float) Math.exp(-beyond / 0.03F);
        return shade(rgb, 0.55F + 0.55F * hot,
                (0.62F * left * left * flicker + 0.35F * hot) * pulse * s.alpha);
    }

    /** Hides what the wipe has not reached yet and heats up its edge. */
    private static int applyReveal(Shape s, int rgb, float y, int color) {
        if (s.reveal == Float.MAX_VALUE) {
            return color;
        }
        float below = s.reveal - y;
        float shown = clamp(below / 0.10F, 0.0F, 1.0F);
        float edge = shown * (1.0F - clamp((below - 0.10F) / 0.22F, 0.0F, 1.0F));
        int alpha = (int) ((color >>> 24) * shown);
        return lerpColor(color, shade(rgb, 1.3F, 1.0F), edge) & 0xFFFFFF | alpha << 24;
    }

    private static void emitMesh(Target target, boolean fromFront, int firstRing, int lastRing) {
        for (int ring = firstRing; ring < lastRing; ring++) {
            for (int i = 0; i < SEGMENTS; i++) {
                int next = (i + 1) % SEGMENTS;
                int a = ring * SEGMENTS + i;
                int b = (ring + 1) * SEGMENTS + i;
                int c = (ring + 1) * SEGMENTS + next;
                int d = ring * SEGMENTS + next;
                if ((MESH_COLOR[a] | MESH_COLOR[b] | MESH_COLOR[c] | MESH_COLOR[d]) >>> 24 == 0) {
                    continue;
                }
                // Always wound towards the viewer: 26.x lights back faces separately.
                mesh(target, a);
                mesh(target, fromFront ? b : d);
                mesh(target, c);
                mesh(target, fromFront ? d : b);
            }
        }
    }

    private static void mesh(Target target, int at) {
        target.vertex(MESH_X[at], MESH_Y[at], 0.0F, MESH_COLOR[at]);
    }

    // ------------------------------------------------------------------
    // Surroundings
    // ------------------------------------------------------------------

    /** Light spilling out of the door over the floor on both sides. */
    private static void floorLight(Target target, Shape s, int rgb, float centreY,
                                   float progress, float age, boolean fromAbove) {
        final int columns = 12;
        final int rows = 6;
        float reach = 1.5F;
        float strength = 0.42F * progress * s.alpha * (0.92F + 0.08F * sin(age * 0.13F));
        float y = 0.02F - centreY;
        for (int side = -1; side <= 1; side += 2) {
            boolean flip = side > 0 != fromAbove;
            for (int row = 0; row < rows; row++) {
                float r0 = row / (float) rows;
                float r1 = (row + 1) / (float) rows;
                for (int column = 0; column < columns; column++) {
                    float c0 = column * 2.0F / columns - 1.0F;
                    float c1 = (column + 1) * 2.0F / columns - 1.0F;
                    floorVertex(target, s, rgb, strength, y, side * reach, flip ? c1 : c0, r0);
                    floorVertex(target, s, rgb, strength, y, side * reach, flip ? c1 : c0, r1);
                    floorVertex(target, s, rgb, strength, y, side * reach, flip ? c0 : c1, r1);
                    floorVertex(target, s, rgb, strength, y, side * reach, flip ? c0 : c1, r0);
                }
            }
        }
    }

    private static void floorVertex(Target target, Shape s, int rgb, float strength,
                                    float y, float reach, float across, float out) {
        float half = s.halfW * (1.15F + 0.75F * out);
        float falloff = (1.0F - out) * (1.0F - out) * (1.0F - across * across);
        target.vertex(across * half, y, 0.03F * Math.signum(reach) + reach * out,
                shade(rgb, 0.6F + 0.3F * (1.0F - out), strength * falloff));
    }

    /** Sparks shed by the rim, drifting up and away. */
    private static void embers(Target target, Shape s, int rgb, float age, float progress,
                               float eyeX, float eyeY, float eyeZ) {
        for (int i = 0; i < EMBERS; i++) {
            float span = 24.0F + 30.0F * hash(i, 1);
            float cycle = age / span + hash(i, 2);
            int lap = (int) Math.floor(cycle);
            float life = cycle - lap;
            int seed = i * 31 + lap * 17;
            int at = (int) (hash(seed, 3) * SEGMENTS) % SEGMENTS;
            float side = hash(seed, 4) < 0.5F ? -1.0F : 1.0F;
            float drift = life * (0.18F + 0.35F * hash(seed, 5));
            float x = OUT_X[at] + NORMAL_X[at] * drift + 0.05F * sin(age * 0.15F + i);
            float y = OUT_Y[at] + NORMAL_Y[at] * drift * 0.6F + life * life * 0.5F;
            float z = side * (0.04F + life * (0.1F + 0.45F * hash(seed, 6)));
            if (y > s.reveal) {
                continue;
            }
            float size = (0.012F + 0.022F * hash(seed, 7)) * (1.0F - life * 0.7F);
            float alpha = Math.min(1.0F, life * 8.0F) * (1.0F - life) * progress;
            ember(target, x, y, z, size, shade(rgb, 1.15F - life * 0.6F, alpha), eyeX, eyeY, eyeZ);
        }
    }

    /** A small diamond turned to face the camera. */
    private static void ember(Target target, float x, float y, float z, float size, int color,
                              float eyeX, float eyeY, float eyeZ) {
        float vx = eyeX - x;
        float vy = eyeY - y;
        float vz = eyeZ - z;
        float flat = (float) Math.sqrt(vx * vx + vz * vz);
        float length = (float) Math.sqrt(flat * flat + vy * vy);
        if (flat < 0.01F) {
            return;
        }
        float rightX = vz / flat * size;
        float rightZ = -vx / flat * size;
        float upX = -vx * vy / (flat * length) * size;
        float upY = flat / length * size;
        float upZ = -vz * vy / (flat * length) * size;
        target.vertex(x - upX, y - upY, z - upZ, color);
        target.vertex(x + rightX, y, z + rightZ, color);
        target.vertex(x + upX, y + upY, z + upZ, color);
        target.vertex(x - rightX, y, z - rightZ, color);
    }

    // ------------------------------------------------------------------
    // Maths
    // ------------------------------------------------------------------

    /** Ember-dark at 0, the door's own colour around 0.55, white-hot past 1. */
    private static int shade(int rgb, float light, float alpha) {
        int a = (int) (clamp(alpha, 0.0F, 1.0F) * 255.0F);
        int color;
        if (light < 0.55F) {
            color = lerpColor(scale(rgb, 0.28F), rgb, light / 0.55F);
        } else {
            color = lerpColor(rgb, 0xFFFFFF, clamp((light - 0.55F) / 0.65F, 0.0F, 1.0F) * 0.92F);
        }
        return color & 0xFFFFFF | a << 24;
    }

    private static int scale(int rgb, float by) {
        return lerpColor(0, rgb, by);
    }

    private static int lerpColor(int from, int to, float t) {
        float k = clamp(t, 0.0F, 1.0F);
        int r = Math.round(((from >> 16) & 0xFF) * (1.0F - k) + ((to >> 16) & 0xFF) * k);
        int g = Math.round(((from >> 8) & 0xFF) * (1.0F - k) + ((to >> 8) & 0xFF) * k);
        int b = Math.round((from & 0xFF) * (1.0F - k) + (to & 0xFF) * k);
        return r << 16 | g << 8 | b;
    }

    /** Domain-warped sines: cheap, seamless, and it folds like hot liquid. */
    private static float current(float x, float y, float age) {
        float t = age * 0.045F;
        float wx = x + 0.35F * sin(y * 2.3F + t) + 0.18F * sin(y * 5.1F - t * 1.7F);
        float wy = y + 0.35F * sin(x * 2.9F - t * 0.8F) + 0.18F * sin(x * 4.7F + t * 1.3F);
        float v = sin(wx * 3.1F + t * 1.2F) + sin(wy * 2.6F - t)
                + sin((wx + wy) * 2.2F + t * 0.7F);
        float n = 0.5F + v / 6.0F;
        return n * n * 1.6F;
    }

    /** Signed distance to a rounded rectangle centred on the origin. */
    private static float distance(float x, float y, float halfW, float halfH, float corner) {
        float qx = Math.abs(x) - halfW + corner;
        float qy = Math.abs(y) - halfH + corner;
        float ox = Math.max(qx, 0.0F);
        float oy = Math.max(qy, 0.0F);
        return (float) Math.sqrt(ox * ox + oy * oy) + Math.min(Math.max(qx, qy), 0.0F) - corner;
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

    private static float easeOut(float p) {
        float q = 1.0F - p;
        return 1.0F - q * q * q;
    }

    private static float smooth(float value) {
        float t = clamp(value, 0.0F, 1.0F);
        return t * t * (3.0F - 2.0F * t);
    }

    private static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }
}
