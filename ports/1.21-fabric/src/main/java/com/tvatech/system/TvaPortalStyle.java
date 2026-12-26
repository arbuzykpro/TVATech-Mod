package com.tvatech.system;

import com.tvatech.TvaConfig;
import com.tvatech.util.TvaData;
import net.minecraft.server.level.ServerPlayer;

import java.util.Locale;

/**
 * Look and feel of the animated TVA time portal.
 *
 * <p>Every player has their own {@link Look}, set from the TemPad's PORTAL page
 * or with {@code /tva portal ...} and saved with the player. Players who never
 * touched it get the server's default, which comes from {@link TvaConfig}. Each
 * doorway copies the look when it opens, so a standing portal keeps the one it
 * was dialled with.</p>
 */
public final class TvaPortalStyle {

    private TvaPortalStyle() {}

    /** Animation names, in the order of their numeric ids on the entity. */
    public static final String[] ANIMATIONS = {
            "iris", "slit", "expand", "wipe", "bloom", "spiral"
    };

    public static final int IRIS = 0;
    public static final int SLIT = 1;
    public static final int EXPAND = 2;
    public static final int WIPE = 3;
    public static final int BLOOM = 4;
    public static final int SPIRAL = 5;

    /** The Authority's warm amber, and the red of a time-cell trap. */
    public static final int DEFAULT_COLOR = 0xFFA23A;
    public static final int DEFAULT_CELL_COLOR = 0xFF2A18;

    public static final int MIN_TICKS = 2;
    public static final int MAX_TICKS = 120;

    /** The look the mod ships with. */
    public static final Look FACTORY = new Look(DEFAULT_COLOR, DEFAULT_CELL_COLOR, IRIS, IRIS, 14, 16);

    private static final String KEY_COLOR = "tva_portal_color";
    private static final String KEY_CELL_COLOR = "tva_portal_cell_color";
    /** Animations and ticks packed together. Never 0 once a look is saved. */
    private static final String KEY_MOTION = "tva_portal_motion";
    private static final int MOTION_SAVED = 1 << 30;

    private static Look defaults = FACTORY;

    /** One complete portal style. Out-of-range values are pulled into range. */
    public record Look(int color, int cellColor, int openAnim, int closeAnim,
                       int openTicks, int closeTicks) {

        public Look {
            color &= 0xFFFFFF;
            cellColor &= 0xFFFFFF;
            openAnim = clamp(openAnim, 0, ANIMATIONS.length - 1);
            closeAnim = clamp(closeAnim, 0, ANIMATIONS.length - 1);
            openTicks = clamp(openTicks, MIN_TICKS, MAX_TICKS);
            closeTicks = clamp(closeTicks, MIN_TICKS, MAX_TICKS);
        }

        public int color(boolean cell) {
            return cell ? cellColor : color;
        }

        public Look withColor(boolean cell, int rgb) {
            return new Look(cell ? color : rgb, cell ? rgb : cellColor,
                    openAnim, closeAnim, openTicks, closeTicks);
        }

        public Look withOpen(int anim, int ticks) {
            return new Look(color, cellColor, anim, closeAnim, ticks, closeTicks);
        }

        public Look withClose(int anim, int ticks) {
            return new Look(color, cellColor, openAnim, anim, openTicks, ticks);
        }

        /** Compact text form, for the TemPad's packets. */
        public String encode() {
            return color + "," + cellColor + "," + openAnim + "," + closeAnim
                    + "," + openTicks + "," + closeTicks;
        }

        /** Reads {@link #encode()} back, or returns null for anything else. */
        public static Look decode(String text) {
            String[] parts = text == null ? new String[0] : text.split(",");
            if (parts.length != 6) {
                return null;
            }
            int[] v = new int[6];
            try {
                for (int i = 0; i < v.length; i++) {
                    v[i] = Integer.parseInt(parts[i]);
                }
            } catch (NumberFormatException e) {
                return null;
            }
            return new Look(v[0], v[1], v[2], v[3], v[4], v[5]);
        }

        /** A human-readable summary for {@code /tva portal}. */
        public String describe() {
            return "color " + hex(color) + ", cell " + hex(cellColor)
                    + ", open " + animName(openAnim) + " (" + openTicks + "t)"
                    + ", close " + animName(closeAnim) + " (" + closeTicks + "t)";
        }
    }

    // ------------------------------------------------------------------
    // Whose look
    // ------------------------------------------------------------------

    /** Reads the server default from the config cache. */
    public static void sync() {
        defaults = new Look(
                parseColor(TvaConfig.portalColor, DEFAULT_COLOR),
                parseColor(TvaConfig.portalCellColor, DEFAULT_CELL_COLOR),
                Math.max(IRIS, animId(TvaConfig.portalOpenAnimation)),
                Math.max(IRIS, animId(TvaConfig.portalCloseAnimation)),
                TvaConfig.portalOpenTicks > 0 ? TvaConfig.portalOpenTicks : FACTORY.openTicks(),
                TvaConfig.portalCloseTicks > 0 ? TvaConfig.portalCloseTicks : FACTORY.closeTicks());
    }

    /** What players get until they pick something themselves. */
    public static Look defaults() {
        return defaults;
    }

    /** Changes the server default and writes it to the config file. */
    public static void setDefaults(Look look) {
        defaults = look;
        TvaConfig.savePortalStyle(look);
    }

    public static Look of(ServerPlayer player) {
        int motion = TvaData.entityInt(player, KEY_MOTION, 0);
        if ((motion & MOTION_SAVED) == 0) {
            return defaults;
        }
        return new Look(TvaData.entityInt(player, KEY_COLOR, 0),
                TvaData.entityInt(player, KEY_CELL_COLOR, 0),
                motion & 0xF, motion >> 4 & 0xF, motion >> 8 & 0xFF, motion >> 16 & 0xFF);
    }

    public static void save(ServerPlayer player, Look look) {
        TvaData.setEntityInt(player, KEY_COLOR, look.color());
        TvaData.setEntityInt(player, KEY_CELL_COLOR, look.cellColor());
        TvaData.setEntityInt(player, KEY_MOTION, MOTION_SAVED | look.openAnim()
                | look.closeAnim() << 4 | look.openTicks() << 8 | look.closeTicks() << 16);
    }

    /** Back to following the server default. */
    public static void reset(ServerPlayer player) {
        TvaData.removeEntity(player, KEY_COLOR);
        TvaData.removeEntity(player, KEY_CELL_COLOR);
        TvaData.removeEntity(player, KEY_MOTION);
    }

    /** Carries a saved look over to the new body after a death. */
    public static void copy(ServerPlayer from, ServerPlayer to) {
        if ((TvaData.entityInt(from, KEY_MOTION, 0) & MOTION_SAVED) != 0) {
            save(to, of(from));
        }
    }

    // ------------------------------------------------------------------
    // Names and colours
    // ------------------------------------------------------------------

    /** The animation's id, or -1 when there is no such animation. */
    public static int animId(String name) {
        String key = name == null ? "" : name.trim().toLowerCase(Locale.ROOT);
        for (int i = 0; i < ANIMATIONS.length; i++) {
            if (ANIMATIONS[i].equals(key)) {
                return i;
            }
        }
        return -1;
    }

    public static String animName(int id) {
        return ANIMATIONS[clamp(id, 0, ANIMATIONS.length - 1)];
    }

    /** Accepts {@code #RRGGBB}, {@code RRGGBB} or {@code 0xRRGGBB}. */
    public static int parseColor(String text, int fallback) {
        String value = text == null ? "" : text.trim();
        if (value.startsWith("#")) {
            value = value.substring(1);
        } else if (value.regionMatches(true, 0, "0x", 0, 2)) {
            value = value.substring(2);
        }
        return value.matches("[0-9a-fA-F]{6}") ? Integer.parseInt(value, 16) : fallback;
    }

    /** Formats an RGB value as {@code #RRGGBB}. */
    public static String hex(int rgb) {
        return String.format("#%06X", rgb & 0xFFFFFF);
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}
