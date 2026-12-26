package com.tvatech.client;

import com.tvatech.system.TvaPortalStyle;
import com.tvatech.system.TvaPortalStyle.Look;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * The TemPad's PORTAL page: colours and animations of this player's doorways.
 *
 * <p>Every change is handed to {@code save} at once, so there is no confirm
 * button to forget. A small door in the corner plays the current choice.</p>
 */
final class PortalPage {

    private static final int[] SWATCHES = {
            0xFFA23A, 0xFF7A1A, 0xFF2A18, 0xFF3D8B, 0xC13CFF, 0x7A4DFF, 0x3D6BFF, 0x2FB4FF,
            0x25E6E0, 0x1FE08A, 0x4DDC2A, 0xB6F02A, 0xFFE23A, 0xF2D3A0, 0xE8F0FF, 0x8A93A6
    };
    private static final int SWATCH = 13;
    private static final int SWATCH_STEP = 16;
    private static final int DOOR_W = 44;
    private static final int DOOR_H = 70;
    private static final int BUTTON_H = 14;
    private static final int SMALL = 12;
    private static final int TICK_STEP = 2;

    /** Something clickable. Rebuilt every frame, so drawing and clicks agree. */
    private record Spot(int x, int y, int w, int h, String label, boolean lit, Runnable action) {
        boolean contains(int mx, int my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    private final Font font;
    private final Consumer<Look> save;
    private final BiConsumer<Look, Boolean> test;
    private final Runnable back;
    private final Look defaults;
    private final EditBox hexBox;
    private final long openedAt = System.currentTimeMillis();

    private Look look;
    private boolean cell;
    /** True while the box is being filled in by us rather than typed into. */
    private boolean filling;

    private int x;
    private int y;
    private int w;

    /**
     * @param save called with the whole look after every change
     * @param test called to open a harmless door in the world; true for a cell
     */
    PortalPage(Font font, Look look, Look defaults, boolean cell, Consumer<Look> save,
               BiConsumer<Look, Boolean> test, Runnable back) {
        this.font = font;
        this.look = look;
        this.defaults = defaults;
        this.cell = cell;
        this.save = save;
        this.test = test;
        this.back = back;
        this.hexBox = new EditBox(font, 0, 0, 52, SMALL, Component.literal("hex"));
        this.hexBox.setMaxLength(7);
        this.hexBox.setFocused(true);
        this.hexBox.setCanLoseFocus(false);
        this.hexBox.setResponder(this::typed);
        fillHex();
    }

    EditBox hexBox() {
        return hexBox;
    }

    void layout(int left, int top, int width) {
        x = left;
        y = top;
        w = width;
        hexBox.setX(x + 78);
        hexBox.setY(y + 53);
    }

    // ------------------------------------------------------------------
    // Changing things
    // ------------------------------------------------------------------

    private void change(Look next) {
        look = next;
        save.accept(next);
    }

    private void typed(String text) {
        int rgb = TvaPortalStyle.parseColor(text, -1);
        hexBox.setTextColor(rgb >= 0 ? TempadMenuScreen.TEXT : 0xFFE06050);
        if (!filling && rgb >= 0 && rgb != look.color(cell)) {
            change(look.withColor(cell, rgb));
        }
    }

    private void fillHex() {
        filling = true;
        hexBox.setValue(TvaPortalStyle.hex(look.color(cell)));
        filling = false;
    }

    private void pick(int rgb) {
        change(look.withColor(cell, rgb));
        fillHex();
    }

    private void showCell(boolean value) {
        cell = value;
        fillHex();
    }

    private void stepAnim(boolean open, int by) {
        int count = TvaPortalStyle.ANIMATIONS.length;
        change(open
                ? look.withOpen(Math.floorMod(look.openAnim() + by, count), look.openTicks())
                : look.withClose(Math.floorMod(look.closeAnim() + by, count), look.closeTicks()));
    }

    private void stepTicks(boolean open, int by) {
        change(open ? look.withOpen(look.openAnim(), look.openTicks() + by)
                : look.withClose(look.closeAnim(), look.closeTicks() + by));
    }

    // ------------------------------------------------------------------
    // Layout and input
    // ------------------------------------------------------------------

    private List<Spot> spots() {
        List<Spot> spots = new ArrayList<>();
        int half = (w - 4) / 2;
        spots.add(new Spot(x, y, half, BUTTON_H, "PORTAL COLOR", !cell, () -> showCell(false)));
        spots.add(new Spot(x + half + 4, y, half, BUTTON_H, "CELL COLOR", cell, () -> showCell(true)));
        motionRow(spots, y + 93, true);
        motionRow(spots, y + 110, false);
        int bottom = y + 137;
        spots.add(new Spot(x, bottom, half, BUTTON_H, "RESET", false, () -> {
            change(defaults);
            fillHex();
        }));
        spots.add(new Spot(x + half + 4, bottom, half, BUTTON_H, "TEST DOOR", false,
                () -> test.accept(look, cell)));
        spots.add(new Spot(x, bottom + BUTTON_H + 4, w, BUTTON_H, "BACK", false, back));
        return spots;
    }

    private void motionRow(List<Spot> spots, int rowY, boolean open) {
        spots.add(new Spot(x + 34, rowY, SMALL, BUTTON_H, "<", false, () -> stepAnim(open, -1)));
        spots.add(new Spot(x + 92, rowY, SMALL, BUTTON_H, ">", false, () -> stepAnim(open, 1)));
        spots.add(new Spot(x + 116, rowY, SMALL, BUTTON_H, "-", false, () -> stepTicks(open, -TICK_STEP)));
        spots.add(new Spot(x + w - SMALL, rowY, SMALL, BUTTON_H, "+", false, () -> stepTicks(open, TICK_STEP)));
    }

    private int swatchX(int index) {
        return x + 50 + index % 8 * SWATCH_STEP;
    }

    private int swatchY(int index) {
        return y + 19 + index / 8 * SWATCH_STEP;
    }

    boolean click(int mx, int my) {
        for (int i = 0; i < SWATCHES.length; i++) {
            if (over(mx, my, swatchX(i), swatchY(i), SWATCH, SWATCH)) {
                pick(SWATCHES[i]);
                return true;
            }
        }
        for (Spot spot : spots()) {
            if (spot.contains(mx, my)) {
                spot.action().run();
                return true;
            }
        }
        return false;
    }

    private static boolean over(int mx, int my, int left, int top, int width, int height) {
        return mx >= left && mx < left + width && my >= top && my < top + height;
    }

    // ------------------------------------------------------------------
    // Drawing
    // ------------------------------------------------------------------

    void draw(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        drawDoor(graphics, x, y + 19);

        int current = look.color(cell);
        for (int i = 0; i < SWATCHES.length; i++) {
            int sx = swatchX(i);
            int sy = swatchY(i);
            graphics.fill(sx, sy, sx + SWATCH, sy + SWATCH, 0xFF000000 | SWATCHES[i]);
            graphics.fill(sx, sy, sx + SWATCH, sy + 2, 0x50FFFFFF);
            graphics.fill(sx, sy + SWATCH - 2, sx + SWATCH, sy + SWATCH, 0x50000000);
            boolean hover = over(mouseX, mouseY, sx, sy, SWATCH, SWATCH);
            if (hover || SWATCHES[i] == current) {
                graphics.outline(sx - 1, sy - 1, SWATCH + 2, SWATCH + 2, 0xFFFFFFFF);
            }
        }

        graphics.text(font, "HEX", x + 50, y + 55, TempadMenuScreen.TEXT_DIM, false);
        hexBox.extractWidgetRenderState(graphics, mouseX, mouseY, partialTick);
        graphics.fill(x + 134, y + 53, x + 175, y + 53 + SMALL, 0xFF000000 | current);
        graphics.text(font, "Only your own", x + 50, y + 70, TempadMenuScreen.TEXT_DIM, false);
        graphics.text(font, "portals change.", x + 50, y + 80, TempadMenuScreen.TEXT_DIM, false);

        drawMotion(graphics, y + 93, "OPEN", look.openAnim(), look.openTicks());
        drawMotion(graphics, y + 110, "CLOSE", look.closeAnim(), look.closeTicks());

        for (Spot spot : spots()) {
            TvaUi.button(graphics, font, TvaUi.AMBER, spot.x(), spot.y(), spot.w(), spot.h(),
                    Component.literal(spot.label()), spot.contains(mouseX, mouseY), true, spot.lit());
        }
    }

    private void drawMotion(GuiGraphicsExtractor graphics, int rowY, String label, int anim, int ticks) {
        graphics.text(font, label, x, rowY + 3, TempadMenuScreen.TEXT_DIM, false);
        String name = TvaPortalStyle.animName(anim).toUpperCase(java.util.Locale.ROOT);
        graphics.text(font, name, x + 69 - font.width(name) / 2, rowY + 3, TempadMenuScreen.AMBER, false);
        String seconds = String.format(java.util.Locale.ROOT, "%.1fs", ticks / 20.0F);
        int middle = (x + 116 + SMALL + x + w - SMALL) / 2;
        graphics.text(font, seconds, middle - font.width(seconds) / 2, rowY + 3,
                TempadMenuScreen.TEXT, false);
    }

    /** A flat stand-in for the real door, looping open, hold, close. */
    private void drawDoor(GuiGraphicsExtractor graphics, int left, int top) {
        graphics.fill(left, top, left + DOOR_W, top + DOOR_H, 0xFF120A04);

        float age = (System.currentTimeMillis() - openedAt) / 50.0F;
        float hold = 34.0F;
        float gap = 8.0F;
        float t = age % (look.openTicks() + hold + look.closeTicks() + gap);
        float p;
        int anim = look.openAnim();
        if (t < look.openTicks()) {
            p = t / look.openTicks();
        } else if (t < look.openTicks() + hold) {
            p = 1.0F;
        } else {
            anim = look.closeAnim();
            p = 1.0F - (t - look.openTicks() - hold) / look.closeTicks();
        }
        if (p > 0.0F) {
            drawPane(graphics, left + DOOR_W / 2.0F, top + DOOR_H / 2.0F, anim, p, age);
        }
        graphics.outline(left, top, DOOR_W, DOOR_H, TempadMenuScreen.SCREEN_EDGE);
    }

    private void drawPane(GuiGraphicsExtractor graphics, float cx, float cy, int anim, float p, float age) {
        float ease = 1.0F - (1.0F - p) * (1.0F - p) * (1.0F - p);
        float late = Math.max(0.0F, (p - 0.3F) / 0.7F);
        float early = Math.min(1.0F, p / 0.4F);
        float sx = 1.0F;
        float sy = 1.0F;
        float alpha = 1.0F;
        float top = 0.0F;
        switch (anim) {
            case TvaPortalStyle.SLIT -> {
                sx = Math.max(0.06F, late * late * (3.0F - 2.0F * late));
                sy = early;
            }
            case TvaPortalStyle.EXPAND -> {
                sx = early;
                sy = Math.max(0.04F, late * late * (3.0F - 2.0F * late));
            }
            case TvaPortalStyle.WIPE -> top = 1.0F - p;
            case TvaPortalStyle.BLOOM -> {
                sx = 1.25F - 0.25F * ease;
                sy = 1.1F - 0.1F * ease;
                alpha = ease;
            }
            default -> {
                sx = ease;
                sy = ease;
            }
        }
        float halfW = 13.0F * sx;
        float halfH = 24.0F * sy;
        float clipTop = cy - halfH + 2.0F * halfH * top;
        int rgb = look.color(cell);

        for (int i = 3; i >= 1; i--) {
            box(graphics, cx, cy, halfW + i * 1.5F, halfH + i * 1.5F, clipTop, rgb, alpha * 0.16F);
        }
        box(graphics, cx, cy, halfW, halfH, clipTop, mix(rgb, 0xFFFFFF, 0.85F), alpha);
        // Frames running away down the tunnel, darker between, bright at the end.
        float travel = age * 0.035F % 1.0F;
        for (int i = 0; i < 6; i++) {
            float depth = 0.92F * (float) Math.pow(0.80F, i + (i == 0 ? 0.0F : 1.0F - travel));
            float light = i / 6.0F;
            int tone = i % 2 == (int) (age * 0.035F) % 2 ? mix(0, rgb, 0.55F + 0.45F * light)
                    : mix(rgb, 0xFFFFFF, 0.12F + 0.25F * light);
            box(graphics, cx, cy, halfW * depth, halfH * depth, clipTop, tone, alpha);
        }
    }

    private static void box(GuiGraphicsExtractor graphics, float cx, float cy, float halfW, float halfH,
                            float clipTop, int rgb, float alpha) {
        int x0 = Math.round(cx - halfW);
        int x1 = Math.max(x0 + 1, Math.round(cx + halfW));
        int y0 = Math.round(Math.max(clipTop, cy - halfH));
        int y1 = Math.round(cy + halfH);
        if (y1 > y0) {
            graphics.fill(x0, y0, x1, y1, Math.round(alpha * 255.0F) << 24 | rgb & 0xFFFFFF);
        }
    }

    private static int mix(int from, int to, float t) {
        int r = Math.round((from >> 16 & 0xFF) * (1.0F - t) + (to >> 16 & 0xFF) * t);
        int g = Math.round((from >> 8 & 0xFF) * (1.0F - t) + (to >> 8 & 0xFF) * t);
        int b = Math.round((from & 0xFF) * (1.0F - t) + (to & 0xFF) * t);
        return r << 16 | g << 8 | b;
    }
}
