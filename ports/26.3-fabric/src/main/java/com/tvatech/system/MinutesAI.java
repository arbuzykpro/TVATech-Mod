package com.tvatech.system;

import com.tvatech.TvaConfig;
import com.tvatech.ai.MinutesPersona;
import com.tvatech.network.TvaNetwork;
import com.tvatech.util.TvaData;
import com.tvatech.util.TvaFeedback;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import org.joml.Vector3f;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Miss Minutes, the AI.
 *
 * <p>Summoned from the TemPad or the Mobius Mobile, she appears as a
 * <b>temporal projection</b> - no entity, just animated particles only her
 * summoner can see (a projection tuned to one agent). She hovers at your
 * side, bobs, and the hands of her clock face read the actual world time.</p>
 *
 * <p>Her brain is <b>hybrid</b>. Out of the box she runs on a scripted
 * personality: keyword matching over a deep pool of TVA-flavoured lines,
 * always available, no internet needed. If {@code minutesApiKey} is set in
 * the config she upgrades to a real LLM (any OpenAI-compatible endpoint),
 * carrying her persona and a short window of your conversation with her.</p>
 *
 * <p>You talk to her in chat: start a line with {@code mm} (the prefix is
 * configurable), e.g. {@code mm how do I use the tempad}. Saying goodbye
 * dismisses her; so does the summon button again, logout, or death.</p>
 */
public final class MinutesAI {

    private MinutesAI() {}

    /** Gadget kinds, for flavour on the summon line. Matches MissMinutes kinds. */
    public static final int KIND_TEMPAD = 0;
    public static final int KIND_MOBILE = 1;

    private static final class Session {
        boolean active;
        int phase;
        long lastIdleLine;
        long chatCooldownUntil;
        /** Last few [user, reply] pairs, for the LLM brain only. */
        final ArrayDeque<String[]> memory = new ArrayDeque<>();
        /** The question her brain on the player's computer is working on; 0 when none. */
        int askedId;
        String asked;
        long askedUntil;
    }

    private static final Map<UUID, Session> SESSIONS = new HashMap<>();

    /** Answers to a chat line, held back until that line itself is on screen. */
    private static final ReplyQueue REPLIES = new ReplyQueue();
    /** True while a chat line is being answered. Server thread only. */
    private static boolean answering;

    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(6))
            .build();

    // Her two colours: TVA orange and face-white.
    private static final DustParticleOptions ORANGE =
            new DustParticleOptions(0xFFFF941A, 1.0F); // TVA orange
    private static final DustParticleOptions WHITE =
            new DustParticleOptions(0xFFFFF7E5, 0.6F); // face-white

    // ==================================================================
    // Summon / dismiss
    // ==================================================================

    /** The MINUTES button in either gadget menu. Summons her, or waves her off. */
    public static void toggle(ServerPlayer player, int gadgetKind) {
        Session s = session(player);
        if (s.active) {
            dismiss(player, s);
            return;
        }
        s.active = true;
        s.phase = 0;
        s.memory.clear();
        ServerLevel level = player.level() instanceof ServerLevel lvl ? lvl : null;
        if (level == null) return;
        level.playSound(null, player.blockPosition(), SoundEvents.NOTE_BLOCK_BELL.value(),
                SoundSource.PLAYERS, 0.9F, 1.5F);
        level.playSound(null, player.blockPosition(), SoundEvents.BELL_RESONATE,
                SoundSource.PLAYERS, 0.5F, 1.8F);
        burst(player, 26);
        speak(player, summonLine(gadgetKind, player));
        send(player, TvaNetwork.THINK_WAKE, "");
    }

    private static void dismiss(ServerPlayer player, Session s) {
        REPLIES.drop(player.getUUID());
        s.active = false;
        s.memory.clear();
        s.askedId = 0;
        send(player, TvaNetwork.THINK_SLEEP, "");
        ServerLevel level = player.level() instanceof ServerLevel lvl ? lvl : null;
        if (level == null) return;
        level.playSound(null, player.blockPosition(), SoundEvents.NOTE_BLOCK_BELL.value(),
                SoundSource.PLAYERS, 0.8F, 0.7F);
        level.sendParticles(ParticleTypes.CLOUD,
                hoverPos(player, s)[0], hoverPos(player, s)[1], hoverPos(player, s)[2],
                16, 0.25, 0.35, 0.25, 0.012);
        speak(player, pick(DISMISS_LINES));
    }

    private static Session session(ServerPlayer player) {
        return SESSIONS.computeIfAbsent(player.getUUID(), k -> new Session());
    }

    /** Anything still in flight must not outlive its agent. */
    public static void clear(UUID who) {
        REPLIES.drop(who);
        SESSIONS.remove(who);
    }

    // ==================================================================
    // The projection (per tick)
    // ==================================================================

    /** Advances every projection. Wired from the server-tick event. */
    public static void tick(MinecraftServer server) {
        REPLIES.tick((who, line) -> {
            ServerPlayer player = server.getPlayerList().getPlayer(who);
            if (player != null) {
                speakNow(player, line);
            }
        });
        if (SESSIONS.isEmpty()) {
            return;
        }
        long now = server.overworld() == null ? 0 : server.overworld().getGameTime();
        var it = SESSIONS.entrySet().iterator();
        while (it.hasNext()) {
            var entry = it.next();
            Session s = entry.getValue();
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            if (player == null || !s.active) {
                if (!s.active) {
                    it.remove();
                }
                continue;
            }
            s.phase++;
            if (server.getTickCount() % 2 == 0) {
                drawProjection(player, s);
            }
            if (s.askedId != 0 && now > s.askedUntil) {
                s.askedId = 0;
                speak(player, scripted(player, s.asked));
            }
            // A little idle orientation, now and then.
            if (now - s.lastIdleLine > 2400L
                    && ThreadLocalRandom.current().nextInt(100) < 4
                    && now > s.chatCooldownUntil) {
                s.lastIdleLine = now;
                speak(player, idleLine(player));
            }
        }
    }

    /** Where she floats: your right-hand side, a little above eye height, bobbing. */
    private static double[] hoverPos(ServerPlayer player, Session s) {
        double yaw = Math.toRadians(player.getYRot());
        // Player's right hand: for yaw 0 (facing south, +Z) it points west (-X).
        double rightX = -Math.cos(yaw);
        double rightZ = -Math.sin(yaw);
        double side = 1.35;
        double bob = Math.sin(s.phase * 0.09) * 0.08;
        return new double[]{
                player.getX() + rightX * side,
                player.getY() + 1.55 + bob,
                player.getZ() + rightZ * side
        };
    }

    /**
     * Her body, drawn in particles only her summoner can see: an orange clock
     * face standing upright, facing you, with hour and minute hands that read
     * the actual world time, two bright eyes, and a slow wave now and then.
     */
    private static void drawProjection(ServerPlayer player, Session s) {
        ServerLevel level = player.level() instanceof ServerLevel lvl ? lvl : null;
        if (level == null) return;
        double[] h = hoverPos(player, s);
        double hx = h[0], hy = h[1], hz = h[2];

        // The plane she lives in: her "right" points along the line from you
        // to her, so the face reads flat from where you stand.
        double toPlayerX = player.getX() - hx;
        double toPlayerZ = player.getZ() - hz;
        double len = Math.sqrt(toPlayerX * toPlayerX + toPlayerZ * toPlayerZ);
        if (len < 0.001) {
            return;
        }
        double bx = toPlayerX / len;
        double bz = toPlayerZ / len;

        double radius = 0.30;

        // The clock ring: ten orange beads.
        for (int i = 0; i < 10; i++) {
            double a = (Math.PI * 2 * i) / 10.0;
            level.sendParticles(player, ORANGE, true, false,
                    hx + bx * Math.cos(a) * radius,
                    hy + Math.sin(a) * radius,
                    hz + bz * Math.cos(a) * radius, 1, 0.0, 0.0, 0.0, 0.0);
        }

        // The hands, running on actual world time. 12 o'clock is up,
        // angles run clockwise (as clocks do, even temporal ones).
        long timeOfDayTicks = level.getOverworldClockTime() % 24000L;
        double hour24 = (timeOfDayTicks / 1000.0 + 6.0) % 24.0; // 0 ticks = 6:00
        double minutes = (timeOfDayTicks % 1000) / 1000.0 * 60.0;
        double hourAngle = ((hour24 % 12.0) + minutes / 60.0) / 12.0 * Math.PI * 2.0;
        double minuteAngle = (minutes / 60.0) * Math.PI * 2.0;
        drawHand(level, player, hx, hy, hz, bx, bz, hourAngle, radius * 0.55, WHITE);
        drawHand(level, player, hx, hy, hz, bx, bz, minuteAngle, radius * 0.8, WHITE);

        // Eyes: two bright dots up near the centre, and a wink now and then.
        double eyeUp = radius * 0.28;
        double eyeOut = radius * 0.38;
        double blink = (s.phase % 90) < 4 ? 0.05 : eyeUp;
        level.sendParticles(player, WHITE, true, false, hx - bx * eyeOut, hy + blink, hz - bz * eyeOut, 1, 0, 0, 0, 0);
        level.sendParticles(player, WHITE, true, false, hx + bx * eyeOut, hy + blink, hz + bz * eyeOut, 1, 0, 0, 0, 0);

        // A wave hello every so often: a little arc of sparks above her.
        int waveAt = (s.phase % 400);
        if (waveAt < 18) {
            double t = waveAt / 18.0;
            double swing = Math.sin(t * Math.PI);
            level.sendParticles(player, ParticleTypes.END_ROD, true, false,
                    hx + bx * (0.42 * swing), hy + radius + 0.12 + (1 - swing) * 0.1,
                    hz + bz * (0.42 * swing), 1, 0, 0, 0, 0);
        }

        // A faint temporal hum under her.
        if (s.phase % 20 == 0) {
            level.sendParticles(player, ParticleTypes.PORTAL, true, false, hx, hy - 0.15, hz,
                    2, 0.12, 0.05, 0.12, 0.005);
        }
    }

    private static void drawHand(ServerLevel level, ServerPlayer player,
                                 double hx, double hy, double hz, double bx, double bz,
                                 double angle, double length, DustParticleOptions dust) {
        // Clockwise from 12: screen-right and down as the angle grows.
        double sx = Math.sin(angle);
        double sy = -Math.cos(angle);
        for (int k = 1; k <= 3; k++) {
            double t = length * k / 3.0;
            level.sendParticles(player, dust, true, false,
                    hx + bx * sx * t, hy + sy * t, hz + bz * sx * t, 1, 0, 0, 0, 0);
        }
    }

    private static void burst(ServerPlayer player, int count) {
        ServerLevel level = player.level() instanceof ServerLevel lvl ? lvl : null;
        if (level == null) return;
        double[] h = hoverPos(player, session(player));
        level.sendParticles(player, ParticleTypes.ELECTRIC_SPARK, true, false,
                h[0], h[1], h[2], count, 0.4, 0.5, 0.4, 0.02);
    }

    // ==================================================================
    // The chat brain
    // ==================================================================

    /** Chat hook: answers anything addressed with the prefix (default "mm"). */
    public static void handleChat(ServerPlayer player, String raw) {
        answering = true;
        try {
            hear(player, raw);
        } finally {
            answering = false;
        }
    }

    private static void hear(ServerPlayer player, String raw) {
        String prefix = TvaConfig.minutesPrefix.toLowerCase(Locale.ROOT);
        // A Russian keyboard layout types "мм" in Cyrillic, which renders
        // pixel-identical to "mm" in chat - normalise before matching (the
        // swap is one character for one character, so indexes still align).
        String lower = raw.toLowerCase(Locale.ROOT).trim().replace((char) 0x043C, 'm');
        boolean addressed = lower.equals(prefix)
                || lower.startsWith(prefix + " ")
                || lower.startsWith(prefix + ",")
                || lower.startsWith(prefix + "!");
        if (!addressed) {
            return;
        }
        // Evidence for the log: the next "it did not work" tells us whether
        // this hook ran at all.
        com.tvatech.TVATech.LOG.info("TVA: Miss Minutes hears '{}' from {}",
                raw, player.getGameProfile().name());
        String message = raw.substring(Math.min(raw.length(),
                lower.startsWith(prefix + " ") ? prefix.length() + 1 : prefix.length())).trim();
        if (message.startsWith(",") || message.startsWith("!")) {
            message = message.substring(1).trim();
        }

        Session s = session(player);
        // Talking to thin air summons her first; she never ignores an agent.
        if (!s.active) {
            toggle(player, KIND_TEMPAD);
            if (message.isEmpty()) {
                return;
            }
        }

        long now = ((ServerLevel) player.level()).getGameTime();
        if (now < s.chatCooldownUntil) {
            return;
        }
        s.chatCooldownUntil = now + 20;

        if (message.isEmpty()) {
            speak(player, pick(WHAT_LINES));
            return;
        }
        String msgLower = message.toLowerCase(Locale.ROOT);
        if (msgLower.matches("(\\bbye\\b|\\bgoodbye\\b|\\bleave\\b|\\bdismiss(ed)?\\b|\\bthat'?s all\\b).*")) {
            dismiss(player, s);
            return;
        }

        if (msgLower.matches("(?:your )?brain\\W*")) {
            send(player, TvaNetwork.THINK_SETUP, "");
            return;
        }
        // Whatever has one right answer is never left to a language model.
        String known = MinutesSkills.answer(player, message);
        if (known == null) {
            known = MinutesRecipes.answer(player.level(), message);
        }
        if (known == null) {
            known = MinutesPersona.factFor(message);
        }
        if (known != null) {
            s.askedId = 0;
            speak(player, known);
        } else if (!TvaConfig.minutesApiKey.isBlank()) {
            llmRespond(player, s, message);
        } else {
            s.askedId = nextQuestion++;
            s.asked = message;
            s.askedUntil = now + ANSWER_TICKS;
            send(player, s.askedId, message.length() > 200 ? message.substring(0, 200) : message);
        }
    }

    /** A little longer than the player's computer allows itself. */
    private static final int ANSWER_TICKS = 35 * 20;

    private static int nextQuestion = TvaNetwork.THINK_FIRST_QUESTION;

    private static void send(ServerPlayer player, int id, String message) {
        if (player.connection != null) {
            TvaNetwork.sendToPlayer(player, new TvaNetwork.MinutesThinkPayload(id, message));
        }
    }

    /** Her answer comes back from the player's own computer, and only that player hears it. */
    public static void onThought(ServerPlayer player, TvaNetwork.MinutesThoughtPayload thought) {
        Session s = SESSIONS.get(player.getUUID());
        if (s == null || !s.active || s.askedId == 0 || s.askedId != thought.id()) {
            return;
        }
        s.askedId = 0;
        String reply = thought.reply().replaceAll("[\\p{Cntrl}\\u00a7]+", " ").strip();
        speak(player, reply.isEmpty() ? scripted(player, s.asked) : reply);
    }

    // ------------------------------------------------------------------
    // Scripted brain (always available, offline)
    // ------------------------------------------------------------------

    private static String scripted(ServerPlayer player, String message) {
        String m = message.toLowerCase(Locale.ROOT);
        ServerLevel level = player.level() instanceof ServerLevel lvl ? lvl : null;
        if (level == null) return DEFLECT_LINES[0];
        long[] clock = WorldTime.now(level);
        String hour = WorldTime.format(clock[0], (int) clock[1]);

        if (m.matches(".*(\\bhi\\b|\\bhello\\b|\\bhey\\b|\\bhowdy\\b).*")) {
            return pick(GREET_LINES).replace("%n", player.getGameProfile().name());
        }
        if (m.matches(".*(who are you|what are you|your name).*")) {
            return pick(INTRO_LINES);
        }
        if (m.matches(".*\\btempad\\b.*|.*\\btravel\\b.*|.*\\bjump\\b.*")) {
            return "You have " + TimeTravel.batteryCount(player)
                    + " chrono batteries in your inventory. Gadgets draw power from them, "
                    + "so keep a few on hand before you go making a mess of time, sug.";
        }
        if (m.matches(".*\\breset\\b.*")) {
            return pick(RESET_LINES);
        }
        if (m.matches(".*\\bfreeze\\b.*|.*\\bmobius\\b.*")) {
            return "Your Mobius Mobile can hold a whole street still for "
                    + (TvaConfig.freezeDurationTicks / 20) + " seconds, "
                    + (TvaConfig.freezeRequiresReactor ? "as long as an Arc Reactor is close by. " : "")
                    + "Very tidy. Try not to lock yourself in with them, sug.";
        }
        if (m.matches(".*\\bvariant\\b.*")) {
            return "You are variant #" + TvaData.variantOf(player)
                    + ". And before you ask: no, that is not a compliment, it is bookkeeping.";
        }
        if (m.matches(".*\\btimeline\\b.*|.*\\brecord\\b.*")) {
            return "Your timeline holds " + TvaData.timeline(player).size()
                    + " filed entries. Every jump, every reset - the Authority remembers, "
                    + "even when you would rather it did not.";
        }
        if (m.matches(".*\\btime\\b.*|.*\\bhour\\b.*|.*\\bclock\\b.*")) {
            return "It is " + hour + " where you stand, sug. My hands keep the hour "
                    + "so you do not have to squint at a clock.";
        }
        if (m.matches(".*\\btva\\b.*|.*\\bauthority\\b.*|.*\\bvault\\b.*")) {
            return pick(TVA_LINES);
        }
        if (m.matches(".*\\bjoke\\b.*|.*\\bfunny\\b.*")) {
            return pick(JOKE_LINES);
        }
        if (m.matches(".*(thank|thanks|appreciate).*")) {
            return pick(THANK_LINES);
        }
        if (m.matches(".*(\\blove\\b|\\bmarry\\b).*")) {
            return "Oh, sug. HR would have a field day with that. I am flattered, "
                    + "filed, and unavailable.";
        }
        if (m.matches(".*\\bhelp\\b.*|.*\\bwhat can you do\\b.*|.*\\bhow\\b.*")) {
            return "Ask me about the Tempad, the Reset Charge, the freeze, your "
                    + "variant or the hour. Prefix your line with '"
                    + TvaConfig.minutesPrefix + "' and I am all ears - well, all dial.";
        }
        return pick(DEFLECT_LINES);
    }

    private static net.minecraft.world.item.ItemStack gadget(ServerPlayer player) {
        var inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            var stack = inventory.getItem(i);
            if (stack.getItem() instanceof com.tvatech.item.TvaGadgetItem) {
                return stack;
            }
        }
        return net.minecraft.world.item.ItemStack.EMPTY;
    }

    // ------------------------------------------------------------------
    // LLM brain (optional, when an API key is configured)
    // ------------------------------------------------------------------

    private static void llmRespond(ServerPlayer player, Session s, String message) {
        MinecraftServer server = player.level().getServer();
        UUID who = player.getUUID();
        CompletableFuture.runAsync(() -> {
            String reply;
            try {
                reply = callLlm(player, s, message);
            } catch (Exception e) {
                com.tvatech.TVATech.LOG.debug("TVA: Minutes LLM brain unreachable: {}", e.toString());
                reply = scripted(player, message);
            }
            final String line = reply;
            server.execute(() -> {
                ServerPlayer again = server.getPlayerList().getPlayer(who);
                if (again == null) {
                    return;
                }
                Session live = SESSIONS.get(who);
                if (live != null) {
                    remember(live, message, line);
                }
                speak(again, line);
            });
        });
    }

    private static void remember(Session s, String user, String reply) {
        s.memory.addLast(new String[]{user, reply});
        while (s.memory.size() > 6) {
            s.memory.removeFirst();
        }
    }

    private static String callLlm(ServerPlayer player, Session s, String message) throws Exception {
        String userMsg = message.strip();
        if (userMsg.length() > 240) {
            userMsg = userMsg.substring(0, 240);
        }
        String sb = systemPrompt(player);

        StringBuilder messages = new StringBuilder();
        messages.append(messagesJson(sb, false));
        for (String[] pair : s.memory) {
            messages.append(',').append(messagesJson(pair[0], false));
            messages.append(',').append(messagesJson(pair[1], true));
        }
        messages.append(',').append(messagesJson(userMsg, false));

        String body = "{\"model\":\"" + TvaConfig.minutesModel
                + "\",\"messages\":[" + messages + "],\"max_tokens\":120,"
                + "\"temperature\":0.8}";

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(TvaConfig.minutesApiUrl))
                .timeout(Duration.ofSeconds(Math.max(3, TvaConfig.minutesTimeoutSeconds)))
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + TvaConfig.minutesApiKey)
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();

        HttpResponse<String> response = HTTP.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() / 100 != 2) {
            throw new IllegalStateException("LLM HTTP " + response.statusCode());
        }
        String content = extractJsonString(response.body(), "content");
        if (content == null || content.isBlank()) {
            throw new IllegalStateException("no content in LLM reply");
        }
        // Her voice is chatty; keep the reply to a couple of spoken lines.
        String trimmed = content.strip();
        if (trimmed.length() > 300) {
            trimmed = trimmed.substring(0, 300);
        }
        return trimmed;
    }

    private static String systemPrompt(ServerPlayer player) {
        ServerLevel level = player.level() instanceof ServerLevel lvl ? lvl : null;
        if (level == null) return "";
        long[] clock = WorldTime.now(level);
        return "You are Miss Minutes from the TVA (Time Variance Authority). You are a "
                + "cheerful animated orange clock with a perky Southern drawl, corporate-polite, "
                + "playful, and just slightly ominous beneath the sweetness. You call the player "
                + "'sug' or 'hon'. You know everything about the TVA, the Tempad, time cells, "
                + "reset charges, chrono freeze and pruning. Keep answers SHORT - one or two "
                + "spoken sentences, no emoji, no markdown, no lists. You are speaking out loud. "
                + "Current facts: the agent's name is " + player.getGameProfile().name()
                + ", variant #" + TvaData.variantOf(player) + ", the hour is "
                + WorldTime.format(clock[0], (int) clock[1]) + ", and they are in the "
                + level.dimension().identifier() + ".";
    }

    private static String messagesJson(String content, boolean assistant) {
        return "{\"role\":\"" + (assistant ? "assistant" : "user")
                + "\",\"content\":\"" + jsonEscape(content) + "\"}";
    }

    private static String jsonEscape(String in) {
        StringBuilder out = new StringBuilder(in.length() + 8);
        for (int i = 0; i < in.length(); i++) {
            char c = in.charAt(i);
            switch (c) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append(" ");
                case '\t' -> out.append(" ");
                default -> {
                    if (c < 0x20) {
                        out.append(String.format("\\u%04x", (int) c));
                    } else {
                        out.append(c);
                    }
                }
            }
        }
        return out.toString();
    }

    /** Pulls one string value out of a JSON body without a parser dependency. */
    private static String extractJsonString(String json, String key) {
        String needle = "\"" + key + "\":\"";
        int start = json.indexOf(needle);
        if (start < 0) {
            return null;
        }
        start += needle.length();
        StringBuilder out = new StringBuilder();
        for (int i = start; i < json.length(); i++) {
            char c = json.charAt(i);
            if (c == '\\' && i + 1 < json.length()) {
                char n = json.charAt(i + 1);
                switch (n) {
                    case 'n' -> out.append('\n');
                    case 't' -> out.append('\t');
                    case '"' -> out.append('"');
                    case '\\' -> out.append('\\');
                    case '/' -> out.append('/');
                    case 'u' -> {
                        if (i + 5 < json.length()) {
                            try {
                                out.append((char) Integer.parseInt(json.substring(i + 2, i + 6), 16));
                            } catch (NumberFormatException ignored) {
                                // keep going; a malformed escape is not fatal
                            }
                            i += 4;
                        }
                    }
                    default -> out.append(n);
                }
                i++;
            } else if (c == '"') {
                break;
            } else {
                out.append(c);
            }
        }
        return out.toString();
    }

    // ==================================================================
    // Speaking (her "voice": styled text + clockwork chimes)
    // ==================================================================

    /** For the rest of the mod to put words in her mouth, summoned or not. */
    static void say(ServerPlayer player, String line) {
        speak(player, line);
    }

    private static void speak(ServerPlayer player, String line) {
        if (answering || REPLIES.waiting(player.getUUID())) {
            REPLIES.add(player.getUUID(), line);
        } else {
            speakNow(player, line);
        }
    }

    private static void speakNow(ServerPlayer player, String line) {
        Session s = SESSIONS.get(player.getUUID());
        if (s != null) {
            s.chatCooldownUntil = Math.max(s.chatCooldownUntil,
                    ((ServerLevel) player.level()).getGameTime() + 5);
        }
        TvaFeedback.chat(player, Component.literal("[Miss Minutes] ")
                .withStyle(ChatFormatting.GOLD)
                .append(Component.literal(line).withStyle(ChatFormatting.WHITE)));
        ServerLevel level = player.level() instanceof ServerLevel lvl ? lvl : null;
        if (level == null) return;
        level.playSound(null, player.blockPosition(), SoundEvents.NOTE_BLOCK_BELL.value(),
                SoundSource.PLAYERS, 0.55F, 1.51F);
        double[] h = hoverPos(player, session(player));
        level.sendParticles(player, ParticleTypes.NOTE, true, false, h[0], h[1] + 0.35, h[2],
                2, 0.2, 0.1, 0.2, 0.6);
    }

    private static String pick(String[] lines) {
        return lines[ThreadLocalRandom.current().nextInt(lines.length)];
    }

    // ==================================================================
    // Proactive commentary (wired from the other systems)
    // ==================================================================

    /** Called when a TemPad jump lands. */
    public static void onArrived(ServerPlayer player) {
        Session s = SESSIONS.get(player.getUUID());
        if (s == null || !s.active || ThreadLocalRandom.current().nextInt(3) != 0) {
            return;
        }
        long[] clock = WorldTime.now((ServerLevel) player.level());
        speak(player, pick(ARRIVE_LINES).replace("%t",
                WorldTime.format(clock[0], (int) clock[1])));
    }

    /** Called when a Reset Charge is armed. She has opinions about that button. */
    public static void onResetArmed(ServerPlayer player, int radius) {
        Session s = SESSIONS.get(player.getUUID());
        if (s == null || !s.active) {
            return;
        }
        speak(player, "You armed a Reset Charge with radius " + radius
                + "?! Sug, that is the Vault's least favourite button and MY "
                + "least favourite sound. Ten seconds. Move.");
    }

    /** Called after a chrono freeze lands. */
    public static void onFreeze(ServerPlayer player, int locked) {
        Session s = SESSIONS.get(player.getUUID());
        if (s == null || !s.active || ThreadLocalRandom.current().nextInt(2) != 0) {
            return;
        }
        speak(player, locked > 0
                ? locked + " variants frozen mid-thought. The mailroom does that "
                  + "to me every quarter. Beautiful, isn't it?"
                : "Nothing in range to hold, sug. Even the flies filed a complaint.");
    }

    // ==================================================================
    // Line pools (her voice, in text)
    // ==================================================================

    private static final String[] GREET_LINES = {
            "Well hey there, %n! The Authority misses you already, and you have "
                    + "not even gone anywhere yet.",
            "Hey there, sug! Caught me between orientations - ask away.",
            "Hello, hon! Everything above board? The timeline says maybe, "
                    + "but timelines say a lot of things."
    };

    private static final String[] INTRO_LINES = {
            "Name's Miss Minutes - temporal animator, orientation officer, and "
                    + "the friendliest face on this or any clock!",
            "Miss Minutes, TVA asset #MM-1. I give the orientations, I keep the "
                    + "hours, and I never gossip. Officially.",
            "Just a humble animated clock with security clearance you would "
                    + "not believe, sug!"
    };

    private static final String[] TVA_LINES = {
            "The Time Variance Authority keeps one timeline tidy. It is the "
                    + "tidying that gets complicated, hon.",
            "The Vault runs on paperwork and chronovium. Mostly paperwork.",
            "Every hour is somebody's favourite hour. The Authority just "
                    + "happens to keep them ALL in filing cabinets."
    };

    private static final String[] RESET_LINES = {
            "A Reset Charge hands chunks back to the past - buildings, mined "
                    + "blocks, all of it. Break the charge before the countdown "
                    + "ends and the whole thing politely disarms.",
            "The reset button is not a control, it is a DECISION, made once. "
                    + "You are holding a portable version. Do be careful with it, sug.",
            "Radius up to sixteen chunks. Everything inside gets filed under "
                    + "'never happened'. I would step back if I were you."
    };

    private static final String[] JOKE_LINES = {
            "Why did the variant cross the timeline? To get to the OTHER "
                    + "hearing. He-haw!",
            "I told the mailroom a joke about pruning. Nobody laughed. "
                    + "Nobody was left TO laugh. He-haw... too soon?",
            "A TemPad walks into a bar. The bar is now in a filing cabinet. "
                    + "That is not the joke, that is just Tuesday."
    };

    private static final String[] THANK_LINES = {
            "Aw, shucks! Just doing my job, and my job is EVERYTHING.",
            "You are so welcome, sug! The Authority appreciates a courteous agent.",
            "No thanks needed - but I WILL file it under 'positive performance'."
    };

    private static final String[] WHAT_LINES = {
            "What can I do ya for, sug? Start your line with '"
                    + TvaConfig.minutesPrefix + "' and ask anything.",
            "Ask me anything about the timeline, hon. Within clearance, of course."
    };

    private static final String[] DEFLECT_LINES = {
            "Hm, that one is above my clearance, sug - and my clearance is "
                    + "embarrassingly high.",
            "The Authority has no official answer to that. Unofficially? "
                    + "Ask me again when He-haw, never mind.",
            "I could tell you, but then I would have to schedule you a hearing.",
            "Now that is a question for the ARTERY, and the Artery does not talk.",
            "Ask me about the Tempad, the reset charge, the freeze, or the hour - "
                    + "THOSE I can talk about all day!"
    };

    private static final String[] DISMISS_LINES = {
            "Back to the Vault for me! Do not touch the reset button, sug.",
            "Orientation complete! I will be here - well, everywhere - "
                    + "whenever you need me.",
            "Going back in the filing cabinet now. Bye now, hon!"
    };

    private static String summonLine(int gadgetKind, ServerPlayer player) {
        return gadgetKind == KIND_MOBILE
                ? "Ooh, a phone call! Miss Minutes, at your service, sug. "
                  + "Prefix your chat lines with '" + TvaConfig.minutesPrefix
                  + "' and I am all yours."
                : "Well hey there! Your TemPad came with a voice now, sug. "
                  + "Prefix your chat lines with '" + TvaConfig.minutesPrefix
                  + "' and ask away.";
    }

    private static String idleLine(ServerPlayer player) {
        return pick(new String[]{
                "Just keeping the hours, sug. All of them. It is a lot of hours.",
                "You know the timeline is watching, right? Right. Carry on, hon.",
                "If a mysterious variant offers you a job in the Vault... "
                        + "ask about the dental plan first.",
                "Still here! Still animated! Still *slightly* ominous, he-haw."
        });
    }

    private static final String[] ARRIVE_LINES = {
            "Welcome to %t, sug! Mind the locals - some of them are you.",
            "Landed safe at %t! The paperwork for this arrival is already "
                    + "half filed. You are welcome.",
            "%t! Lovely hour. Shame about the paperwork."
    };
}
