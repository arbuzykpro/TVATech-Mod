package com.tvatech.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import com.tvatech.network.TvaNetwork;

import java.util.List;

/**
 * The Mobius Mobile interface: a chunky phone with a handful of TVA buttons.
 *
 * <p>Every press is sent to the server as a {@link TvaNetwork.MobileActionPayload};
 * the server answers with fresh state, so the screen only ever draws what it is
 * told and never decides whether an action is legal.</p>
 */
public class MobileScreen extends Screen {

    // Phone frame size, centred on the screen.
    private static final int PHONE_W = 190;
    private static final int PHONE_H = 200;
    private static final int PAD = 8;
    private static final int BUTTON_H = 14;
    private static final int BUTTON_GAP = 2;
    private static final int BUTTON_COUNT = 6;

    private static final TvaUi.Theme UI = TvaUi.TEAL;

    private final TvaNetwork.OpenMobilePayload data;

    // Cached layout so drawing and hit testing cannot drift apart.
    private int phoneX;
    private int phoneY;
    private int screenX;
    private int screenY;
    private int screenW;
    private int screenH;
    private int contentX;
    private int contentY;
    private int contentW;
    private int buttonsY;

    public MobileScreen(TvaNetwork.OpenMobilePayload data) {
        super(Component.translatable("tvatech.mobile.title"));
        this.data = data;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    /** Recomputes every rectangle the screen draws or hit tests. */
    private void layout() {
        phoneX = (this.width - PHONE_W) / 2;
        phoneY = (this.height - PHONE_H) / 2;

        screenX = phoneX + PAD;
        screenY = phoneY + PAD;
        screenW = PHONE_W - PAD * 2;
        screenH = PHONE_H - PAD * 2;

        contentX = screenX + 8;
        contentY = screenY + 7;
        contentW = screenW - 16;

        // title (16) + status line (11) + charge meter (11) + reactor line (13)
        buttonsY = contentY + 16 + 11 + 11 + 13;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
        layout();

        drawShell(graphics);
        drawScreen(graphics);
        drawButtons(graphics, mouseX, mouseY);
        drawTimelinePreview(graphics);
        TvaUi.powerOn(graphics, UI, screenX, screenY, screenW, screenH);
    }

    private void drawShell(GuiGraphicsExtractor graphics) {
        // The stubby antenna, with its light blinking.
        int ax = phoneX + PHONE_W - 26;
        graphics.fill(ax, phoneY - 13, ax + 7, phoneY + 1, 0xFF0A0D12);
        graphics.fill(ax + 1, phoneY - 12, ax + 6, phoneY + 1, 0xFF3C4655);
        graphics.fill(ax + 1, phoneY - 12, ax + 3, phoneY + 1, 0xFF7C8B9D);
        graphics.fill(ax + 1, phoneY - 12, ax + 6, phoneY - 9,
                TvaUi.cycle(1600) < 0.5F ? 0xFFFF7A3A : 0xFF7A2A10);
        TvaUi.shell(graphics, UI, phoneX, phoneY, PHONE_W, PHONE_H);
    }

    private void drawScreen(GuiGraphicsExtractor graphics) {
        TvaUi.glass(graphics, UI, screenX, screenY, screenW, screenH);

        int y = contentY;
        TvaUi.title(graphics, this.font, UI, title, contentX, y, contentW);
        y += 16;

        graphics.text(this.font,
                Component.translatable("tvatech.mobile.variant", data.variantId()), contentX, y, UI.text(), false);
        Component charge = Component.translatable("tvatech.mobile.charge", data.charge(), data.maxCharge());
        graphics.text(this.font, charge, contentX + contentW - this.font.width(charge), y, UI.dim(), false);
        y += 11;

        TvaUi.meter(graphics, UI, contentX, y, contentW, 7,
                data.maxCharge() <= 0 ? 0.0F : (float) data.charge() / data.maxCharge());
        y += 11;

        boolean linked = data.reactorLinked();
        graphics.fill(contentX, y + 1, contentX + 5, y + 6, linked
                ? TvaUi.alpha(UI.bright(), 0.5F + 0.5F * TvaUi.pulse(1400)) : 0xFF8A3A24);
        graphics.text(this.font,
                Component.translatable(linked ? "tvatech.mobile.reactor_on" : "tvatech.mobile.reactor_off"),
                contentX + 9, y, linked ? UI.text() : UI.dim(), false);
    }

    private void drawButtons(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        for (int i = 0; i < BUTTON_COUNT; i++) {
            int bx = contentX;
            int by = buttonsY + i * (BUTTON_H + BUTTON_GAP);
            boolean hover = mouseX >= bx && mouseX < bx + contentW && mouseY >= by && mouseY < by + BUTTON_H;
            TvaUi.button(graphics, this.font, UI, bx, by, contentW, BUTTON_H, buttonLabel(i),
                    hover, isEnabled(i), false);
        }
    }

    private void drawTimelinePreview(GuiGraphicsExtractor graphics) {
        List<String> timeline = data.timeline();
        if (timeline.isEmpty()) {
            return;
        }
        int top = buttonsY + BUTTON_COUNT * (BUTTON_H + BUTTON_GAP) + 2;
        TvaUi.panel(graphics, UI, contentX, top, contentW, 14);
        graphics.text(this.font, this.font.plainSubstrByWidth(timeline.get(0), contentW - 10),
                contentX + 6, top + 3, UI.dim(), false);
    }

    /** The client only blocks obviously-not-ready buttons; the server has the final say. */
    private boolean isEnabled(int index) {
        return index != 0 || data.freezeCooldown() <= 0;
    }

    private Component buttonLabel(int index) {
        return switch (index) {
            case 0 -> data.freezeCooldown() > 0
                    ? Component.translatable("tvatech.mobile.frozen_wait",
                    String.format("%.0f", data.freezeCooldown() / 20.0))
                    : Component.translatable("tvatech.mobile.freeze");
            case 1 -> Component.translatable("tvatech.mobile.scan");
            case 2 -> Component.translatable("tvatech.mobile.timeline");
            case 3 -> Component.translatable("tvatech.mobile.anchor");
            case 4 -> Component.translatable("tvatech.mobile.minutes");
            default -> Component.translatable("tvatech.mobile.close");
        };
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        layout();

        double mouseX = event.x();
        double mouseY = event.y();

        for (int i = 0; i < BUTTON_COUNT; i++) {
            int bx = contentX;
            int by = buttonsY + i * (BUTTON_H + BUTTON_GAP);
            boolean inside = mouseX >= bx && mouseX < bx + contentW
                    && mouseY >= by && mouseY < by + BUTTON_H;
            if (!inside) {
                continue;
            }
            if (!isEnabled(i)) {
                return true;
            }
            int action = switch (i) {
                case 0 -> TvaNetwork.ACTION_FREEZE;
                case 1 -> TvaNetwork.ACTION_SCAN;
                case 2 -> TvaNetwork.ACTION_TIMELINE;
                case 3 -> TvaNetwork.ACTION_ANCHOR;
                case 4 -> TvaNetwork.ACTION_MINUTES;
                default -> TvaNetwork.ACTION_CLOSE;
            };
            if (action == TvaNetwork.ACTION_CLOSE) {
                this.onClose();
            } else {
                TvaNetwork.sendToServer(new TvaNetwork.MobileActionPayload(action));
            }
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }
}
