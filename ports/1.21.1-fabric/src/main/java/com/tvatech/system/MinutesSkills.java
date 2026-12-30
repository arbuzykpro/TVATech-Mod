package com.tvatech.system;

import com.tvatech.TvaConfig;
import com.tvatech.util.TvaData;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The things Miss Minutes can do and look up, decided by plain rules.
 *
 * <p>Only the player's own words lead here. Nothing her language model says
 * can open a door or touch a mark.</p>
 */
final class MinutesSkills {

    private MinutesSkills() {}

    private static final Pattern HOW_TO = Pattern.compile("^(?:how|what|why|where|when|who)\\b.*");
    private static final Pattern SAVE_MARK = Pattern.compile(
            "\\b(?:save|make|add|set|drop|create|remember)\\b.*\\b(?:mark|place|spot|here|location)\\b"
                    + "(?:.*?\\b(?:called|named|as)\\s+(.+))?");
    private static final Pattern LIST_MARKS = Pattern.compile(
            "\\b(?:list|show|which|what|tell)\\b.*\\b(?:marks|places|locations)\\b|^(?:my )?marks\\W*$");
    private static final Pattern GO = Pattern.compile(
            "\\b(?:open|take me|send me|bring me|teleport|tp|go|get me)\\b");
    private static final Pattern MARK_NUMBER = Pattern.compile("\\b(?:mark|number)[ -]?0*(\\d{1,2})\\b");
    private static final Pattern ADVICE = Pattern.compile(
            "what (?:should|do|can) i do(?: now| next)?\\W*$|\\bam i (?:ok|okay|safe|dying|hurt|hungry)\\b"
                    + "|\\bmy (?:health|status|hunger)\\b|\\bhow am i doing\\b");

    /** Does or looks up what was asked; null when it was not that kind of message. */
    static String answer(ServerPlayer player, String message) {
        String m = message.toLowerCase(Locale.ROOT).strip();
        ServerLevel level = player.serverLevel();
        boolean howTo = HOW_TO.matcher(m).matches();

        if (LIST_MARKS.matcher(m).find()) {
            return listMarks(player);
        }
        if (!howTo && GO.matcher(m).find()) {
            String went = openDoor(player, m);
            if (went != null) {
                return went;
            }
        }
        Matcher save = SAVE_MARK.matcher(m);
        if (!howTo && save.find()) {
            return saveMark(player, level, save.group(1) == null ? "" : message.strip().substring(save.start(1)));
        }
        if (m.matches(".*\\bwhere am i\\b.*")) {
            BlockPos at = player.blockPosition();
            return "You're at " + at.getX() + ", " + at.getY() + ", " + at.getZ() + " in "
                    + dimension(level) + ", sug. I always know where you are.";
        }
        if (m.matches(".*\\bwhat (?:time|hour|day)\\b.*|.*\\bwhat's the (?:time|hour|day)\\b.*")) {
            long[] now = WorldTime.now(level);
            return "It is " + WorldTime.format(now[0], (int) now[1]) + ", hon. I'd know, I'm a clock.";
        }
        if (m.matches(".*\\bhow many\\b.*\\bbatter(?:y|ies)\\b.*")) {
            int count = TimeTravel.batteryCount(player);
            return count == 0 ? "Not a single chrono battery on you, sug. That's not a plan, that's a cry for help."
                    : "You've got " + count + " chrono " + (count == 1 ? "battery" : "batteries") + " on you, hon.";
        }
        if (m.matches(".*\\b(?:what|which) variant am i\\b.*|.*\\bmy variant\\b.*")) {
            return "You're variant #" + TvaData.variantOf(player) + ", sug. It's not a compliment, it's bookkeeping.";
        }
        if (m.matches(".*\\b(?:what (?:should|do|can) i do(?: next| now)?|what(?:'s| is) next|guide me|show me the guide|where do i start)\\b.*")) {
            Guide.open(player);
            return "Here's your file, hon. Follow the arrow!";
        }
        if (ADVICE.matcher(m).find()) {
            return advice(player, level);
        }
        return null;
    }

    private static String listMarks(ServerPlayer player) {
        List<TvaMarks.Mark> marks = TvaMarks.of(player);
        if (marks.isEmpty()) {
            return "No marks yet, sug. Say '" + TvaConfig.minutesPrefix + " save a mark' and I'll file this spot.";
        }
        StringBuilder out = new StringBuilder("On file, hon: ");
        for (int i = 0; i < marks.size(); i++) {
            out.append(i == 0 ? "" : ", ").append(marks.get(i).label());
        }
        return out.append(".").toString();
    }

    private static String saveMark(ServerPlayer player, ServerLevel level, String name) {
        BlockPos safe = TimeTravel.nearestSafe(level, player.blockPosition());
        TvaMarks.add(player, level, safe.getX(), safe.getY(), safe.getZ());
        int last = TvaMarks.of(player).size() - 1;
        String label = name.replaceAll("[^\\p{L}\\p{N} _'-]", "").strip()
                .replaceFirst("(?i)^(?:my|the|a)\\s+", "");
        if (label.length() > TvaMarks.MAX_LABEL) {
            label = label.substring(0, TvaMarks.MAX_LABEL).strip();
        }
        if (!label.isEmpty()) {
            TvaMarks.rename(player, last, label);
        }
        TvaMarks.Mark mark = TvaMarks.at(player, last);
        return "Filed and stamped, sug! This spot is " + (mark == null ? "saved" : mark.label()) + " now.";
    }

    /** Null when no door was meant, so "go away" stays conversation. */
    private static String openDoor(ServerPlayer player, String m) {
        List<TvaMarks.Mark> marks = TvaMarks.of(player);
        int index = -1;
        for (int i = 0; i < marks.size(); i++) {
            String label = marks.get(i).label().toLowerCase(Locale.ROOT);
            // The longest name wins, so "base two" is not mistaken for "base".
            if (Pattern.compile("(?<![\\p{L}\\p{N}])" + Pattern.quote(label) + "(?![\\p{L}\\p{N}])").matcher(m).find()
                    && (index < 0 || label.length() > marks.get(index).label().length())) {
                index = i;
            }
        }
        Matcher number = MARK_NUMBER.matcher(m);
        if (index < 0 && number.find()) {
            String label = String.format("MARK-%02d", Integer.parseInt(number.group(1)));
            for (int i = 0; i < marks.size(); i++) {
                if (marks.get(i).label().equalsIgnoreCase(label)) {
                    index = i;
                }
            }
        }
        if (index < 0) {
            if (!m.matches(".*\\b(?:door|portal|mark)\\b.*")) {
                return null;
            }
            return marks.isEmpty() ? "I'd love to, sug, but you've no marks saved. Say '" + TvaConfig.minutesPrefix
                    + " save a mark' somewhere first." : "A door to where, hon? " + listMarks(player);
        }
        if (!TemPadMenu.holdsTemPad(player)) {
            return "Hold your TemPad first, sug. I bring the charm, it brings the door.";
        }
        String label = marks.get(index).label();
        TemPadMenu.travelToMark(player, index);
        return TimedoorPortal.isOpen(player) ? "One door to " + label + ", coming right up! Mind the edges, hon."
                : "I put the request in for " + label + ", sug. No promises about the paperwork.";
    }

    private static String advice(ServerPlayer player, ServerLevel level) {
        if (TimeCells.isHeld(player.getUUID())) {
            return "You're in a time cell, sug. Open a door with your own TemPad, it's the only way out.";
        }
        if (player.getHealth() <= 8.0F) {
            return "You're down to " + Math.max(1, Math.round(player.getHealth() / 2.0F))
                    + " hearts, hon! Hide, eat something, and stop bleeding on the timeline.";
        }
        if (player.getFoodData().getFoodLevel() <= 8) {
            return "Eat something, sug. I can hear your stomach from the Vault.";
        }
        long hour = WorldTime.now(level)[1];
        if (level.dimension() == net.minecraft.world.level.Level.OVERWORLD && (hour >= 19 || hour < 6)) {
            return "It's night, hon. Get to a bed or behind a door before something with no paperwork finds you.";
        }
        if (!TimeTravel.hasPower(player, 1)) {
            return "You're fit as a fiddle, sug, but you've no chrono batteries. Craft a couple before your next trip.";
        }
        return "You're healthy, fed and charged, hon. Pick a mark and go cause a little trouble. I'll file it.";
    }

    private static String dimension(ServerLevel level) {
        String path = level.dimension().location().getPath();
        return path.equals("overworld") ? "the Overworld" : path.equals("the_nether") ? "the Nether"
                : path.equals("the_end") ? "the End" : path.replace('_', ' ');
    }
}
