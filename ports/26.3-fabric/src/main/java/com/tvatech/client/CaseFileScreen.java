package com.tvatech.client;

import com.tvatech.entity.TvaPerson;
import com.tvatech.system.TvaStaff;
import com.tvatech.system.VariantHunts;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/**
 * Mobius' desk, and the verdict in court.
 *
 * <p>The server sends the whole page as a row of numbers; every button is a
 * {@code /tvacase} command, which the server checks again.</p>
 */
public class CaseFileScreen extends Screen {

    private static final int WIN_W = 304;
    private static final int WIN_H = 212;
    private static final int COURT_H = 132;
    private static final int ROW_H = 28;
    private static final int BUTTON_W = 62;
    private static final int BUTTON_H = 14;

    private static final TvaUi.Theme UI = TvaUi.AMBER;

    private final int[] data;
    private final boolean court;
    private int winX;
    private int winY;
    private int winH;
    private int x;
    private int w;

    /** The button under the mouse, found while drawing: a command, or null. */
    private String hot;

    public CaseFileScreen(String text) {
        super(Component.translatable("tvatech.screen.case.title"));
        String[] parts = text.split(",");
        data = new int[Math.max(13, parts.length)];
        for (int i = 0; i < parts.length; i++) {
            data[i] = Integer.parseInt(parts[i]);
        }
        court = data[0] == 1;
    }

    private int merits() {
        return data[1];
    }

    private int rank() {
        return VariantHunts.rank(data[2]);
    }

    @Override
    protected void init() {
        winH = court ? COURT_H : WIN_H;
        winX = (this.width - WIN_W) / 2;
        winY = (this.height - winH) / 2;
        x = winX + 12;
        w = WIN_W - 24;
    }

    private static Component line(String key, Object... args) {
        return Component.translatable("tvatech." + key, args);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
        hot = null;
        TvaUi.shell(graphics, UI, winX, winY, WIN_W, winH);
        TvaUi.glass(graphics, UI, winX + 6, winY + 6, WIN_W - 12, winH - 12);
        TvaUi.title(graphics, this.font, UI, line(court ? "screen.case.court" : "screen.case.title"), x, winY + 12, w);
        Component purse = line("screen.case.merits", String.valueOf(merits()));
        graphics.text(this.font, purse, x + w - this.font.width(purse), winY + 12, UI.text(), false);
        if (court) {
            drawCourt(graphics, mouseX, mouseY);
        } else {
            drawDesk(graphics, mouseX, mouseY);
        }
        TvaUi.powerOn(graphics, UI, winX + 6, winY + 6, WIN_W - 12, winH - 12);
    }

    // ------------------------------------------------------------------
    // The desk
    // ------------------------------------------------------------------

    private void drawDesk(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        int y = winY + 27;
        int left = VariantHunts.toNextRank(data[2]);
        graphics.text(this.font, left == 0
                ? line("screen.case.rank_top", line("rank." + rank()), String.valueOf(data[2]))
                : line("screen.case.rank", line("rank." + rank()), String.valueOf(data[2]), String.valueOf(left)),
                x, y, UI.dim(), false);
        y += 12;
        if (data[3] == 0) {
            for (int i = 0; i < 3; i++) {
                drawOffer(graphics, mouseX, mouseY, y, i, data[7 + i * 2], data[8 + i * 2]);
                y += ROW_H + 2;
            }
        } else {
            drawCurrent(graphics, mouseX, mouseY, y);
            y += (ROW_H + 2) * 3;
        }
        graphics.text(this.font, line("screen.case.shop"), x, y + 2, UI.bright(), false);
        y += 13;
        int cell = (w - 4) / 2;
        for (int i = 0; i < VariantHunts.WARES.size(); i++) {
            VariantHunts.Ware ware = VariantHunts.WARES.get(i);
            int bx = x + (i % 2) * (cell + 4);
            int by = y + (i / 2) * (BUTTON_H + 2);
            boolean locked = rank() < ware.rank();
            Component label = locked ? line("screen.case.locked", line("rank." + ware.rank()))
                    : Component.literal(ware.count() + "x ").append(new ItemStack(ware.item().get()).getHoverName())
                            .append(" - " + ware.price());
            button(graphics, mouseX, mouseY, bx, by, cell, label, !locked && merits() >= ware.price(), false, "buy " + i);
        }
    }

    private void drawOffer(GuiGraphicsExtractor graphics, int mouseX, int mouseY, int y, int index, int kind, int seed) {
        TvaUi.panel(graphics, UI, x, y, w, ROW_H);
        boolean locked = rank() < VariantHunts.rankFor(kind);
        stripe(graphics, x + 5, y + 5, kind);
        int textX = x + 28;
        graphics.text(this.font, name(kind, seed), textX, y + 5, locked ? UI.dim() : UI.bright(), false);
        graphics.text(this.font, crime(seed), textX, y + 16, UI.dim(), false);
        Component label = locked ? line("screen.case.locked", line("rank." + VariantHunts.rankFor(kind)))
                : line("screen.case.take", String.valueOf(VariantHunts.pay(kind)));
        int width = Math.max(BUTTON_W, this.font.width(label) + 10);
        button(graphics, mouseX, mouseY, x + w - width - 5, y + 7, width, label, !locked, true, "take " + index);
    }

    private Component name(int kind, int seed) {
        return line("screen.case.name", VariantHunts.code(seed), line("case.kind." + (kind - TvaPerson.RUNNER)));
    }

    private Component crime(int seed) {
        return line("case.crime." + Math.floorMod(seed, VariantHunts.CRIMES));
    }

    /** A little mugshot: how dangerous they are, in colour. */
    private void stripe(GuiGraphicsExtractor graphics, int px, int py, int kind) {
        int[] colors = {0xFF7FC46A, 0xFFFFB04A, 0xFF45C98A, 0xFFFF5A3A};
        int color = colors[Math.floorMod(kind - TvaPerson.RUNNER, 4)];
        graphics.fill(px, py, px + 18, py + 18, 0xFF120904);
        graphics.fill(px + 6, py + 3, px + 12, py + 9, color);
        graphics.fill(px + 3, py + 11, px + 15, py + 18, color);
        graphics.fill(px + 7, py + 5, px + 8, py + 6, 0xFF120904);
        graphics.fill(px + 10, py + 5, px + 11, py + 6, 0xFF120904);
        TvaUi.frame(graphics, px, py, 18, 18, TvaUi.alpha(color, 0.6F));
    }

    private void drawCurrent(GuiGraphicsExtractor graphics, int mouseX, int mouseY, int y) {
        TvaUi.panel(graphics, UI, x, y, w, ROW_H * 3 + 4);
        stripe(graphics, x + 6, y + 6, data[3]);
        graphics.text(this.font, name(data[3], data[5]), x + 30, y + 6, UI.bright(), false);
        graphics.text(this.font, crime(data[5]), x + 30, y + 17, UI.dim(), false);
        int textY = y + 31;
        boolean caught = data[4] == VariantHunts.CAUGHT;
        for (var part : this.font.split(line(caught ? "screen.case.help_caught" : "screen.case.help"), w - 14)) {
            graphics.text(this.font, part, x + 7, textY, UI.text(), false);
            textY += 10;
        }
        int half = (w - 18) / 2;
        int by = y + ROW_H * 3 + 4 - BUTTON_H - 5;
        button(graphics, mouseX, mouseY, x + 7, by, half, line("screen.case.go"), !caught, true, "go");
        button(graphics, mouseX, mouseY, x + 11 + half, by, half, line("screen.case.drop"), true, false, "drop");
    }

    // ------------------------------------------------------------------
    // The verdict
    // ------------------------------------------------------------------

    private void drawCourt(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        int y = winY + 29;
        stripe(graphics, x, y, data[3]);
        graphics.text(this.font, name(data[3], data[5]), x + 24, y, UI.bright(), false);
        graphics.text(this.font, crime(data[5]), x + 24, y + 11, UI.dim(), false);
        y += 25;
        int pay = VariantHunts.pay(data[3]);
        boolean room = data[6] < TvaStaff.CREW;
        String[] keys = {"prune", "reset", "hire"};
        int[] pays = {pay + 1, pay, pay - 1};
        for (int i = 0; i < 3; i++) {
            boolean enabled = i != VariantHunts.HIRE || room;
            button(graphics, mouseX, mouseY, x, y, BUTTON_W, line("court.button." + keys[i]), enabled, true, "verdict " + i);
            graphics.text(this.font, enabled
                    ? line("court.effect." + keys[i], String.valueOf(pays[i])) : line("court.effect.full"),
                    x + BUTTON_W + 7, y + 3, UI.text(), false);
            y += BUTTON_H + 5;
        }
    }

    private void button(GuiGraphicsExtractor graphics, int mouseX, int mouseY, int bx, int by, int width,
                        Component label, boolean enabled, boolean lit, String command) {
        boolean over = mouseX >= bx && mouseX < bx + width && mouseY >= by && mouseY < by + BUTTON_H;
        if (over && enabled) {
            hot = command;
        }
        TvaUi.button(graphics, this.font, UI, bx, by, width, BUTTON_H, label, over && enabled, enabled, lit);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        var player = Minecraft.getInstance().player;
        if (hot != null && player != null) {
            player.connection.sendCommand("tvacase " + hot);
            if (!hot.startsWith("buy") && !hot.equals("drop")) {
                onClose();
            }
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
