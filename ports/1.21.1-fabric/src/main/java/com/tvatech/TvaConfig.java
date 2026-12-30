package com.tvatech;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.tvatech.system.TvaPortalStyle;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * All tunables live here.
 *
 * <p>The Forge build read these from a TOML config file. These ports keep the
 * exact same field names and defaults as plain constants, plus a small JSON
 * config ({@code config/tvatech.json}) for the portal's colour and animation
 * settings and the {@code noodleEnabled} switch.</p>
 */
public final class TvaConfig {

    private TvaConfig() {}

    private static final Path CONFIG_FILE = Paths.get("config", "tvatech.json");

    // --- general ----------------------------------------------------------
    public static boolean allowPruning = true;
    public static boolean allowTemporalHop = true;
    /** Loki-style slips after heavy TemPad use. */
    public static boolean timeGlitchEnabled = true;
    /** Travelling on while badly time-sick can spaghettify you. */
    public static boolean noodleEnabled = true;
    /** Pruned players land in the Void. When off they simply wake up at home. */
    public static boolean voidEnabled = true;
    /** People work at the TVA, and Mobius hands out variant hunts. */
    public static boolean tvaStaff = true;
    /** Too much time travel grows a branch, and brings the Minutemen. */
    public static boolean nexusEvents = true;
    /** An overfed Temporal Loom blows up. When off it only shuts down. */
    public static boolean loomExplodes = true;
    public static boolean shiftWorldTime = true;
    public static int travelAnimationTicks = 30;
    public static int timeShiftHours = 6;

    // --- tempad -----------------------------------------------------------
    public static int tempadMaxCharge = 5;
    public static int hopCost = 1;
    public static int hopCooldownTicks = 20;
    public static int batteryCharge = 2;

    // --- chrono freeze ----------------------------------------------------
    public static int freezeRadius = 8;
    public static int freezeDurationTicks = 200;
    public static int freezeCooldownTicks = 400;
    public static int freezeCost = 2;
    public static boolean freezeRequiresReactor = true;
    public static int reactorRange = 12;
    public static double nauseaChance = 0.3;
    public static int nauseaDurationTicks = 300;

    // --- timeline ---------------------------------------------------------
    public static boolean timelineBlocks = true;
    /**
     * Let trips to the past change the world on servers too. Everybody shares
     * that world: one traveller takes away what the others built since then.
     */
    public static boolean multiplayerRewind = false;
    public static int timelineSweepTicks = 40;
    public static int timelineMaxEntries = 200000;

    // --- variants ---------------------------------------------------------
    public static int timelineLogSize = 12;
    public static boolean announceTimeline = false;

    // --- animated portal --------------------------------------------------
    public static String portalColor = "#FFA23A";
    public static String portalCellColor = "#FF2A18";
    public static String portalOpenAnimation = "iris";
    public static String portalCloseAnimation = "iris";
    public static int portalOpenTicks = 14;
    public static int portalCloseTicks = 16;

    // --- miss minutes (the AI) --------------------------------------------
    /** Chat prefix that addresses her. */
    public static String minutesPrefix = "mm";
    /** OpenAI-compatible chat endpoint. Empty key = scripted brain only. */
    public static String minutesApiUrl = "https://api.openai.com/v1/chat/completions";
    public static String minutesApiKey = "";
    public static String minutesModel = "gpt-4o-mini";
    public static int minutesTimeoutSeconds = 15;

    /** Reads config/tvatech.json if present, then refreshes the live portal style. */
    public static void load() {
        try {
            if (Files.isRegularFile(CONFIG_FILE)) {
                String text = Files.readString(CONFIG_FILE, StandardCharsets.UTF_8);
                JsonObject json = JsonParser.parseString(text).getAsJsonObject();
                portalColor = string(json, "portalColor", portalColor);
                portalCellColor = string(json, "portalCellColor", portalCellColor);
                portalOpenAnimation = string(json, "portalOpenAnimation", portalOpenAnimation);
                portalCloseAnimation = string(json, "portalCloseAnimation", portalCloseAnimation);
                portalOpenTicks = integer(json, "portalOpenTicks", portalOpenTicks);
                portalCloseTicks = integer(json, "portalCloseTicks", portalCloseTicks);
                JsonElement noodle = json.get("noodleEnabled");
                noodleEnabled = noodle == null || !"false".equalsIgnoreCase(noodle.getAsString());
                voidEnabled = toggle(json, "voidEnabled");
                tvaStaff = toggle(json, "tvaStaff");
                nexusEvents = toggle(json, "nexusEvents");
                loomExplodes = toggle(json, "loomExplodes");
                multiplayerRewind = "true".equalsIgnoreCase(string(json, "multiplayerRewind", "false"));
                if (json.get("multiplayerRewind") == null || noodle == null || json.get("voidEnabled") == null || json.get("loomExplodes") == null
                        || json.get("tvaStaff") == null || json.get("nexusEvents") == null) {
                    save();
                }
            } else {
                save();
            }
        } catch (Exception ignored) {
            // A missing or broken config simply keeps the defaults.
        }
        TvaPortalStyle.sync();
    }

    /** Writes a new default portal style to config/tvatech.json. */
    public static void savePortalStyle(TvaPortalStyle.Look look) {
        portalColor = TvaPortalStyle.hex(look.color());
        portalCellColor = TvaPortalStyle.hex(look.cellColor());
        portalOpenAnimation = TvaPortalStyle.animName(look.openAnim());
        portalCloseAnimation = TvaPortalStyle.animName(look.closeAnim());
        portalOpenTicks = look.openTicks();
        portalCloseTicks = look.closeTicks();
        save();
    }

    private static void save() {
        try {
            JsonObject json = new JsonObject();
            json.addProperty("portalColor", portalColor);
            json.addProperty("portalCellColor", portalCellColor);
            json.addProperty("portalOpenAnimation", portalOpenAnimation);
            json.addProperty("portalCloseAnimation", portalCloseAnimation);
            json.addProperty("portalOpenTicks", portalOpenTicks);
            json.addProperty("portalCloseTicks", portalCloseTicks);
            json.addProperty("noodleEnabled", noodleEnabled);
            json.addProperty("voidEnabled", voidEnabled);
            json.addProperty("tvaStaff", tvaStaff);
            json.addProperty("nexusEvents", nexusEvents);
            json.addProperty("loomExplodes", loomExplodes);
            json.addProperty("multiplayerRewind", multiplayerRewind);
            Path parent = CONFIG_FILE.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            Files.writeString(CONFIG_FILE, new com.google.gson.GsonBuilder().setPrettyPrinting().create().toJson(json),
                    StandardCharsets.UTF_8);
        } catch (Exception ignored) {
            // Runtime changes still apply even if the config directory is read-only.
        }
    }

    /** On, unless it says false. */
    private static boolean toggle(JsonObject json, String key) {
        JsonElement value = json.get(key);
        return value == null || !value.isJsonPrimitive() || !"false".equalsIgnoreCase(value.getAsString());
    }

    private static String string(JsonObject json, String key, String fallback) {
        JsonElement value = json.get(key);
        return value != null && value.isJsonPrimitive() ? value.getAsString() : fallback;
    }

    private static int integer(JsonObject json, String key, int fallback) {
        JsonElement value = json.get(key);
        if (value != null && value.isJsonPrimitive()) {
            try {
                return value.getAsInt();
            } catch (NumberFormatException ignored) {
                return fallback;
            }
        }
        return fallback;
    }
}
