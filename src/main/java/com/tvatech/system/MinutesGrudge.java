package com.tvatech.system;

import com.tvatech.ai.MinutesTemper;
import com.tvatech.util.TvaData;
import com.tvatech.util.TvaFeedback;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;

import java.util.HashMap;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

/**
 * Miss Minutes holds a grudge: be rude to her and she plays small pranks on
 * you until you apologise or she has had her fun.
 *
 * <p>Nothing she does can hurt anybody or lose anything, only the player who
 * insulted her notices, and she waits while they are busy or in danger. How
 * cross she is, and what they called her, is saved with the player.</p>
 */
public final class MinutesGrudge {

    private MinutesGrudge() {}

    /** Pranks she still owes this player. */
    private static final String KEY_CROSS = "tva_grudge";
    /** How often they have ever been rude. */
    private static final String KEY_TIMES = "tva_grudge_times";
    /** Their latest insult: its place in the list, plus one. */
    private static final String KEY_WORD = "tva_grudge_word";
    /** The day it was said. */
    private static final String KEY_DAY = "tva_grudge_day";

    private static final int PER_INSULT = 3;
    private static final int MOST = 9;
    /** Ticks between two pranks. */
    private static final int SOONEST = 45 * 20;
    private static final int LATEST = 150 * 20;
    private static final int FIRST = 12 * 20;

    /** The kinds of prank. */
    static final int SWAP = 0;
    static final int SPIN = 1;
    static final int HISS = 2;
    static final int RESET = 3;
    static final int HICCUP = 4;
    static final int REMIND = 5;
    static final int KNOCK = 6;
    static final int PRANKS = 7;

    private static final Random RANDOM = new Random();
    /** When each player's next prank is due, in their level's game time. */
    private static final Map<UUID, Long> NEXT = new HashMap<>();
    private static final Map<UUID, Integer> LAST = new HashMap<>();

    /** What she says back to an insult or an apology; null when it was neither. */
    static String hear(ServerPlayer player, String message) {
        int insult = MinutesTemper.insult(message);
        if (insult >= 0) {
            int times = TvaData.entityInt(player, KEY_TIMES, 0) + 1;
            TvaData.setEntityInt(player, KEY_TIMES, times);
            TvaData.setEntityInt(player, KEY_WORD, insult + 1);
            TvaData.setEntityInt(player, KEY_DAY, (int) WorldTime.now((ServerLevel) player.level())[0]);
            TvaData.setEntityInt(player, KEY_CROSS, Math.min(MOST, cross(player) + PER_INSULT));
            NEXT.put(player.getUUID(), player.level().getGameTime() + FIRST);
            return switch (Math.min(times, 4)) {
                case 1 -> pick("Well, bless your heart. I'm writing that down, sug.",
                        "Oh, sug. You're gonna wish you hadn't said that.",
                        "Hm! That goes in your file, hon. In red ink.");
                case 2 -> pick("Twice now, sug. I do so love a pattern.",
                        "There it is again. Watch your step, hon. I mean that.");
                case 3 -> "Three times? Your file needs a bigger drawer. Sleep tight, sug.";
                default -> pick("That makes " + times + ", hon. I've stopped counting. No, I haven't.",
                        "Mm-hm. Number " + times + ". Tick tock, sug.",
                        "Keep going, hon. I have all the time in the world. Literally.");
            };
        }
        if (MinutesTemper.isSorry(message)) {
            if (cross(player) == 0) {
                return "Sorry? Whatever for, sug? You're my favorite variant today.";
            }
            forgive(player);
            return pick("Apology accepted, sug. It stays in the file, but I'll put a little heart next to it.",
                    "Aw, now that's better, hon. The pranks stop here. Scout's honor.",
                    "There, was that so hard? We're friends again, sug.");
        }
        return null;
    }

    /** How many pranks she still has in store for them. */
    static int cross(ServerPlayer player) {
        return TvaData.entityInt(player, KEY_CROSS, 0);
    }

    private static void forgive(ServerPlayer player) {
        TvaData.removeEntity(player, KEY_CROSS);
        clear(player.getUUID());
    }

    static void clear(UUID who) {
        NEXT.remove(who);
        LAST.remove(who);
    }

    /** She does not forget just because somebody died. */
    public static void copy(ServerPlayer from, ServerPlayer to) {
        for (String key : new String[]{KEY_CROSS, KEY_TIMES, KEY_WORD, KEY_DAY}) {
            int value = TvaData.entityInt(from, key, 0);
            if (value != 0) {
                TvaData.setEntityInt(to, key, value);
            }
        }
    }

    static void tick(MinecraftServer server) {
        if (server.getTickCount() % 10 != 0) {
            return;
        }
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            int cross = cross(player);
            if (cross <= 0) {
                continue;
            }
            long now = player.level().getGameTime();
            long next = NEXT.getOrDefault(player.getUUID(), 0L);
            // Unknown after a restart, and far off after changing to a world with another clock.
            if (next == 0L || next > now + LATEST) {
                NEXT.put(player.getUUID(), now + SOONEST);
                continue;
            }
            if (now < next || !isFairGame(player)) {
                continue;
            }
            int kind = RANDOM.nextInt(PRANKS);
            if (kind == LAST.getOrDefault(player.getUUID(), -1)) {
                kind = (kind + 1) % PRANKS;
            }
            LAST.put(player.getUUID(), kind);
            prank(player, kind);
            NEXT.put(player.getUUID(), now + SOONEST + RANDOM.nextInt(LATEST - SOONEST));
            TvaData.setEntityInt(player, KEY_CROSS, cross - 1);
            if (cross == 1) {
                MinutesAI.say(player, "Alright, sug. We're even. For now.");
            }
        }
    }

    /** Not while they could get hurt because of it, and not while they are busy in a screen. */
    private static boolean isFairGame(ServerPlayer player) {
        return player.isAlive() && !player.isSpectator() && player.onGround() && !player.isPassenger()
                && !player.isSleeping() && !player.isInWater() && !player.isInLava() && !player.isOnFire()
                && player.hurtTime == 0 && player.getHealth() > player.getMaxHealth() * 0.5F
                && player.tickCount - player.getLastHurtByMobTimestamp() > 200
                && player.containerMenu == player.inventoryMenu
                && !TheVoid.isIn(player) && !TemporalTravelFX.isTravelling(player) && !Noodle.isNoodling(player);
    }

    static void prank(ServerPlayer player, int kind) {
        switch (kind) {
            case SWAP -> {
                int a = RANDOM.nextInt(9);
                int b = (a + 1 + RANDOM.nextInt(8)) % 9;
                ItemStack first = player.getInventory().getItem(a);
                player.getInventory().setItem(a, player.getInventory().getItem(b));
                player.getInventory().setItem(b, first);
                MinutesAI.say(player, "Oops! Did I file something in the wrong pocket, sug?");
            }
            case SPIN -> {
                if (player.connection != null) player.connection.teleport(player.getX(), player.getY(), player.getZ(),
                        player.getYRot() + 180.0F, player.getXRot());
                MinutesAI.say(player, "Whoopsie. Weren't you going the other way, hon?");
            }
            case HISS -> {
                play(player, SoundEvents.CREEPER_PRIMED, 1.0F, 0.5F);
                MinutesAI.say(player, "Tsss! Hee hee. You should see your face, sug.");
            }
            case RESET -> {
                TvaFeedback.actionBar(player, Component.literal("[TVA] Reset Charge armed under your feet. 3... 2... 1...")
                        .withStyle(ChatFormatting.RED));
                play(player, SoundEvents.BELL_RESONATE, 1.0F, 0.7F);
                MinutesAI.say(player, "Kidding! There's no Reset Charge, hon. Probably.");
            }
            case HICCUP -> {
                player.setDeltaMovement(player.getDeltaMovement().x, 0.42, player.getDeltaMovement().z);
                player.syncVelocity = true;
                MinutesAI.say(player, "Hiccup! Must be the timeline, sug.");
            }
            case KNOCK -> {
                play(player, SoundEvents.ZOMBIE_ATTACK_WOODEN_DOOR, 0.7F, 1.0F);
                MinutesAI.say(player, "Knock knock, sug. Who's there? Consequences.");
            }
            default -> remind(player);
        }
    }

    /** She has kept notes. */
    private static void remind(ServerPlayer player) {
        int word = TvaData.entityInt(player, KEY_WORD, 0) - 1;
        String said = word >= 0 && word < MinutesTemper.INSULTS.size() ? MinutesTemper.INSULTS.get(word) : "that";
        int times = TvaData.entityInt(player, KEY_TIMES, 1);
        MinutesAI.say(player, "Day " + TvaData.entityInt(player, KEY_DAY, 0) + ", you said \"" + said + "\". To me! That's "
                + (times == 1 ? "once" : times + " times") + " in your file, sug. A little \"sorry\" goes a long way.");
    }

    /** A sound right behind this player that nobody else hears. */
    private static void play(ServerPlayer player, SoundEvent sound, float volume, float pitch) {
        if (player.connection == null) {
            return;
        }
        double yaw = Math.toRadians(player.getYRot());
        player.connection.send(new ClientboundSoundPacket(BuiltInRegistries.SOUND_EVENT.wrapAsHolder(sound),
                SoundSource.PLAYERS, player.getX() + Math.sin(yaw) * 2.0, player.getY() + 1.0,
                player.getZ() - Math.cos(yaw) * 2.0, volume, pitch, RANDOM.nextLong()));
    }

    private static String pick(String... lines) {
        return lines[RANDOM.nextInt(lines.length)];
    }
}
