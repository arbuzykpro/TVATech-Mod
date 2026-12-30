package com.tvatech.client;

import com.tvatech.entity.TvaPerson;
import com.tvatech.system.Career;
import com.tvatech.system.TvaStaff;
import com.tvatech.system.Guide;
import com.tvatech.system.VariantHunts;
import com.tvatech.system.Workshop;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/**
 * Mobius' desk, the verdict in court, your own trial, your badge, and the
 * offer at the end of time.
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

    private static final int DESK = 0;
    private static final int COURT = 1;
    private static final int TRIAL = 2;
    private static final int BADGE = 3;
    private static final int OFFER = 4;
    private static final int TIMELINE = 5;
    private static final int WORKSHOP = 6;
    private static final int GUIDE = 7;
    private static final String[] TITLES = {"title", "court", "trial", "badge", "offer", "timeline", "workshop", "guide"};

    private final int[] data;
    private final int page;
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
        data = new int[Math.max(24, parts.length)];
        for (int i = 0; i < parts.length; i++) {
            data[i] = Integer.parseInt(parts[i]);
        }
        page = Math.max(DESK, Math.min(GUIDE, data[0]));
    }

    private int merits() {
        return data[1];
    }

    private int rank() {
        return VariantHunts.rank(data[2]);
    }

    @Override
    protected void init() {
        winH = page == DESK || page == BADGE || page == GUIDE ? WIN_H : COURT_H;
        winX = (this.width - WIN_W) / 2;
        winY = (this.height - winH) / 2;
        x = winX + 12;
        w = WIN_W - 24;
    }

    private static Component line(String key, Object... args) {
        return Component.translatable("tvatech." + key, args);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics);
        super.render(graphics, mouseX, mouseY, partialTick);
        hot = null;
        TvaUi.shell(graphics, UI, winX, winY, WIN_W, winH);
        TvaUi.glass(graphics, UI, winX + 6, winY + 6, WIN_W - 12, winH - 12);
        TvaUi.title(graphics, this.font, UI, line("screen.case." + TITLES[page]), x, winY + 12, w);
        Component purse = line("screen.case.merits", String.valueOf(merits()));
        if (page != OFFER && page != TIMELINE && page != GUIDE) {
            graphics.drawString(this.font, purse, x + w - this.font.width(purse), winY + 12, UI.text(), false);
        }
        switch (page) {
            case COURT -> drawCourt(graphics, mouseX, mouseY);
            case TRIAL -> drawTrial(graphics, mouseX, mouseY);
            case BADGE -> drawBadge(graphics, mouseX, mouseY);
            case OFFER -> drawThrone(graphics, mouseX, mouseY);
            case TIMELINE -> drawTimeline(graphics, mouseX, mouseY);
            case WORKSHOP -> drawWorkshop(graphics, mouseX, mouseY);
            case GUIDE -> drawGuide(graphics);
            default -> drawDesk(graphics, mouseX, mouseY);
        }
        TvaUi.powerOn(graphics, UI, winX + 6, winY + 6, WIN_W - 12, winH - 12);
    }

    // ------------------------------------------------------------------
    // The desk
    // ------------------------------------------------------------------

    private void drawDesk(GuiGraphics graphics, int mouseX, int mouseY) {
        int y = winY + 27;
        int left = VariantHunts.toNextRank(data[2]);
        graphics.drawString(this.font, left == 0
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
        graphics.drawString(this.font, line("screen.case.shop"), x, y + 2, UI.bright(), false);
        if (data[2] > 0) {
            button(graphics, mouseX, mouseY, x + w - BUTTON_W, y - 2, BUTTON_W, line("screen.case.badge"), true, true, "career");
        }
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

    private void drawOffer(GuiGraphics graphics, int mouseX, int mouseY, int y, int index, int kind, int seed) {
        TvaUi.panel(graphics, UI, x, y, w, ROW_H);
        boolean locked = rank() < VariantHunts.rankFor(kind);
        stripe(graphics, x + 5, y + 5, kind);
        int textX = x + 28;
        graphics.drawString(this.font, name(kind, seed), textX, y + 5, locked ? UI.dim() : UI.bright(), false);
        graphics.drawString(this.font, crime(seed), textX, y + 16, UI.dim(), false);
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
    private void stripe(GuiGraphics graphics, int px, int py, int kind) {
        int[] colors = {0xFF7FC46A, 0xFFFFB04A, 0xFF45C98A, 0xFFFF5A3A};
        int color = colors[Math.floorMod(kind - TvaPerson.RUNNER, 4)];
        graphics.fill(px, py, px + 18, py + 18, 0xFF120904);
        graphics.fill(px + 6, py + 3, px + 12, py + 9, color);
        graphics.fill(px + 3, py + 11, px + 15, py + 18, color);
        graphics.fill(px + 7, py + 5, px + 8, py + 6, 0xFF120904);
        graphics.fill(px + 10, py + 5, px + 11, py + 6, 0xFF120904);
        TvaUi.frame(graphics, px, py, 18, 18, TvaUi.alpha(color, 0.6F));
    }

    private void drawCurrent(GuiGraphics graphics, int mouseX, int mouseY, int y) {
        TvaUi.panel(graphics, UI, x, y, w, ROW_H * 3 + 4);
        stripe(graphics, x + 6, y + 6, data[3]);
        graphics.drawString(this.font, name(data[3], data[5]), x + 30, y + 6, UI.bright(), false);
        graphics.drawString(this.font, crime(data[5]), x + 30, y + 17, UI.dim(), false);
        int textY = y + 31;
        boolean caught = data[4] == VariantHunts.CAUGHT;
        for (var part : this.font.split(line(caught ? "screen.case.help_caught" : "screen.case.help"), w - 14)) {
            graphics.drawString(this.font, part, x + 7, textY, UI.text(), false);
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

    private void drawCourt(GuiGraphics graphics, int mouseX, int mouseY) {
        int y = winY + 29;
        stripe(graphics, x, y, data[3]);
        graphics.drawString(this.font, name(data[3], data[5]), x + 24, y, UI.bright(), false);
        graphics.drawString(this.font, crime(data[5]), x + 24, y + 11, UI.dim(), false);
        y += 25;
        int pay = VariantHunts.pay(data[3]);
        boolean room = data[6] < TvaStaff.CREW;
        String[] keys = {"prune", "reset", "hire"};
        int[] pays = {pay + 1, pay, pay - 1};
        for (int i = 0; i < 3; i++) {
            boolean enabled = i != VariantHunts.HIRE || room;
            button(graphics, mouseX, mouseY, x, y, BUTTON_W, line("court.button." + keys[i]), enabled, true, "verdict " + i);
            graphics.drawString(this.font, enabled
                    ? line("court.effect." + keys[i], String.valueOf(pays[i])) : line("court.effect.full"),
                    x + BUTTON_W + 7, y + 3, UI.text(), false);
            y += BUTTON_H + 5;
        }
    }

    // ------------------------------------------------------------------
    // Your own trial, and the offer
    // ------------------------------------------------------------------

    private void drawTrial(GuiGraphics graphics, int mouseX, int mouseY) {
        int y = winY + 29;
        graphics.drawString(this.font, line("screen.case.trial_1"), x, y, UI.bright(), false);
        graphics.drawString(this.font, line("screen.case.trial_2"), x, y + 11, UI.dim(), false);
        y += 27;
        String[] keys = {"pay", "admit", "argue"};
        for (int i = 0; i < 3; i++) {
            boolean enabled = i > 0 || merits() >= data[7];
            button(graphics, mouseX, mouseY, x, y, BUTTON_W, line("trial.button." + keys[i]), enabled, true, "plead " + i);
            graphics.drawString(this.font, line("trial.effect." + keys[i], String.valueOf(i == 0 ? data[7] : data[8])),
                    x + BUTTON_W + 7, y + 3, enabled ? UI.text() : UI.dim(), false);
            y += BUTTON_H + 5;
        }
    }

    private void drawThrone(GuiGraphics graphics, int mouseX, int mouseY) {
        int y = winY + 29;
        graphics.drawString(this.font, line("screen.case.offer_1"), x, y, UI.bright(), false);
        graphics.drawString(this.font, line("screen.case.offer_2"), x, y + 11, UI.dim(), false);
        y += 27;
        String[] keys = {"take", "fight", "think"};
        for (int i = 0; i < 3; i++) {
            button(graphics, mouseX, mouseY, x, y, BUTTON_W, line("offer.button." + keys[i]), true, true, "citadel " + i);
            graphics.drawString(this.font, line("offer.effect." + keys[i]), x + BUTTON_W + 7, y + 3, UI.text(), false);
            y += BUTTON_H + 5;
        }
    }

    /** The same desk, seen from the other side. */
    private void drawTimeline(GuiGraphics graphics, int mouseX, int mouseY) {
        int y = winY + 29;
        graphics.drawString(this.font, line("screen.case.timeline_1"), x, y, UI.bright(), false);
        graphics.drawString(this.font, line("screen.case.timeline_2"), x, y + 11, UI.dim(), false);
        y += 27;
        for (int i = 0; i < 3; i++) {
            button(graphics, mouseX, mouseY, x, y, BUTTON_W, line("desk.button." + i), true, true, "timeline " + i);
            graphics.drawString(this.font, line("desk.effect." + i), x + BUTTON_W + 7, y + 3, UI.text(), false);
            y += BUTTON_H + 5;
        }
    }

    private void drawWorkshop(GuiGraphics graphics, int mouseX, int mouseY) {
        int y = winY + 29;
        for (int i = 0; i < Workshop.UPGRADES; i++) {
            int level = data[7 + i];
            int price = Workshop.price(level);
            boolean full = level >= Workshop.TOP;
            graphics.drawString(this.font, line("ob.upgrade." + i, String.valueOf(level)), x, y + 3, UI.bright(), false);
            graphics.drawString(this.font, line("ob.effect." + i), x + 106, y + 3, UI.dim(), false);
            button(graphics, mouseX, mouseY, x + w - BUTTON_W, y, BUTTON_W, full ? line("ob.max")
                    : line("ob.price", String.valueOf(price)), !full && merits() >= price, true, "upgrade " + i);
            y += BUTTON_H + 5;
        }
        y += 5;
        Workshop.Part part = Workshop.PARTS.get(Math.floorMod(data[11], Workshop.PARTS.size()));
        boolean done = data[10] != 0;
        graphics.drawString(this.font, done ? line("ob.job_done") : line("ob.job", String.valueOf(part.count()),
                new ItemStack(part.item().get()).getHoverName()), x, y + 3, UI.text(), false);
        if (!done) {
            button(graphics, mouseX, mouseY, x + w - BUTTON_W, y, BUTTON_W, line("ob.job_button"), true, true, "repair");
        }
    }

    /** What is done, what is next, and what comes after. */
    private void drawGuide(GuiGraphics graphics) {
        int bits = data[7];
        int next = Guide.next(bits);
        int y = winY + 27;
        if (next >= Guide.STEPS.length) {
            graphics.drawString(this.font, line("screen.case.guide_done"), x, y, UI.bright(), false);
        } else {
            graphics.drawString(this.font, line("screen.case.guide_next"), x, y, UI.dim(), false);
            int textY = y;
            for (var part : this.font.split(line("advancement." + Guide.STEPS[next] + ".description"), w - 34)) {
                graphics.drawString(this.font, part, x + 32, textY, UI.bright(), false);
                textY += 10;
            }
        }
        y += 33;
        for (int i = 0; i < Guide.STEPS.length; i++) {
            boolean done = (bits >> i & 1) != 0;
            int color = done ? 0xFF7FC46A : i == next ? UI.bright() : UI.dim();
            graphics.fill(x + 2, y + 1, x + 9, y + 8, done ? 0xFF7FC46A : 0xFF120904);
            TvaUi.frame(graphics, x + 2, y + 1, 7, 7, color);
            graphics.drawString(this.font, line("advancement." + Guide.STEPS[i] + ".title"), x + 15, y, color, false);
            y += 11;
        }
    }

    // ------------------------------------------------------------------
    // The badge
    // ------------------------------------------------------------------

    private void drawBadge(GuiGraphics graphics, int mouseX, int mouseY) {
        int y = winY + 27;
        int left = VariantHunts.toNextRank(data[2]);
        graphics.drawString(this.font, left == 0
                ? line("screen.case.rank_top", line("rank." + rank()), String.valueOf(data[2]))
                : line("screen.case.rank", line("rank." + rank()), String.valueOf(data[2]), String.valueOf(left)),
                x, y, UI.dim(), false);
        y += 14;
        graphics.drawString(this.font, line("screen.case.missions"), x, y, UI.bright(), false);
        y += 11;
        for (int i = 0; i < Career.MISSIONS; i++) {
            int done = data[8 + i * 3];
            int goal = Math.max(1, data[9 + i * 3] / 100);
            int pay = data[9 + i * 3] % 100;
            TvaUi.panel(graphics, UI, x, y, w, 21);
            graphics.drawString(this.font, line("mission." + data[7 + i * 3], String.valueOf(goal)), x + 6, y + 3,
                    done >= goal ? UI.dim() : UI.bright(), false);
            Component reward = done >= goal ? line("screen.case.mission_done")
                    : line("screen.case.mission_pay", String.valueOf(done), String.valueOf(goal), String.valueOf(pay));
            graphics.drawString(this.font, reward, x + w - 6 - this.font.width(reward), y + 3, UI.text(), false);
            TvaUi.meter(graphics, UI, x + 6, y + 13, w - 12, 5, Math.min(1.0F, done / (float) goal));
            y += 23;
        }
        y += 3;
        // Partners
        boolean may = rank() >= Career.PARTNER_RANK;
        graphics.drawString(this.font, may ? line(data[6] == 0 ? "screen.case.partner_none" : "screen.case.partner")
                : line("screen.case.partner_locked", line("rank." + Career.PARTNER_RANK)), x, y, UI.bright(), false);
        y += 11;
        int cell = (w - 4) / 2;
        for (int i = 0; i < TvaStaff.CREW; i++) {
            int packed = data[19 + i];
            boolean chosen = packed != 0 && data[16] == i + 1;
            Component label = packed == 0 ? line("screen.case.empty")
                    : line("screen.case.name", VariantHunts.code((packed - 1) % 10000),
                            line("case.kind." + ((packed - 1) / 10000 - TvaPerson.RUNNER)));
            button(graphics, mouseX, mouseY, x + i % 2 * (cell + 4), y + i / 2 * (BUTTON_H + 2), cell, label,
                    may && packed != 0, chosen, "partner " + i);
        }
        y += (BUTTON_H + 2) * 2 + 3;
        // The office, and how the timeline is holding up
        int office = data[17];
        Component where = office == Career.OFFICE_LOCKED ? line("screen.case.office_locked", line("rank." + Career.OFFICE_RANK))
                : line(office == Career.OFFICE_INSIDE ? "screen.case.office_leave" : office == Career.OFFICE_FAR
                        ? "screen.case.office_far" : "screen.case.office");
        button(graphics, mouseX, mouseY, x, y, cell, where, office >= Career.OFFICE_READY, true, "office");
        Component strain = line("screen.case.strain", String.valueOf(data[18]));
        graphics.drawString(this.font, strain, x + cell + 8, y, UI.dim(), false);
        TvaUi.meter(graphics, UI, x + cell + 8, y + 9, cell - 8, 5, data[18] / 100.0F);
    }

    private void button(GuiGraphics graphics, int mouseX, int mouseY, int bx, int by, int width,
                        Component label, boolean enabled, boolean lit, String command) {
        boolean over = mouseX >= bx && mouseX < bx + width && mouseY >= by && mouseY < by + BUTTON_H;
        if (over && enabled) {
            hot = command;
        }
        TvaUi.button(graphics, this.font, UI, bx, by, width, BUTTON_H, label, over && enabled, enabled, lit);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        var player = Minecraft.getInstance().player;
        if (hot != null && player != null) {
            player.connection.sendCommand("tvacase " + hot);
            if (!hot.startsWith("buy") && !hot.equals("drop") && !hot.equals("career") && !hot.startsWith("upgrade") && !hot.equals("repair") && !hot.startsWith("partner")) {
                onClose();
            }
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
