package com.tvatech.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import com.tvatech.network.TvaNetwork;
import com.tvatech.system.TvaPortalStyle;
import com.tvatech.system.TvaPortalStyle.Look;

import java.util.List;

/**
 * The TemPad's destination menu.
 *
 * <p>Pick a saved mark, drop a new one wherever you are standing, type in a
 * point in space (and a dimension) with the MANUAL view, optionally dial in a
 * point in history (world day + time of day), then jump. Leaving the time
 * alone lands you in the present.</p>
 */
public class TempadMenuScreen extends Screen {

    /** As wide as the smallest window the game allows, with a little air. */
    private static final int PHONE_W = 284;
    private static final int PHONE_H = 228;
    private static final int PAD = 8;

    private static final TvaUi.Theme UI = TvaUi.AMBER;
    static final int SCREEN_EDGE = 0xFFD8862F;
    static final int TEXT = 0xFFFFCE93;
    static final int TEXT_DIM = 0xFFB08452;
    static final int AMBER = 0xFFFFB04A;

    private static final int ROW_H = 13;
    private static final int MAX_ROWS = 4;
    private static final int BUTTON_H = 14;
    private static final int STEP_W = 12;
    private static final int PORTAL_BUTTON_W = 56;
    /** The PORTAL page is drawn to this width and sits in the middle. */
    private static final int PORTAL_PAGE_W = 180;
    /** Columns of the DAY and TIME dials: minus, the value, plus. */
    private static final int DIAL_MINUS = 44;
    private static final int DIAL_VALUE = 64;
    private static final int DIAL_PLUS = 128;
    private static final int TOGGLE_W = 80;
    /** The two arrival switches at the right of the selected mark. */
    private static final int SWITCH_W = 66;
    private static final int SWITCH_H = 12;
    /** Every 45 degrees of yaw, starting at 0. */
    private static final String[] COMPASS = {"S", "SW", "W", "NW", "N", "NE", "E", "SE"};
    /** Height of one MANUAL-view input row. */
    private static final int BOX_H = 13;
    /** Vertical stride of a MANUAL-view input row. */
    private static final int BOX_STEP = 15;

    /** The first real day of the world. */
    private static final int FIRST_DAY = 0;

    private final TvaNetwork.OpenTemPadMenuPayload data;

    // Local UI state
    private int selected;
    private long day;
    private int hour;
    private boolean useTime;

    /** First mark shown in the list; moves with the wheel. */
    private int scroll;
    /** While true the list is hidden behind the rename box. */
    private boolean renaming;
    private EditBox nameBox;

    /**
     * While true the door you open next runs red: a time cell. Whoever steps
     * into it is held there - falling from the sky, clock at 20x - until they
     * reach for the TemPad again.
     */
    private boolean cellMode;

    /**
     * While true the list is hidden behind the four MANUAL input boxes.
     *
     * <p>A mark typed here does not need to exist yet - coord submission always
     * adds a fresh mark, and the server fills in the automatic label.</p>
     */
    private boolean manual;
    private EditBox xBox;
    private EditBox yBox;
    private EditBox zBox;
    private EditBox dimBox;

    /** This player's portal look, and the one RESET goes back to. */
    private Look portalLook;
    private final Look portalDefault;
    /** The PORTAL page, or null while the marks are showing. */
    private PortalPage portalPage;

    // Layout, recomputed every frame so drawing and clicks can never disagree.
    private int phoneX;
    private int phoneY;
    private int screenX;
    private int screenY;
    private int screenW;
    private int screenH;
    private int contentX;
    private int contentY;
    private int contentW;
    private int listY;
    private int infoY;
    private int infoH;
    private int arrivalY;
    private int dayRowY;
    private int timeRowY;
    private int buttonsY;

    public TempadMenuScreen(TvaNetwork.OpenTemPadMenuPayload data) {
        super(Component.translatable("tvatech.tempad.title"));
        this.data = data;
        this.day = data.day();
        this.hour = data.hour();
        this.useTime = false;
        this.portalLook = lookOr(data.portal(), TvaPortalStyle.FACTORY);
        this.portalDefault = lookOr(data.portalDefault(), TvaPortalStyle.FACTORY);
        this.selected = data.labels().isEmpty() ? -1 : 0;
    }

    private static Look lookOr(String encoded, Look fallback) {
        Look look = Look.decode(encoded);
        return look != null ? look : fallback;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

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

        listY = contentY + 14;
        infoH = 26;
        infoY = listY + MAX_ROWS * ROW_H + 3;
        arrivalY = infoY + infoH + 6;
        dayRowY = arrivalY + 16;
        timeRowY = dayRowY + 16;
        buttonsY = timeRowY + 18;

        if (nameBox != null) {
            nameBox.setX(contentX);
            nameBox.setY(infoY + 12);
            nameBox.setWidth(contentW - 4);
        }
        layoutManual();
        if (portalPage != null) {
            portalPage.layout(contentX + (contentW - PORTAL_PAGE_W) / 2, listY, PORTAL_PAGE_W);
        }
    }

    /** Opens the PORTAL page over whatever is showing. */
    private void beginPortal() {
        endRename(false);
        endManual(false);
        portalPage = new PortalPage(this.font, portalLook, portalDefault, cellMode,
                look -> {
                    portalLook = look;
                    send(TvaNetwork.MENU_PORTAL_STYLE, look.encode());
                },
                (look, cell) -> {
                    // Out of the way, so the door can be seen.
                    boolean travelMode = cellMode;
                    cellMode = cell;
                    send(TvaNetwork.MENU_PORTAL_TEST);
                    cellMode = travelMode;
                    this.onClose();
                },
                () -> portalPage = null);
    }

    /** The way into the PORTAL page, up in the title bar. */
    private void drawPortalButton(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        int x = contentX + contentW - PORTAL_BUTTON_W;
        drawButton(graphics, x, contentY - 4, PORTAL_BUTTON_W, BUTTON_H, Component.empty(),
                hovered(mouseX, mouseY, x, contentY - 4, PORTAL_BUTTON_W, BUTTON_H), true);
        graphics.text(this.font, "PORTAL", x + 5, contentY - 1, TEXT, false);
        graphics.fill(x + PORTAL_BUTTON_W - 12, contentY - 1, x + PORTAL_BUTTON_W - 4, contentY + 7,
                0xFF000000 | portalLook.color());
    }

    /** MANUAL-view box positions: they live where the mark list lives. */
    private void layoutManual() {
        if (xBox != null) {
            int w = contentW - 26;
            xBox.setX(contentX + 26);
            xBox.setY(listY + BOX_STEP * 0);
            xBox.setWidth(w);
            yBox.setX(contentX + 26);
            yBox.setY(listY + BOX_STEP * 1);
            yBox.setWidth(w);
            zBox.setX(contentX + 26);
            zBox.setY(listY + BOX_STEP * 2);
            zBox.setWidth(w);
            dimBox.setX(contentX + 26);
            dimBox.setY(listY + BOX_STEP * 3);
            dimBox.setWidth(w);
        }
    }

    /** Scrolls the list just enough to keep the selection on screen. */
    private void clampScroll() {
        int total = data.labels().size();
        int max = Math.max(0, total - MAX_ROWS);
        if (selected >= 0) {
            if (selected < scroll) {
                scroll = selected;
            } else if (selected >= scroll + MAX_ROWS) {
                scroll = selected - MAX_ROWS + 1;
            }
        }
        scroll = Math.max(0, Math.min(max, scroll));
    }

    /** Opens the rename box on the selected mark. */
    private void beginRename() {
        if (selected < 0 || selected >= data.labels().size()) {
            return;
        }
        endManual(false);
        renaming = true;
        nameBox = new EditBox(this.font, 0, 0, contentW - 4, 12,
                Component.translatable("tvatech.tempad.rename"));
        nameBox.setMaxLength(com.tvatech.system.TvaMarks.MAX_LABEL);
        nameBox.setValue(data.labels().get(selected));
        nameBox.setResponder(text -> { });
        nameBox.setFocused(true);
        nameBox.setCanLoseFocus(false);
    }

    private void endRename(boolean save) {
        if (save && nameBox != null && selected >= 0) {
            send(TvaNetwork.MENU_RENAME_MARK, nameBox.getValue());
        }
        renaming = false;
        nameBox = null;
    }

    /** Enters the MANUAL view. */
    private void beginManual() {
        endRename(false);
        manual = true;
        boolean fresh = xBox == null;
        if (fresh) {
            xBox = new EditBox(this.font, 0, 0, contentW - 26, BOX_H, Component.literal("X"));
            yBox = new EditBox(this.font, 0, 0, contentW - 26, BOX_H, Component.literal("Y"));
            zBox = new EditBox(this.font, 0, 0, contentW - 26, BOX_H, Component.literal("Z"));
            dimBox = new EditBox(this.font, 0, 0, contentW - 26, BOX_H, Component.literal("dim"));
            xBox.setMaxLength(9);
            yBox.setMaxLength(9);
            zBox.setMaxLength(9);
            dimBox.setMaxLength(128);
            // Start at where you stand, so opening MANUAL and pressing
            // ADD MARK is simply "mark this spot" - the old button's job.
            var spot = net.minecraft.client.Minecraft.getInstance().player;
            if (spot != null) {
                var pos = spot.blockPosition();
                xBox.setValue(String.valueOf(pos.getX()));
                yBox.setValue(String.valueOf(pos.getY()));
                zBox.setValue(String.valueOf(pos.getZ()));
                dimBox.setValue(spot.level().dimension().identifier().toString());
            } else {
                xBox.setValue("0");
                yBox.setValue("0");
                zBox.setValue("0");
                dimBox.setValue("minecraft:overworld");
            }
        }
        if (xBox.getValue().isEmpty()) {
            xBox.setValue("0");
        }
        if (yBox.getValue().isEmpty()) {
            yBox.setValue("0");
        }
        if (zBox.getValue().isEmpty()) {
            zBox.setValue("0");
        }
        if (dimBox.getValue().isEmpty()) {
            dimBox.setValue("minecraft:overworld");
        }
        xBox.setFocused(true);
        yBox.setFocused(false);
        zBox.setFocused(false);
        dimBox.setFocused(false);
        layoutManual();
    }

    private void endManual(boolean add) {
        if (add && manual && xBox != null) {
            send(TvaNetwork.MENU_MANUAL_MARK);
        }
        manual = false;
        xBox = null;
        yBox = null;
        zBox = null;
        dimBox = null;
    }

    /** True when {@code (mx, my)} sits inside one of the MANUAL boxes. */
    private boolean overManualBox(int mx, int my) {
        return manual && hovered(mx, my, contentX, listY, contentW, BOX_STEP * 4);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
        layout();

        TvaUi.shell(graphics, UI, phoneX, phoneY, PHONE_W, PHONE_H);
        TvaUi.glass(graphics, UI, screenX, screenY, screenW, screenH);
        drawPage(graphics, mouseX, mouseY, partialTick);
        TvaUi.powerOn(graphics, UI, screenX, screenY, screenW, screenH);
    }

    private void drawPage(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        TvaUi.title(graphics, this.font, UI, title, contentX, contentY, contentW);

        if (portalPage != null) {
            portalPage.draw(graphics, mouseX, mouseY, partialTick);
            return;
        }
        if (!renaming) {
            drawPortalButton(graphics, mouseX, mouseY);
        }

        if (renaming) {
            drawRename(graphics, mouseX, mouseY, partialTick);
        } else if (manual) {
            drawManual(graphics, mouseX, mouseY, partialTick);
        } else {
            drawMarkList(graphics, mouseX, mouseY);
            drawSelected(graphics, mouseX, mouseY);
            drawTime(graphics, mouseX, mouseY);
        }
        drawButtons(graphics, mouseX, mouseY);
    }

    private void drawMarkList(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        List<String> labels = data.labels();
        int shown = Math.min(MAX_ROWS, labels.size());
        // Directions line up in a column of their own, left of the widest time.
        int times = 0;
        for (int i = scroll; i < Math.min(labels.size(), scroll + shown); i++) {
            times = Math.max(times, this.font.width(formatMark(i)));
        }
        int facingRight = contentX + contentW - 4 - Math.min(times, contentW - 56) - 6;

        for (int i = 0; i < shown; i++) {
            int index = scroll + i;
            if (index >= labels.size()) {
                break;
            }
            int ry = listY + i * ROW_H;
            boolean isSel = index == selected;
            boolean hover = mouseX >= contentX && mouseX < contentX + contentW
                    && mouseY >= ry && mouseY < ry + ROW_H;
            if (isSel) {
                graphics.fillGradient(contentX, ry, contentX + contentW, ry + ROW_H - 1, UI.hover(), UI.hoverLow());
                graphics.fill(contentX, ry, contentX + 2, ry + ROW_H - 1, UI.bright());
            } else {
                graphics.fill(contentX, ry, contentX + contentW, ry + ROW_H - 1, hover ? 0x60B8691E : 0x40000000);
                graphics.fill(contentX, ry + ROW_H - 2, contentX + contentW, ry + ROW_H - 1, 0x30D8862F);
            }
            String name = labels.get(index);
            // Long names give way to the coordinates rather than run off the
            // screen, and an arrow marks that there is more of the name.
            int room = facingRight - this.font.width("ANY") - 6 - (contentX + 5);
            String shown2 = this.font.plainSubstrByWidth(name, room);
            if (!shown2.equals(name)) {
                shown2 = this.font.plainSubstrByWidth(name, room - 12) + "...";
            }
            graphics.text(this.font, shown2, contentX + 5, ry + 2, isSel ? 0xFFFFE6B8 : TEXT, false);
            int facing = data.facings()[index];
            String way = facingName(facing);
            graphics.text(this.font, way, facingRight - (this.font.width("ANY") + this.font.width(way)) / 2, ry + 2,
                    facing < 0 ? TEXT_DIM : isSel ? 0xFFFFE6B8 : AMBER, false);
            // The day/time sits at the right edge, its own width wide, so a
            // long name can never walk into it: the two simply meet, each
            // trimmed to its own half of the row.
            String timeText = formatMark(index);
            int timeRoom = contentW - 56;
            if (this.font.width(timeText) > timeRoom) {
                timeText = this.font.plainSubstrByWidth(timeText, timeRoom);
            }
            graphics.text(this.font,
                    Component.literal(timeText),
                    contentX + contentW - 4 - this.font.width(timeText), ry + 2, isSel ? TEXT : TEXT_DIM, false);
        }

        if (labels.isEmpty()) {
            graphics.text(this.font, Component.translatable("tvatech.tempad.no_marks"),
                    contentX + 4, listY + 3, TEXT_DIM, false);
        }

        drawScrollbar(graphics, mouseX, mouseY, labels.size());
    }

    /**
     * A scrollbar down the right edge of the list.
     *
     * <p>Only drawn when there is more than one screenful of marks; the thumb is
     * draggable as well as clickable at the ends.</p>
     */
    private void drawScrollbar(GuiGraphicsExtractor graphics, int mouseX, int mouseY, int total) {
        if (total <= MAX_ROWS) {
            return;
        }
        int trackX = contentX + contentW - 2;
        int trackH = MAX_ROWS * ROW_H;
        graphics.fill(trackX, listY, trackX + 2, listY + trackH, 0xFF1A1006);

        int thumbH = Math.max(6, trackH * MAX_ROWS / total);
        int travel = trackH - thumbH;
        int thumbY = listY + (total <= MAX_ROWS ? 0 : travel * scroll / (total - MAX_ROWS));
        graphics.fill(trackX, thumbY, trackX + 2, thumbY + thumbH, AMBER);
    }

    private String formatMark(int index) {
        int hour = Math.floorMod(data.markedHours()[index], 24);
        int display = hour % 12;
        if (display == 0) {
            display = 12;
        }
        return String.format("d%d %d %s", data.markedDays()[index], display, hour < 12 ? "AM" : "PM");
    }

    private void drawSelected(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        TvaUi.panel(graphics, UI, contentX - 3, infoY, contentW + 6, infoH);
        if (selected >= 0 && selected < data.labels().size()) {
            graphics.text(this.font,
                    Component.literal("x=" + data.xs()[selected] + "  y=" + data.ys()[selected]
                            + "  z=" + data.zs()[selected]),
                    contentX + 3, infoY + 5, TEXT, false);
            graphics.text(this.font, Component.literal(shortDimension(selected)),
                    contentX + 3, infoY + infoH - 11, TEXT_DIM, false);
            drawButton(graphics, switchX(), infoY + 1, SWITCH_W, SWITCH_H,
                    Component.translatable("tvatech.tempad.face", facingName(data.facings()[selected])),
                    hovered(mouseX, mouseY, switchX(), infoY + 1, SWITCH_W, SWITCH_H), true);
            boolean floor = data.floors()[selected];
            TvaUi.button(graphics, this.font, UI, switchX(), infoY + 1 + SWITCH_H, SWITCH_W, SWITCH_H,
                    Component.translatable(floor ? "tvatech.tempad.floor_on" : "tvatech.tempad.floor_off"),
                    hovered(mouseX, mouseY, switchX(), infoY + 1 + SWITCH_H, SWITCH_W, SWITCH_H), true, floor);
        } else {
            graphics.text(this.font, Component.translatable("tvatech.tempad.select_hint"),
                    contentX + 3, infoY + 5, TEXT_DIM, false);
        }
    }

    private int switchX() {
        return contentX + contentW - SWITCH_W + 2;
    }

    private static String facingName(int facing) {
        return facing < 0 ? "ANY" : COMPASS[Math.round(facing / 45.0F) % 8];
    }

    /** Clockwise from north, then back to no direction at all. */
    private static int nextFacing(int facing) {
        if (facing < 0) {
            return 180;
        }
        int next = (Math.round(facing / 45.0F) + 1) * 45 % 360;
        return next == 180 ? -1 : next;
    }

    private String shortDimension(int index) {
        String dim = data.dimensions().get(index);
        int colon = dim.indexOf(':');
        return colon >= 0 ? dim.substring(colon + 1).replace('_', ' ') : dim;
    }

    private void drawTime(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        graphics.text(this.font, Component.translatable("tvatech.tempad.arrival"),
                contentX, arrivalY, TEXT, false);

        // toggle: set time / keep present
        int toggleW = TOGGLE_W;
        int toggleX = contentX + contentW - toggleW;
        drawButton(graphics, toggleX, arrivalY - 3, toggleW, BUTTON_H,
                Component.translatable(useTime ? "tvatech.tempad.time_on" : "tvatech.tempad.time_off"),
                hovered(mouseX, mouseY, toggleX, arrivalY - 3, toggleW, BUTTON_H), true);

        // Day stepper: "DAY" [-] 3 [+]. Locked while in PRESENT mode, and it
        // stops at the first day of the world.
        graphics.text(this.font, Component.literal("DAY"), contentX, dayRowY + 3, TEXT_DIM, false);
        boolean dayDown = day > FIRST_DAY;
        drawStep(graphics, mouseX, mouseY, dayRowY, DIAL_MINUS, -1, useTime && dayDown);
        graphics.text(this.font, Component.literal(String.valueOf(day)),
                contentX + DIAL_VALUE, dayRowY + 3, useTime ? AMBER : TEXT, false);
        drawStep(graphics, mouseX, mouseY, dayRowY, DIAL_PLUS, 1, useTime);

        // Time stepper: "TIME" [-] 2:00 PM [+]
        graphics.text(this.font, Component.literal("TIME"), contentX, timeRowY + 3, TEXT_DIM, false);
        drawStep(graphics, mouseX, mouseY, timeRowY, DIAL_MINUS, -1, useTime);
        graphics.text(this.font, Component.literal(clockText()),
                contentX + DIAL_VALUE, timeRowY + 3, useTime ? AMBER : TEXT, false);
        drawStep(graphics, mouseX, mouseY, timeRowY, DIAL_PLUS, 1, useTime);
    }

    /**
     * The MANUAL view: type in a mark by hand.
     *
     * <p>The mark list gives way to four boxes - coordinates and a dimension -
     * the way it gives way while renaming. The keyboard goes straight into the
     * first box; TAB hops to the next one and clicking anywhere in a box
     * selects it.</p>
     */
    private void drawManual(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        drawBoxRow(graphics, "X", xBox, listY + BOX_STEP * 0, mouseX, mouseY, partialTick);
        drawBoxRow(graphics, "Y", yBox, listY + BOX_STEP * 1, mouseX, mouseY, partialTick);
        drawBoxRow(graphics, "Z", zBox, listY + BOX_STEP * 2, mouseX, mouseY, partialTick);
        drawBoxRow(graphics, "DIM", dimBox, listY + BOX_STEP * 3, mouseX, mouseY, partialTick);

        TvaUi.panel(graphics, UI, contentX - 3, infoY + 4, contentW + 6, infoH - 2);
        graphics.text(this.font, Component.literal("ADD MARK saves this spot."),
                contentX + 3, infoY + 7, TEXT_DIM, false);
        graphics.text(this.font, Component.literal(dimSummary()),
                contentX + 3, infoY + infoH - 9, TEXT_DIM, false);

        drawTime(graphics, mouseX, mouseY);
    }

    /** One label + edit box line of the MANUAL view. */
    private void drawBoxRow(GuiGraphicsExtractor graphics, String label, EditBox box,
                            int y, int mouseX, int mouseY, float partialTick) {
        if (box == null) {
            return;
        }
        graphics.text(this.font, Component.literal(label), contentX, y + 3,
                box.isFocused() ? AMBER : TEXT_DIM, false);
        graphics.fill(contentX - 1, y - 1, contentX + 24, y + BOX_H, 0x60000000);
        box.extractWidgetRenderState(graphics, mouseX, mouseY, partialTick);
    }

    /** The dimension box, folded to the short form the list uses. */
    private String dimSummary() {
        String dim = dimBox != null ? dimBox.getValue().strip() : "";
        if (dim.isEmpty()) {
            return "";
        }
        if (!dim.contains(":")) {
            dim = "minecraft:" + dim;
        }
        int colon = dim.indexOf(':');
        return colon >= 0 ? dim.substring(colon + 1).replace('_', ' ') : dim;
    }

    /** One of the small [-] / [+] squares on a stepper row. */
    private void drawStep(GuiGraphicsExtractor graphics, int mouseX, int mouseY, int rowY,
                          int offset, int sign, boolean enabled) {
        int x = contentX + offset;
        drawButton(graphics, x, rowY, STEP_W, BUTTON_H, Component.literal(sign < 0 ? "-" : "+"),
                hovered(mouseX, mouseY, x, rowY, STEP_W, BUTTON_H), enabled);
    }

    /** Arrival times are whole hours, so there is no minute to show. */
    private String clockText() {
        int h = Math.floorMod(hour, 24);
        String suffix = h < 12 ? "AM" : "PM";
        int display = h % 12;
        if (display == 0) {
            display = 12;
        }
        return display + ":00 " + suffix;
    }

    private void drawButtons(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        int half = (contentW - 4) / 2;
        int third = (contentW - 8) / 3;
        boolean haveMark = !manual && !renaming && selected >= 0 && selected < data.labels().size();

        // Row 1: three buttons - MANUAL, rename (list view only), and the
        // Miss Minutes summon/dismiss toggle.
        TvaUi.button(graphics, this.font, UI, contentX, buttonsY, third, BUTTON_H,
                Component.literal("MANUAL"),
                hovered(mouseX, mouseY, contentX, buttonsY, third, BUTTON_H), true, manual);
        drawButton(graphics, contentX + third + 4, buttonsY, third, BUTTON_H,
                Component.translatable("tvatech.tempad.rename"),
                hovered(mouseX, mouseY, contentX + third + 4, buttonsY, third, BUTTON_H),
                haveMark);
        drawButton(graphics, contentX + (third + 4) * 2, buttonsY,
                contentW - (third + 4) * 2, BUTTON_H,
                Component.translatable("tvatech.tempad.minutes"),
                hovered(mouseX, mouseY, contentX + (third + 4) * 2, buttonsY,
                        contentW - (third + 4) * 2, BUTTON_H), true);

        int y2 = buttonsY + BUTTON_H + 4;
        // Row 2 left doubles as the manual view's submit button.
        drawButton(graphics, contentX, y2, half, BUTTON_H,
                manual ? Component.literal("ADD MARK")
                        : Component.translatable("tvatech.tempad.delete"),
                hovered(mouseX, mouseY, contentX, y2, half, BUTTON_H), true);
        // Row 2 right: the close in the manual view; everywhere else it is
        // the TIME CELLS switch, which runs the next doorway red.
        TvaUi.button(graphics, this.font, UI, contentX + half + 4, y2, half, BUTTON_H,
                manual ? Component.translatable("tvatech.tempad.close")
                        : Component.translatable(cellMode
                                ? "tvatech.tempad.cells_on" : "tvatech.tempad.cells_off"),
                hovered(mouseX, mouseY, contentX + half + 4, y2, half, BUTTON_H), true, cellMode && !manual);

        // Row 3: the one button that matters, and the way to the TVA and back.
        int y3 = y2 + BUTTON_H + 4;
        boolean canTravel = haveMark || manual || atEndOfTime();
        TvaUi.button(graphics, this.font, UI, contentX, y3, travelWidth(), BUTTON_H,
                Component.translatable("tvatech.tempad.travel"),
                hovered(mouseX, mouseY, contentX, y3, travelWidth(), BUTTON_H), canTravel, canTravel);
        int tvaX = contentX + travelWidth() + 4;
        drawButton(graphics, tvaX, y3, third, BUTTON_H,
                Component.translatable(atEndOfTime() ? "tvatech.tempad.home" : "tvatech.tempad.tva"),
                hovered(mouseX, mouseY, tvaX, y3, third, BUTTON_H), true);
    }

    /** TRAVEL shares its row with the TVA button, which is as wide as a button in row 1. */
    private int travelWidth() {
        return contentW - 4 - (contentW - 8) / 3;
    }

    /**
     * The rename box, drawn over the mark list.
     *
     * <p>The whole list is replaced rather than the box floating on top of it,
     * because a half-covered list you are editing names in is just noise.</p>
     */
    private void drawRename(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        graphics.text(this.font, Component.translatable("tvatech.tempad.rename_prompt"),
                contentX, listY + 3, TEXT, false);

        if (nameBox != null) {
            if (nameBox.getValue().isEmpty()) {
                String was = selected >= 0 && selected < data.labels().size()
                        ? data.labels().get(selected) : "";
                graphics.text(this.font,
                        this.font.plainSubstrByWidth(was, contentW - 8),
                        contentX + 4, infoY + 13, 0xFF6A5335, false);
            }
            nameBox.extractWidgetRenderState(graphics, mouseX, mouseY, partialTick);
        }

        int half = (contentW - 4) / 2;
        int okY = infoY + infoH + 4;
        drawButton(graphics, contentX, okY, half, BUTTON_H,
                Component.translatable("tvatech.tempad.confirm"),
                hovered(mouseX, mouseY, contentX, okY, half, BUTTON_H), true);
        drawButton(graphics, contentX + half + 4, okY, half, BUTTON_H,
                Component.translatable("tvatech.screen.cancel"),
                hovered(mouseX, mouseY, contentX + half + 4, okY, half, BUTTON_H), true);
    }

    /**
     * True when the player is standing past the first hour.
     *
     * <p>Out there the marks are all in another dimension and useless, so the
     * only thing TRAVEL can do is bring you home. The button still works, and
     * the server is what actually decides.</p>
     */
    private boolean atEndOfTime() {
        var level = net.minecraft.client.Minecraft.getInstance().level;
        return level != null && com.tvatech.system.TemPadMenu.TVA.equals(level.dimension());
    }

    private boolean hovered(int mouseX, int mouseY, int x, int y, int w, int h) {
        return mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
    }

    private void drawButton(GuiGraphicsExtractor graphics, int x, int y, int w, int h,
                            Component label, boolean hover, boolean enabled) {
        TvaUi.button(graphics, this.font, UI, x, y, w, h, label, hover, enabled, false);
    }

    // ------------------------------------------------------------------
    // Input
    // ------------------------------------------------------------------

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        layout();
        int mx = (int) event.x();
        int my = (int) event.y();

        if (portalPage != null) {
            portalPage.click(mx, my);
            return true;
        }
        if (!renaming && hovered(mx, my, contentX + contentW - PORTAL_BUTTON_W, contentY - 4,
                PORTAL_BUTTON_W, BUTTON_H)) {
            beginPortal();
            return true;
        }

        // The rename box swallows everything while it is open.
        if (renaming) {
            int half = (contentW - 4) / 2;
            int okY = infoY + infoH + 4;
            if (hovered(mx, my, contentX, okY, half, BUTTON_H)) {
                endRename(true);
                return true;
            }
            if (hovered(mx, my, contentX + half + 4, okY, half, BUTTON_H)
                    || hovered(mx, my, contentX + half + 4, buttonsY, half, BUTTON_H)) {
                endRename(false);
                return true;
            }
            if (nameBox != null) {
                nameBox.onClick(event, doubleClick);
            }
            return true;
        }

        if (manual) {
            // Buttons first - they sit below the boxes, so no overlap checks
            // are needed until one of them matches.
            if (clickButtons(mx, my)) {
                return true;
            }
            // Then the boxes: the box wins over any row it covers, since the
            // list is not even drawn here.
            if (xBox != null && xBox.mouseClicked(event, doubleClick)) {
                xBox.setFocused(true); yBox.setFocused(false); zBox.setFocused(false); dimBox.setFocused(false);
                return true;
            }
            if (yBox != null && yBox.mouseClicked(event, doubleClick)) {
                xBox.setFocused(false); yBox.setFocused(true); zBox.setFocused(false); dimBox.setFocused(false);
                return true;
            }
            if (zBox != null && zBox.mouseClicked(event, doubleClick)) {
                xBox.setFocused(false); yBox.setFocused(false); zBox.setFocused(true); dimBox.setFocused(false);
                return true;
            }
            if (dimBox != null && dimBox.mouseClicked(event, doubleClick)) {
                xBox.setFocused(false); yBox.setFocused(false); zBox.setFocused(false); dimBox.setFocused(true);
                return true;
            }
            return super.mouseClicked(event, doubleClick);
        }

        if (clickButtons(mx, my)) {
            return true;
        }

        // mark rows
        int shown = Math.min(MAX_ROWS, data.labels().size());
        for (int i = 0; i < shown; i++) {
            int ry = listY + i * ROW_H;
            if (hovered(mx, my, contentX, ry, contentW, ROW_H)) {
                selected = scroll + i;
                return true;
            }
        }

        // the selected mark's arrival switches
        if (selected >= 0 && selected < data.labels().size()) {
            if (hovered(mx, my, switchX(), infoY + 1, SWITCH_W, SWITCH_H)) {
                int next = nextFacing(data.facings()[selected]);
                data.facings()[selected] = next;
                TvaNetwork.sendToServer(new TvaNetwork.TemPadMenuActionPayload(
                        TvaNetwork.MENU_MARK_FACING, selected, 0, next, false, ""));
                return true;
            }
            if (hovered(mx, my, switchX(), infoY + 1 + SWITCH_H, SWITCH_W, SWITCH_H)) {
                boolean floor = !data.floors()[selected];
                data.floors()[selected] = floor;
                TvaNetwork.sendToServer(new TvaNetwork.TemPadMenuActionPayload(
                        TvaNetwork.MENU_MARK_FLOOR, selected, 0, 0, floor, ""));
                return true;
            }
        }

        // arrival-time toggle (present / set time)
        if (hovered(mx, my, contentX + contentW - TOGGLE_W, arrivalY - 3, TOGGLE_W, BUTTON_H)) {
            useTime = !useTime;
            return true;
        }

        // The day and time dials only work in SET TIME mode.
        if (useTime) {
            if (day > FIRST_DAY && hovered(mx, my, contentX + DIAL_MINUS, dayRowY, STEP_W, BUTTON_H)) {
                day = day - 1;
                return true;
            }
            if (hovered(mx, my, contentX + DIAL_PLUS, dayRowY, STEP_W, BUTTON_H)) {
                day = day + 1;
                return true;
            }
            if (hovered(mx, my, contentX + DIAL_MINUS, timeRowY, STEP_W, BUTTON_H)) {
                stepTime(-1);
                return true;
            }
            if (hovered(mx, my, contentX + DIAL_PLUS, timeRowY, STEP_W, BUTTON_H)) {
                stepTime(1);
                return true;
            }
        }

        return super.mouseClicked(event, doubleClick);
    }

    /**
     * The four button rows, in one place for list and manual views.
     *
     * <p>Only when it swallowed a click does it say so.</p>
     */
    private boolean clickButtons(int mx, int my) {
        int half = (contentW - 4) / 2;
        int third = (contentW - 8) / 3;
        int y2 = buttonsY + BUTTON_H + 4;
        int y3 = y2 + BUTTON_H + 4;

        if (hovered(mx, my, contentX, buttonsY, third, BUTTON_H)) {
            // The manual view's front door: turn it on anywhere, off while on.
            if (manual) {
                endManual(false);
            } else {
                beginManual();
            }
            return true;
        }
        if (hovered(mx, my, contentX + (third + 4) * 2, buttonsY,
                contentW - (third + 4) * 2, BUTTON_H)) {
            // Call Miss Minutes up, or wave her back to the Vault.
            send(TvaNetwork.MENU_MINUTES);
            return true;
        }
        if (manual && hovered(mx, my, contentX, y2, half, BUTTON_H)) {
            endManual(true);
            return true;
        }
        if (manual && hovered(mx, my, contentX + half + 4, y2, half, BUTTON_H)) {
            this.onClose();
            return true;
        }
        if (hovered(mx, my, contentX + travelWidth() + 4, y3, third, BUTTON_H)) {
            send(TvaNetwork.MENU_TVA);
            this.onClose();
            return true;
        }
        if (manual && hovered(mx, my, contentX, y3, travelWidth(), BUTTON_H)) {
            // Travelling from the manual view submits the boxes first, so the
            // door opens at the typed spot - at the current time of day,
            // because the manual view has no history dial of its own.
            endManual(true);
            send(TvaNetwork.MENU_TRAVEL);
            this.onClose();
            return true;
        }

        boolean haveMark = selected >= 0 && selected < data.labels().size();
        if (!manual && hovered(mx, my, contentX + third + 4, buttonsY, third, BUTTON_H)) {
            beginRename();
            return true;
        }
        if (!manual && selected >= 0 && hovered(mx, my, contentX, y2, half, BUTTON_H)) {
            send(TvaNetwork.MENU_DELETE_MARK);
            selected = -1;
            scroll = 0;
            return true;
        }
        if (!manual && hovered(mx, my, contentX + half + 4, y2, half, BUTTON_H)) {
            // The TIME CELLS switch: the next door this TemPad opens runs red.
            cellMode = !cellMode;
            return true;
        }
        if (!manual && hovered(mx, my, contentX, y3, travelWidth(), BUTTON_H)) {
            send(TvaNetwork.MENU_TRAVEL);
            this.onClose();
            return true;
        }
        return false;
    }

    /**
     * The wheel scrolls the mark list.
     *
     * <p>Only when the cursor is over the list, so the wheel does nothing
     * surprising while you are dialling in a day.</p>
     */
    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        layout();
        int total = data.labels().size();
        if (portalPage == null && total > MAX_ROWS
                && mouseX >= contentX && mouseX < contentX + contentW
                && mouseY >= listY && mouseY < listY + MAX_ROWS * ROW_H) {
            scroll -= (int) Math.signum(scrollY);
            clampScroll();
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
        if (portalPage != null) {
            if (event.key() == com.mojang.blaze3d.platform.InputConstants.KEY_ESCAPE) {
                portalPage = null;
            } else {
                portalPage.hexBox().keyPressed(event);
            }
            return true;
        }
        if (renaming) {
            if (event.key() == com.mojang.blaze3d.platform.InputConstants.KEY_ESCAPE) {
                endRename(false);
                return true;
            }
            if (nameBox != null && nameBox.keyPressed(event)) {
                return true;
            }
            return true;
        }
        if (manual) {
            if (event.key() == com.mojang.blaze3d.platform.InputConstants.KEY_ESCAPE) {
                endManual(false);
                return true;
            }
            if (xBox != null && xBox.keyPressed(event)) {
                return true;
            }
            if (yBox != null && yBox.keyPressed(event)) {
                return true;
            }
            if (zBox != null && zBox.keyPressed(event)) {
                return true;
            }
            if (dimBox != null && dimBox.keyPressed(event)) {
                return true;
            }
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean charTyped(net.minecraft.client.input.CharacterEvent event) {
        if (portalPage != null) {
            return portalPage.hexBox().charTyped(event);
        }
        if (renaming && nameBox != null) {
            return nameBox.charTyped(event);
        }
        if (manual) {
            if (xBox != null && xBox.charTyped(event)) {
                return true;
            }
            if (yBox != null && yBox.charTyped(event)) {
                return true;
            }
            if (zBox != null && zBox.charTyped(event)) {
                return true;
            }
            if (dimBox != null && dimBox.charTyped(event)) {
                return true;
            }
            return true;
        }
        return super.charTyped(event);
    }

    private void send(int action) {
        send(action, "");
    }

    private void send(int action, String name) {
        int mx = 0;
        int my = 0;
        int mz = 0;
        String mdim = "";
        if (manual && xBox != null) {
            mx = parseIntOrZero(xBox.getValue());
            my = parseIntOrZero(yBox.getValue());
            mz = parseIntOrZero(zBox.getValue());
            mdim = dimBox != null ? dimBox.getValue().strip() : "";
        }
        TvaNetwork.sendToServer(new TvaNetwork.TemPadMenuActionPayload(
                action, selected, day, hour, useTime, name, mx, my, mz, mdim,
                cellMode));
    }

    /** A box that has not been typed into yet counts as zero. */
    private static int parseIntOrZero(String text) {
        try {
            return Integer.parseInt(text.strip());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** The dial moves in whole hours, wrapping around midnight. */
    private void stepTime(int hours) {
        hour = Math.floorMod(hour + hours, 24);
    }
}
