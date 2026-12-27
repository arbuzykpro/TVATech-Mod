package com.tvatech.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import com.tvatech.network.TvaNetwork;
import com.tvatech.system.ResetCharges;

/**
 * The reset charge's dial menu: how many chunks of the past do you want back.
 *
 * <p>A hand-drawn TVA-amber panel in the same style as the TemPad menu. The
 * slider is dragged with the mouse; a little square-blueprint preview shows
 * the blast area. CONFIRM stores the dial on the charge (a client-to-server
 * payload); CANCEL just leaves it as it was.</p>
 */
public class ResetChargeScreen extends Screen {

    private static final int WIN_W = 196;
    private static final int WIN_H = 134;

    private static final TvaUi.Theme UI = TvaUi.AMBER;
    /** The blueprint: the widest blast is 33 chunks, plus its frame. */
    private static final int PREVIEW = 37;

    private static final int BUTTON_H = 14;

    /** The charge being dialled. */
    private final int blockX;
    private final int blockY;
    private final int blockZ;

    private int radius = ResetCharges.DEFAULT_RADIUS;
    private boolean dragging;

    // Layout, computed in init().
    private int winX;
    private int winY;
    private int contentX;
    private int contentW;
    private int trackX;
    private int trackY;
    private int trackW;
    private int buttonsY;

    public ResetChargeScreen(int blockX, int blockY, int blockZ, int dial) {
        super(Component.translatable("tvatech.screen.reset_charge"));
        this.blockX = blockX;
        this.blockY = blockY;
        this.blockZ = blockZ;
        if (dial >= ResetCharges.MIN_RADIUS && dial <= ResetCharges.MAX_RADIUS) {
            this.radius = dial;
        }
    }

    @Override
    protected void init() {
        winX = (this.width - WIN_W) / 2;
        winY = (this.height - WIN_H) / 2;
        contentX = winX + 10;
        contentW = WIN_W - 20;
        trackX = contentX;
        trackY = winY + 74;
        trackW = contentW;
        buttonsY = winY + WIN_H - 26;
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics);
        super.render(graphics, mouseX, mouseY, partialTick);

        TvaUi.shell(graphics, UI, winX, winY, WIN_W, WIN_H);
        int screenX = winX + 6;
        int screenY = winY + 6;
        int screenW = WIN_W - 12;
        int screenH = WIN_H - 12;
        TvaUi.glass(graphics, UI, screenX, screenY, screenW, screenH);

        TvaUi.title(graphics, this.font, UI, title, contentX, winY + 12, contentW);
        String serial = "TVA 042";
        graphics.drawString(this.font, serial, contentX + contentW - this.font.width(serial), winY + 12,
                UI.dim(), false);

        // What the dial means, next to a blueprint of it.
        drawPreview(graphics, contentX, winY + 29);
        int textX = contentX + PREVIEW + 7;
        int y = winY + 30;
        int side = radius * 2 + 1;
        for (var line : this.font.split(Component.translatable("tvatech.screen.reset_area",
                side + " x " + side), contentW - PREVIEW - 7)) {
            graphics.drawString(this.font, line, textX, y, UI.text(), false);
            y += 10;
        }
        graphics.drawString(this.font, Component.translatable("tvatech.screen.reset_chunks",
                String.valueOf(radius)), textX, winY + 56, UI.bright(), false);

        // The slider.
        int knobX = knobX();
        graphics.fill(trackX, trackY, trackX + trackW, trackY + 8, 0x90000000);
        graphics.fillGradient(trackX + 1, trackY + 1, Math.max(trackX + 1, knobX), trackY + 7,
                0xFFFFB04A, 0xFFB8400A);
        TvaUi.frame(graphics, trackX, trackY, trackW, 8, UI.edge());
        for (int i = 1; i < 8; i++) {
            int tick = trackX + trackW * i / 8;
            graphics.fill(tick, trackY + 9, tick + 1, trackY + 11, UI.dim());
        }
        graphics.fill(knobX - 4, trackY - 3, knobX + 4, trackY + 11, 0xFF140A04);
        graphics.fillGradient(knobX - 3, trackY - 2, knobX + 3, trackY + 10, 0xFFFFE6A8, 0xFF9A6A1E);
        graphics.fill(knobX - 1, trackY, knobX + 1, trackY + 8, 0xFF5E3210);

        // The warning blinks a warning light, as it should.
        graphics.fill(contentX, trackY + 16, contentX + 5, trackY + 21,
                TvaUi.alpha(0xFFFF4A2A, 0.35F + 0.65F * TvaUi.pulse(900)));
        graphics.drawString(this.font, Component.translatable("tvatech.screen.reset_warn"),
                contentX + 9, trackY + 15, 0xFFFF8A60, false);

        // Buttons.
        int half = (contentW - 4) / 2;
        TvaUi.button(graphics, this.font, UI, contentX, buttonsY, half, BUTTON_H,
                Component.translatable("tvatech.screen.confirm"),
                hovered(mouseX, mouseY, contentX, buttonsY, half, BUTTON_H), true, true);
        TvaUi.button(graphics, this.font, UI, contentX + half + 4, buttonsY, half, BUTTON_H,
                Component.translatable("tvatech.screen.cancel"),
                hovered(mouseX, mouseY, contentX + half + 4, buttonsY, half, BUTTON_H), true, false);

        TvaUi.powerOn(graphics, UI, screenX, screenY, screenW, screenH);
    }

    /** A blueprint of the blast: one pixel per chunk, with a shockwave running outwards. */
    private void drawPreview(GuiGraphics graphics, int px, int py) {
        graphics.fill(px, py, px + PREVIEW, py + PREVIEW, 0xFF0C1A26);
        for (int i = 4; i < PREVIEW; i += 5) {
            graphics.fill(px + i, py, px + i + 1, py + PREVIEW, 0xFF16303F);
            graphics.fill(px, py + i, px + PREVIEW, py + i + 1, 0xFF16303F);
        }
        int cx = px + PREVIEW / 2;
        int cy = py + PREVIEW / 2;
        graphics.fill(cx - radius, cy - radius, cx + radius + 1, cy + radius + 1, 0x90E0502A);
        int wave = Math.round(TvaUi.cycle(1400) * radius);
        TvaUi.frame(graphics, cx - wave, cy - wave, wave * 2 + 1, wave * 2 + 1,
                TvaUi.alpha(0xFFFFD08A, 1.0F - 0.6F * TvaUi.cycle(1400)));
        graphics.fill(cx, cy, cx + 1, cy + 1, 0xFFFFFFFF);
        TvaUi.frame(graphics, px, py, PREVIEW, PREVIEW, UI.edge());
    }

    private int knobX() {
        double fraction = (radius - ResetCharges.MIN_RADIUS)
                / (double) (ResetCharges.MAX_RADIUS - ResetCharges.MIN_RADIUS);
        int travel = Math.max(1, trackW - 4);
        return trackX + 1 + (int) Math.round(fraction * travel);
    }

    private void dial(double mouseX) {
        int mx = (int) mouseX;
        int travel = Math.max(1, trackW - 4);
        double fraction = (mx - (trackX + 1)) / (double) travel;
        fraction = Math.max(0.0, Math.min(1.0, fraction));
        radius = ResetCharges.MIN_RADIUS + (int) Math.round(fraction
                * (ResetCharges.MAX_RADIUS - ResetCharges.MIN_RADIUS));
    }

    private boolean hovered(int mouseX, int mouseY, int x, int y, int w, int h) {
        return mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
    }

    // ------------------------------------------------------------------
    // Input
    // ------------------------------------------------------------------

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        int mx = (int) mouseX;
        int my = (int) mouseY;

        if (hovered(mx, my, trackX, trackY, trackW, 12)) {
            dragging = true;
            dial(mx);
            return true;
        }

        int half = (contentW - 4) / 2;
        if (hovered(mx, my, contentX, buttonsY, half, BUTTON_H)) {
            confirm();
            return true;
        }
        if (hovered(mx, my, contentX + half + 4, buttonsY, half, BUTTON_H)) {
            onClose();
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (dragging) {
            dial(mouseX);
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        dragging = false;
        return super.mouseReleased(mouseX, mouseY, button);
    }

    private void confirm() {
        TvaNetwork.sendToServer(new TvaNetwork.ResetChargePayload(blockX, blockY, blockZ, radius));
        onClose();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
