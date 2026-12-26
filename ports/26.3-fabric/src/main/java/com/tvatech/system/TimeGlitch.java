package com.tvatech.system;

import com.tvatech.TvaConfig;
import com.tvatech.util.TvaData;
import com.tvatech.util.TvaFeedback;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;

import java.util.HashSet;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/**
 * Loki-style time slips brought on by leaning on the TemPad too hard.
 *
 * <p>Most gadget trips are harmless. Each one carries a small chance of making
 * the player time-sick, a little higher for longer jumps and bigger clock
 * dials. From then on every trip leaves more residue in their saved data, and
 * slips fire every few minutes: the player is yanked a few blocks sideways, the
 * shared world clock blinks a few hours, and their variant number changes.
 * Jumps stay deliberately short so nobody loses their base.</p>
 *
 * <p>Residue decays on its own after ten full days without any TemPad use. The
 * next heavy session can then start the whole cycle again.</p>
 */
public final class TimeGlitch {

    private TimeGlitch() {}

    private static final Random RANDOM = new Random();

    /** Ten Minecraft days of complete TemPad abstinence clears the condition. */
    public static final int CURE_TICKS = 10 * WorldTime.TICKS_PER_DAY;

    /** While sick, a slip gets its chance every two to six minutes. */
    private static final int MIN_INTERVAL = 2 * 60 * 20;
    private static final int MAX_INTERVAL = 6 * 60 * 20;

    private static final String KEY_DOSE = "tva_glitch_dose";
    private static final String KEY_LAST_USE = "tva_glitch_last_use";
    private static final String KEY_NEXT = "tva_glitch_next";
    private static final String KEY_WATER = "tva_glitch_water";

    /** Drinking this many water bottles clears an active time-slip condition. */
    public static final int WATER_CURE = 3;

    /** Players whose water-bottle drink is about to complete this tick. */
    private static final Set<UUID> FINISHING_WATER = new HashSet<>();

    // ------------------------------------------------------------------
    // Exposure
    // ------------------------------------------------------------------

    /**
     * Records one genuine TemPad trip. A healthy player usually walks away
     * fine; the rare trip that makes them sick also tells them so. After that
     * every trip makes it worse, quietly, until they are cured.
     *
     * @param origin      where the gadget was used
     * @param destination where it sent the player (ignored for the End of Time)
     * @param hours       how far the world clock was dialled, if at all
     */
    public static void noteUse(ServerPlayer player, BlockPos origin, BlockPos destination, int hours) {
        if (!TvaConfig.timeGlitchEnabled) {
            return;
        }
        ServerLevel level = (ServerLevel) player.level();
        long now = level.getGameTime();
        long last = TvaData.entityLong(player, KEY_LAST_USE, 0L);
        int dose = TvaData.entityInt(player, KEY_DOSE, 0);

        if (last > 0 && now - last >= CURE_TICKS) {
            clear(player);
            dose = 0;
        }
        boolean sick = dose > 0;

        int distance = manhattan(origin, destination);
        int magnitude = Math.min(8, distance / 64) + Math.min(8, Math.abs(hours) / 3);
        int strain = 1 + Math.min(4, magnitude / 2);

        if (!sick) {
            if (RANDOM.nextDouble() >= sicknessChance(strain)) {
                return;
            }
            // In chat: the action bar is about to be taken by the door itself.
            TvaFeedback.chat(player, Component.literal("You don't feel right...")
                    .withStyle(ChatFormatting.GOLD, ChatFormatting.ITALIC));
        }
        dose = Math.min(64, dose + strain);
        TvaData.setEntityInt(player, KEY_DOSE, dose);
        TvaData.setEntityLong(player, KEY_LAST_USE, now);
        if (TvaData.entityLong(player, KEY_NEXT, 0L) <= 0) {
            TvaData.setEntityLong(player, KEY_NEXT, schedule(now));
        }
        if (sick) {
            Noodle.onTrip(player, dose);
        }
    }

    /** Called once per server tick; checks every online traveller. */
    public static void tick(MinecraftServer server) {
        if (!TvaConfig.timeGlitchEnabled) {
            return;
        }
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (player == null || !player.isAlive()) {
                continue;
            }

            // Drinking 3 water bottles cures an active time slip.
            UUID id = player.getUUID();
            if (player.isUsingItem() && isWaterBottle(player.getUseItem())) {
                if (player.getUseItemRemainingTicks() <= 1) {
                    FINISHING_WATER.add(id);
                }
            } else if (FINISHING_WATER.remove(id)) {
                noteWaterBottle(player);
            }

            ServerLevel level = (ServerLevel) player.level();
            long now = level.getGameTime();
            int dose = TvaData.entityInt(player, KEY_DOSE, 0);
            long last = TvaData.entityLong(player, KEY_LAST_USE, 0L);

            if (dose <= 0 || last <= 0) {
                continue;
            }
            if (now - last >= CURE_TICKS) {
                cure(player, true);
                continue;
            }

            long next = TvaData.entityLong(player, KEY_NEXT, 0L);
            if (next <= 0 || next > now + MAX_INTERVAL) {
                next = schedule(now);
                TvaData.setEntityLong(player, KEY_NEXT, next);
            }
            if (now < next) {
                continue;
            }

            // Never interrupt a doorway jump halfway through its animation.
            if (TemporalTravelFX.isTravelling(player)) {
                TvaData.setEntityLong(player, KEY_NEXT, schedule(now));
                continue;
            }

            if (RANDOM.nextDouble() < chance(dose)) {
                slip(player);
                TvaData.setEntityInt(player, KEY_DOSE, Math.max(1, dose - 1));
            }
            TvaData.setEntityLong(player, KEY_NEXT, schedule(now));
        }
    }

    /** Testing hook used by the 26.3 beta sandbox: fires a slip right now. */
    public static void trigger(ServerPlayer player) {
        slip(player);
    }

    /** Testing hook: wipes all accumulated temporal residue. */
    public static void cure(ServerPlayer player) {
        cure(player, true);
    }

    /** Wipes the condition without a word. */
    static void clear(ServerPlayer player) {
        cure(player, false);
    }

    /** Counts a finished water bottle. Three bottles cure an active slip condition. */
    public static void noteWaterBottle(ServerPlayer player) {
        if (!TvaConfig.timeGlitchEnabled || !isSlipping(player)) {
            return;
        }
        int bottles = TvaData.entityInt(player, KEY_WATER, 0) + 1;
        if (bottles >= WATER_CURE) {
            cure(player, false);
            TvaFeedback.actionBar(player,
                    Component.literal("[TVA] Three bottles of water later, the time slip fades."));
            player.level().playSound(null, player.blockPosition(), SoundEvents.GENERIC_DRINK.value(),
                    SoundSource.PLAYERS, 0.6F, 1.3F);
            return;
        }
        TvaData.setEntityInt(player, KEY_WATER, bottles);
        TvaFeedback.actionBar(player,
                Component.literal("[TVA] The water helps... (" + bottles + "/" + WATER_CURE + ")"));
    }

    public static boolean isWaterBottle(ItemStack stack) {
        if (stack == null || !stack.is(Items.POTION)) {
            return false;
        }
        PotionContents contents = stack.getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY);
        return contents.is(Potions.WATER);
    }

    private static boolean isSlipping(ServerPlayer player) {
        return TvaData.entityInt(player, KEY_DOSE, 0) > 0
                || TvaData.entityLong(player, KEY_NEXT, 0L) > 0;
    }

    /** How much of the condition is currently active, for the sandbox readout. */
    public static int dose(ServerPlayer player) {
        return TvaData.entityInt(player, KEY_DOSE, 0);
    }

    private static void cure(ServerPlayer player, boolean tellPlayer) {
        TvaData.removeEntity(player, KEY_DOSE);
        TvaData.removeEntity(player, KEY_LAST_USE);
        TvaData.removeEntity(player, KEY_NEXT);
        TvaData.removeEntity(player, KEY_WATER);
        FINISHING_WATER.remove(player.getUUID());
        Noodle.calm(player);
        if (tellPlayer) {
            TvaFeedback.actionBar(player,
                    Component.literal("[TVA] Ten quiet days. The glitch has let go of you."));
        }
    }

    private static int manhattan(BlockPos a, BlockPos b) {
        return Math.abs(a.getX() - b.getX())
                + Math.abs(a.getY() - b.getY())
                + Math.abs(a.getZ() - b.getZ());
    }

    private static long schedule(long now) {
        int wait = MIN_INTERVAL + RANDOM.nextInt(MAX_INTERVAL - MIN_INTERVAL + 1);
        return now + wait;
    }

    /** Chance that one trip makes a healthy player sick: 5% for a short hop, 9% for the longest. */
    static double sicknessChance(int strain) {
        return 0.04 + 0.01 * strain;
    }

    /** Chance that a sick player slips when the moment comes. */
    static double chance(int dose) {
        return Math.min(0.7, 0.4 + dose * 0.01);
    }

    // ------------------------------------------------------------------
    // The slip itself
    // ------------------------------------------------------------------

    private static void slip(ServerPlayer player) {
        ServerLevel level = (ServerLevel) player.level();
        BlockPos origin = player.blockPosition();
        BlockPos wanted = origin.offset(
                RANDOM.nextInt(25) - 12,
                RANDOM.nextInt(7) - 3,
                RANDOM.nextInt(25) - 12);
        BlockPos destination = TimeTravel.nearestSafe(level, wanted);

        int hours = 1 + RANDOM.nextInt(4);
        if (RANDOM.nextBoolean()) {
            hours = -hours;
        }

        level.sendParticles(ParticleTypes.ELECTRIC_SPARK,
                origin.getX() + 0.5, origin.getY() + 1.0, origin.getZ() + 0.5,
                90, 0.8, 1.4, 0.8, 0.12);

        // Instant displacement in space, then in the shared world clock.
        TimeTravel.travel(player, level, destination);
        WorldTime.shiftHours(level, hours);

        int variant = 100 + RANDOM.nextInt(900);
        TimeTravel.setVariant(player, variant);
        TimeTravel.log(player, "Time slip! Shape-shifted into variant #" + variant
                + " - " + hours + "h off, " + manhattan(origin, destination)
                + " blocks out of place");

        ServerLevel target = (ServerLevel) player.level();
        target.sendParticles(ParticleTypes.ELECTRIC_SPARK,
                destination.getX() + 0.5, destination.getY() + 1.2, destination.getZ() + 0.5,
                120, 1.0, 1.6, 1.0, 0.14);
        target.sendParticles(ParticleTypes.PORTAL,
                destination.getX() + 0.5, destination.getY() + 1.0, destination.getZ() + 0.5,
                60, 0.7, 1.2, 0.7, 0.1);
        target.playSound(null, destination, SoundEvents.AMETHYST_BLOCK_CHIME,
                SoundSource.PLAYERS, 1.0F, 0.5F);

        // A brief tell that something about the player is Not Quite Right.
        player.addEffect(new MobEffectInstance(MobEffects.GLOWING, 80, 0));
    }
}
