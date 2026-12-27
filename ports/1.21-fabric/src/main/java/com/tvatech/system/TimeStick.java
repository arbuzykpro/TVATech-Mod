package com.tvatech.system;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import com.tvatech.ModContent;
import com.tvatech.TvaConfig;
import com.tvatech.TvaMessages;
import com.tvatech.util.TvaData;
import com.tvatech.util.TvaEntityName;
import com.tvatech.util.TvaFeedback;

/**
 * The time stick: one grip, two verdicts - prune or stun.
 *
 * <p>The dial is stored on the item stack itself
 * ({@link net.minecraft.core.component.DataComponents#CUSTOM_DATA}, key
 * {@link #MODE_KEY}), so it survives crafting, dropping and the journey into
 * someone else's pocket.</p>
 *
 * <p><b>PRUNE</b> is the TemPad's own trick: the target is removed from the
 * timeline (a player powers back up at their respawn point). <b>STUN</b> drags
 * a living thing's ticks apart for twenty seconds - it crawls, staggers and
 * glows, and the vanilla effect broadcast means everyone sees the same
 * pathetic crawl the client does. Honest verdict from the boss room.</p>
 */
public final class TimeStick {

    private TimeStick() {}

    /** Storage key for the mode dial inside the item's custom data. */
    public static final String MODE_KEY = "tstick_mode";

    /** Remove the target from the timeline. */
    public static final int MODE_PRUNE = 0;
    /** Slow the target's own clock for {@link #STUN_TICKS} ticks. */
    public static final int MODE_STUN = 1;

    /** How long a stun sentence runs: twenty seconds. */
    public static final int STUN_TICKS = 400;

    // ------------------------------------------------------------------
    // The dial
    // ------------------------------------------------------------------

    /** The current dial, PRUNE when the stack was never touched. */
    public static int mode(ItemStack stack) {
        return TvaData.getInt(stack, MODE_KEY, MODE_PRUNE);
    }

    /** Writes the dial onto the stack. */
    public static void setMode(ItemStack stack, int mode) {
        TvaData.setInt(stack, MODE_KEY, mode);
    }

    /** "PRUNE" / "STUN", for messages and tooltips. */
    public static String modeName(int mode) {
        return mode == MODE_STUN ? "STUN" : "PRUNE";
    }

    /**
     * Right-click in open air: sneak flips the dial, otherwise it is just a
     * reminder of what the stick is set to. Runs through {@code
     * TimeStickItem#use}, so the vanilla item hook is the only caller.
     */
    public static InteractionResultHolder<ItemStack> use(Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);

        if (!player.isShiftKeyDown()) {
            if (player instanceof ServerPlayer told && !(mode(stack) == MODE_PRUNE && TheVoid.dare(told))) {
                TvaFeedback.actionBar(told, TvaMessages.stickMode(modeName(mode(stack))));
            }
            return InteractionResultHolder.sidedSuccess(stack, player.level().isClientSide);
        }

        if (!(player instanceof ServerPlayer agent)) {
            return InteractionResultHolder.pass(stack);
        }

        int flipped = mode(stack) == MODE_STUN ? MODE_PRUNE : MODE_STUN;
        setMode(stack, flipped);
        TvaFeedback.actionBar(agent, TvaMessages.stickSet(modeName(flipped)));

        Level level = player.level();
        level.playSound(null, player.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME,
                SoundSource.PLAYERS, 0.8F, flipped == MODE_STUN ? 1.9F : 0.8F);
        if (level instanceof ServerLevel serverLevel) {
            serverLevel.sendParticles(ParticleTypes.WITCH,
                    player.getX(), player.getY() + 1.2, player.getZ(),
                    12, 0.25, 0.35, 0.25, 0.02);
        }
        return InteractionResultHolder.sidedSuccess(stack, false);
    }

    /**
     * Right-clicking a creature with the stick: applies the current sentence.
     *
     * <p>Wired as the last stop of {@code TvaEvents#interactEntity}, so the
     * collar/scanner/TemPad checks have already had their chances.</p>
     */
    public static InteractionResult interact(Player player, Level level, InteractionHand hand,
            Entity target, ItemStack stack) {
        if (!stack.is(ModContent.TIME_STICK.get())) {
            return InteractionResult.PASS;
        }
        if (!(player instanceof ServerPlayer agent) || !(level instanceof ServerLevel serverLevel)) {
            return InteractionResult.PASS;
        }

        int mode = mode(stack);

        // ---------------- STUN ----------------
        if (mode == MODE_STUN) {
            if (target instanceof LivingEntity living) {
                living.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, STUN_TICKS, 4));
                living.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, STUN_TICKS, 1));
                living.addEffect(new MobEffectInstance(MobEffects.GLOWING, STUN_TICKS, 0));

                TvaFeedback.actionBar(agent, TvaMessages.stickStunned(TvaEntityName.of(target)));
                serverLevel.sendParticles(ParticleTypes.SMOKE,
                        target.getX(), target.getY() + target.getBbHeight() / 2.0, target.getZ(),
                        30, target.getBbWidth(), target.getBbHeight() / 2.0, target.getBbWidth(), 0.02);
                serverLevel.playSound(null, target.blockPosition(), SoundEvents.BEACON_DEACTIVATE,
                        SoundSource.PLAYERS, 0.8F, 0.5F);
            } else {
                TvaFeedback.actionBar(agent, TvaMessages.stickNoTime(TvaEntityName.of(target)));
            }
            return InteractionResult.SUCCESS;
        }

        // ---------------- PRUNE ----------------
        if (target == player) {
            TvaFeedback.actionBar(agent, TvaMessages.stickSelf());
            return InteractionResult.SUCCESS;
        }
        if (!TvaConfig.allowPruning) {
            TvaFeedback.actionBar(agent, TvaMessages.pruningDisabled());
            return InteractionResult.SUCCESS;
        }
        if (target instanceof LivingEntity living) {
            if (Pruning.prune(living, agent)) {
                serverLevel.playSound(null, agent.blockPosition(), SoundEvents.BEACON_ACTIVATE,
                        SoundSource.PLAYERS, 0.8F, 1.4F);
            }
        } else {
            Pruning.pruneNonLiving(target);
            TvaFeedback.actionBar(agent, TvaMessages.pruned(TvaEntityName.of(target)));
        }
        return InteractionResult.SUCCESS;
    }
}
