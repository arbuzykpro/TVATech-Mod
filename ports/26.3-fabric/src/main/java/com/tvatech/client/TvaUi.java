package com.tvatech.client;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

/**
 * The look shared by every TVA screen: a brass-trimmed case around an old CRT.
 *
 * <p>Drawing only. Screens keep their own layout and hit testing, so nothing
 * here can move a button.</p>
 */
final class TvaUi {

    /** A phosphor colour and the case it is built into. */
    record Theme(int caseTop, int caseBottom, int caseLight, int caseDark, int trim, int trimDark,
                 int glassTop, int glassBottom, int edge, int text, int dim, int bright,
                 int button, int buttonLow, int hover, int hoverLow) {}

    /** Walnut, brass and amber: the TemPad and the reset charge. */
    static final Theme AMBER = new Theme(
            0xFF6B4220, 0xFF2E190B, 0xFFA06F3E, 0xFF140A04, 0xFFE0AC4A, 0xFF7A5218,
            0xFF3A1D08, 0xFF1A0B03, 0xFFD8862F, 0xFFFFCE93, 0xFFB98A55, 0xFFFFB04A,
            0xFF4E2D12, 0xFF2E190A, 0xFF9A561A, 0xFF5E3210);

    /** Steel and teal: the Mobius Mobile. */
    static final Theme TEAL = new Theme(
            0xFF566375, 0xFF1D232D, 0xFF93A3B5, 0xFF0A0D12, 0xFFE0AC4A, 0xFF7A5218,
            0xFF06332F, 0xFF021514, 0xFF23A698, 0xFFB4F5E8, 0xFF5FA89E, 0xFF55F0D6,
            0xFF0E4641, 0xFF072724, 0xFF178A7D, 0xFF0C544C);

    /** How long the tube takes to warm up when a screen opens. */
    private static final long POWER_ON_MS = 260;
    /** A gap shorter than this is the server refreshing a screen, not opening one. */
    private static final long REOPEN_MS = 250;

    private static long poweredAt;
    private static long lastDrawn;

    private TvaUi() {}

    /** 0..1, over and over, once every {@code millis}. */
    static float cycle(long millis) {
        return System.currentTimeMillis() % millis / (float) millis;
    }

    /** 0..1 and smoothly back, once every {@code millis}. */
    static float pulse(long millis) {
        return 0.5F - 0.5F * (float) Math.cos(cycle(millis) * Math.PI * 2.0);
    }

    static int alpha(int color, float alpha) {
        return Math.round(Math.max(0.0F, Math.min(1.0F, alpha)) * 255.0F) << 24 | color & 0xFFFFFF;
    }

    static void frame(GuiGraphicsExtractor g, int x, int y, int w, int h, int color) {
        g.fill(x, y, x + w, y + 1, color);
        g.fill(x, y + h - 1, x + w, y + h, color);
        g.fill(x, y + 1, x + 1, y + h - 1, color);
        g.fill(x + w - 1, y + 1, x + w, y + h - 1, color);
    }

    /** The case: rounded, lit from above, trimmed in brass and screwed shut. */
    static void shell(GuiGraphicsExtractor g, Theme t, int x, int y, int w, int h) {
        for (int i = 4; i >= 1; i--) {
            g.fill(x - i + 2, y - i + 4, x + w + i - 2, y + h + i, 0x18000000);
        }
        // Rounded corners: each step in from the edge is a little taller.
        g.fillGradient(x + 3, y, x + w - 3, y + h, t.caseTop(), t.caseBottom());
        g.fillGradient(x + 1, y + 1, x + 3, y + h - 1, t.caseTop(), t.caseBottom());
        g.fillGradient(x + w - 3, y + 1, x + w - 1, y + h - 1, t.caseTop(), t.caseBottom());
        g.fillGradient(x, y + 3, x + 1, y + h - 3, t.caseLight(), t.caseBottom());
        g.fill(x + w - 1, y + 3, x + w, y + h - 3, t.caseDark());
        g.fill(x + 3, y, x + w - 3, y + 1, t.caseLight());
        g.fill(x + 3, y + h - 1, x + w - 3, y + h, t.caseDark());
        g.fill(x + 1, y + h - 3, x + 3, y + h - 1, t.caseDark());
        g.fill(x + w - 3, y + h - 3, x + w - 1, y + h - 1, t.caseDark());
        for (int corner = 0; corner < 4; corner++) {
            int sx = corner % 2 == 0 ? x + 3 : x + w - 5;
            int sy = corner < 2 ? y + 3 : y + h - 5;
            g.fill(sx, sy, sx + 2, sy + 2, t.trimDark());
            g.fill(sx, sy, sx + 1, sy + 1, t.trim());
        }
    }

    /** The glass: a brass bezel, glowing phosphor, scanlines and a slow sweep. */
    static void glass(GuiGraphicsExtractor g, Theme t, int x, int y, int w, int h) {
        frame(g, x - 2, y - 2, w + 4, h + 4, t.trimDark());
        g.fill(x - 1, y - 2, x + w + 1, y - 1, t.trim());
        frame(g, x - 1, y - 1, w + 2, h + 2, 0xFF060302);
        g.fillGradient(x, y, x + w, y + h, t.glassTop(), t.glassBottom());

        for (int line = y + 1; line < y + h; line += 2) {
            g.fill(x, line, x + w, line + 1, 0x16000000);
        }
        // The tube is darker towards its edges.
        for (int i = 0; i < 6; i++) {
            int shade = (6 - i) * 7 << 24;
            g.fill(x + i, y, x + i + 1, y + h, shade);
            g.fill(x + w - i - 1, y, x + w - i, y + h, shade);
        }
        int sweep = y + Math.round(cycle(5200) * (h + 24)) - 24;
        int top = Math.max(y, sweep);
        int bottom = Math.min(y + h, sweep + 24);
        if (bottom > top) {
            g.fillGradient(x, top, x + w, bottom, alpha(t.edge(), 0.0F), alpha(t.edge(), 0.13F));
        }
        frame(g, x, y, w, h, alpha(t.edge(), 0.55F));
        // Bright corner brackets.
        for (int corner = 0; corner < 4; corner++) {
            boolean left = corner % 2 == 0;
            boolean up = corner < 2;
            int cx = left ? x : x + w;
            int cy = up ? y : y + h;
            g.fill(left ? cx : cx - 7, up ? cy : cy - 1, left ? cx + 7 : cx, up ? cy + 1 : cy, t.bright());
            g.fill(left ? cx : cx - 1, up ? cy : cy - 7, left ? cx + 1 : cx, up ? cy + 7 : cy, t.bright());
        }
    }

    /** A running clock, the title, and the Sacred Timeline ticking along under them. */
    static void title(GuiGraphicsExtractor g, Font font, Theme t, Component title, int x, int y, int w) {
        g.fill(x + 1, y - 1, x + 8, y + 8, t.bright());
        g.fill(x, y, x + 9, y + 7, t.bright());
        g.fill(x + 1, y, x + 8, y + 7, t.glassBottom());
        int hand = (int) (cycle(4000) * 8.0F);
        g.fill(x + 4, y + 1, x + 5, y + 4, t.text());
        for (int i = 0; i < 3; i++) {
            double angle = hand / 8.0 * Math.PI * 2.0;
            int hx = x + 4 + (int) Math.round(Math.sin(angle) * i);
            int hy = y + 3 - (int) Math.round(Math.cos(angle) * i);
            g.fill(hx, hy, hx + 1, hy + 1, t.bright());
        }
        g.text(font, title, x + 13, y, t.bright(), false);

        int lineY = y + 11;
        g.fill(x, lineY, x + w, lineY + 1, alpha(t.edge(), 0.45F));
        int head = x + Math.round(cycle(2600) * (w + 30));
        for (int i = 0; i < 30; i++) {
            int px = head - i;
            if (px >= x && px < x + w) {
                g.fill(px, lineY, px + 1, lineY + 1, alpha(t.text(), 1.0F - i / 30.0F));
            }
        }
    }

    /** A sunken read-out. */
    static void panel(GuiGraphicsExtractor g, Theme t, int x, int y, int w, int h) {
        g.fill(x, y, x + w, y + h, 0x70000000);
        frame(g, x, y, w, h, alpha(t.edge(), 0.4F));
        g.fill(x, y, x + 2, y + h, t.edge());
    }

    /** A push button. {@code lit} marks the choice that is currently on. */
    static void button(GuiGraphicsExtractor g, Font font, Theme t, int x, int y, int w, int h,
                       Component label, boolean hover, boolean enabled, boolean lit) {
        if (!enabled) {
            g.fill(x, y, x + w, y + h, 0x50000000);
            frame(g, x, y, w, h, alpha(t.dim(), 0.35F));
            label(g, font, label, x, y, w, h, alpha(t.dim(), 0.6F));
            return;
        }
        boolean on = hover || lit;
        if (hover) {
            frame(g, x - 1, y - 1, w + 2, h + 2, alpha(t.bright(), 0.25F + 0.35F * pulse(900)));
        }
        g.fillGradient(x, y, x + w, y + h, on ? t.hover() : t.button(), on ? t.hoverLow() : t.buttonLow());
        frame(g, x, y, w, h, on ? t.bright() : t.edge());
        g.fill(x + 1, y + 1, x + w - 1, y + 2, alpha(t.text(), on ? 0.45F : 0.2F));
        g.fill(x + 1, y + h - 2, x + w - 1, y + h - 1, 0x50000000);
        label(g, font, label, x, y, w, h, hover ? 0xFFFFFFFF : lit ? t.bright() : t.text());
    }

    private static void label(GuiGraphicsExtractor g, Font font, Component label,
                              int x, int y, int w, int h, int color) {
        g.text(font, label, x + (w - font.width(label) + 1) / 2, y + (h - 8) / 2, color, false);
    }

    /** A segmented meter; the last lit segment breathes. */
    static void meter(GuiGraphicsExtractor g, Theme t, int x, int y, int w, int h, float amount) {
        g.fill(x, y, x + w, y + h, 0x90000000);
        frame(g, x, y, w, h, alpha(t.edge(), 0.6F));
        int segments = (w - 2) / 4;
        int lit = Math.round(Math.max(0.0F, Math.min(1.0F, amount)) * segments);
        for (int i = 0; i < segments; i++) {
            int color = i >= lit ? alpha(t.dim(), 0.18F)
                    : i == lit - 1 ? alpha(t.text(), 0.55F + 0.45F * pulse(1100)) : t.bright();
            g.fill(x + 2 + i * 4, y + 2, x + 5 + i * 4, y + h - 2, color);
        }
    }

    /**
     * The tube warming up: the picture opens out from a bright line.
     *
     * <p>Call it last, over the finished screen. A screen replaced by a fresh
     * copy of itself keeps running instead of switching on again.</p>
     */
    static void powerOn(GuiGraphicsExtractor g, Theme t, int x, int y, int w, int h) {
        long now = System.currentTimeMillis();
        if (now - lastDrawn > REOPEN_MS) {
            poweredAt = now;
        }
        lastDrawn = now;
        float p = (now - poweredAt) / (float) POWER_ON_MS;
        if (p >= 1.0F) {
            return;
        }
        float open = 1.0F - (1.0F - p) * (1.0F - p) * (1.0F - p);
        int cover = Math.round(h / 2.0F * (1.0F - open));
        g.fill(x, y, x + w, y + cover, 0xFF050301);
        g.fill(x, y + h - cover, x + w, y + h, 0xFF050301);
        g.fill(x, y + cover, x + w, y + cover + 1, t.text());
        g.fill(x, y + h - cover - 1, x + w, y + h - cover, t.text());
        g.fill(x, y + cover, x + w, y + h - cover, alpha(t.text(), 0.55F * (1.0F - open)));
    }
}
