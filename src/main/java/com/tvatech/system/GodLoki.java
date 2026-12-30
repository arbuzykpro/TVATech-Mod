package com.tvatech.system;

import com.tvatech.ModContent;
import com.tvatech.TvaMessages;
import com.tvatech.util.TvaData;
import com.tvatech.util.TvaFeedback;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/**
 * The end of season two. With the Loom gone for good, somebody who has been
 * to the end of time can walk out into the storm, take the timelines in both
 * hands and hold them together, for always.
 *
 * <p>Whoever does never runs out of time again: trips are free, they do not
 * get time-sick, and with the horned crown on they slip where they look.</p>
 */
public final class GodLoki {

    private GodLoki() {}

    private static final String KEY = "tva_god";
    /** How long the timelines have to be held. */
    private static final int HOLD = 8 * 20;
    private static final double REACH = 3.4;
    private static final int DOUBLE_TAP = 8;
    private static final double SLIP = 24.0;

    private static final Map<UUID, Integer> HOLDING = new HashMap<>();
    /** When they last pressed sneak, and whether they still do. */
    private static final Map<UUID, int[]> TAPS = new HashMap<>();

    public static boolean is(ServerPlayer player) {
        return TvaData.entityInt(player, KEY, 0) != 0;
    }

    static void copy(ServerPlayer from, ServerPlayer to) {
        TvaData.setEntityInt(to, KEY, TvaData.entityInt(from, KEY, 0));
    }

    static void clear(UUID who) {
        HOLDING.remove(who);
        TAPS.remove(who);
    }

    // ------------------------------------------------------------------
    // The walk
    // ------------------------------------------------------------------

    /** Out on the gangway while the storm is on. @return true when they have done it */
    static boolean walk(ServerLevel level, ServerPlayer player) {
        double dx = player.getX() - LoomRoom.LOOM.getX() - 0.5;
        double dz = player.getZ() - LoomRoom.LOOM.getZ() - 0.5;
        double far = Math.sqrt(dx * dx + dz * dz);
        if (far > 19.0 || player.getY() < LoomRoom.LOOM.getY() - 3 || player.isSpectator() || !player.isAlive()) {
            HOLDING.remove(player.getUUID());
            return false;
        }
        long now = level.getGameTime();
        if (Citadel.ending(player) == Citadel.NONE) {
            if (now % 20 == 0) {
                TvaFeedback.actionBar(player, TvaMessages.plain("god.not_ready").withStyle(ChatFormatting.GOLD));
            }
            return false;
        }
        level.sendParticles(ParticleTypes.ELECTRIC_SPARK, player.getX(), player.getY() + 1.0, player.getZ(),
                4, 0.5, 0.8, 0.5, 0.2);
        // It burns, but it never kills: they are meant to get there.
        if (now % 25 == 0 && player.getHealth() > 4.0F && !player.isCreative()) {
            player.hurtServer((ServerLevel) player.level(), player.damageSources().magic(), 1.0F);
        }
        if (far > REACH) {
            HOLDING.remove(player.getUUID());
            if (now % 10 == 0) {
                TvaFeedback.actionBar(player, TvaMessages.plain("god.walk", String.valueOf((int) far))
                        .withStyle(ChatFormatting.GREEN));
            }
            return false;
        }
        int held = HOLDING.merge(player.getUUID(), 1, Integer::sum);
        if (held % 5 == 0) {
            TvaFeedback.actionBar(player, TvaMessages.plain("god.hold", String.valueOf(held * 100 / HOLD))
                    .withStyle(ChatFormatting.GREEN));
            level.sendParticles(ParticleTypes.HAPPY_VILLAGER, player.getX(), player.getY() + 1.4, player.getZ(),
                    12, 1.2, 1.2, 1.2, 0.0);
        }
        if (held % 20 == 1) {
            level.playSound(null, player.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS,
                    2.0F, 0.5F + held / (float) HOLD);
        }
        if (held < HOLD) {
            return false;
        }
        ascend(level, player);
        return true;
    }

    private static void ascend(ServerLevel level, ServerPlayer player) {
        HOLDING.clear();
        TvaData.setEntityInt(player, KEY, 1);
        TimeGlitch.cure(player);
        player.setHealth(player.getMaxHealth());
        TimeTravel.travel(player, level, LoomRoom.THRONE);
        ItemStack crown = new ItemStack(ModContent.HORNED_CROWN.get());
        if (player.getItemBySlot(EquipmentSlot.HEAD).isEmpty()) {
            player.setItemSlot(EquipmentSlot.HEAD, crown);
        } else if (!player.getInventory().add(crown)) {
            player.drop(crown, false, net.minecraft.util.Prediction.SERVER_ONLY);
        }
        MinecraftServer server = level.getServer();
        for (ServerPlayer other : server.getPlayerList().getPlayers()) {
            TvaFeedback.chat(other, TvaMessages.tell("god.everybody", player.getName()).withStyle(ChatFormatting.GREEN));
        }
        TvaFeedback.chat(player, TvaMessages.tell("god.perks").withStyle(ChatFormatting.GOLD));
        level.sendParticles(ParticleTypes.END_ROD, player.getX(), player.getY() + 6.0, player.getZ(), 300, 4.0, 6.0, 4.0, 0.2);
        level.playSound(null, player.blockPosition(), SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.PLAYERS, 2.0F, 0.7F);
        player.giveExperiencePoints(1200);
        Career.grant(player, "god");
        TimeTravel.log(player, "Took the timelines in both hands");
    }

    // ------------------------------------------------------------------
    // Slipping on purpose
    // ------------------------------------------------------------------

    static void tick(MinecraftServer server) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (!is(player) || player.isSpectator()
                    || !player.getItemBySlot(EquipmentSlot.HEAD).is(ModContent.HORNED_CROWN.get())) {
                continue;
            }
            int[] tap = TAPS.computeIfAbsent(player.getUUID(), k -> new int[] {-100, 0});
            boolean down = player.isShiftKeyDown();
            if (down && tap[1] == 0) {
                if (server.getTickCount() - tap[0] <= DOUBLE_TAP) {
                    tap[0] = -100;
                    slip(player);
                } else {
                    tap[0] = server.getTickCount();
                }
            }
            tap[1] = down ? 1 : 0;
        }
    }

    private static void slip(ServerPlayer player) {
        if (player.isPassenger() || TemporalTravelFX.isTravelling(player) || NexusEvents.inCustody(player)) {
            return;
        }
        ServerLevel level = (ServerLevel) player.level();
        HitResult hit = player.pick(SLIP, 1.0F, false);
        BlockPos aim = hit instanceof BlockHitResult block && hit.getType() == HitResult.Type.BLOCK
                ? block.getBlockPos().relative(block.getDirection()) : BlockPos.containing(hit.getLocation());
        BlockPos to = TimeTravel.nearestSafe(level, aim);
        if (!TvaVault.allows(level, to) || to.distSqr(aim) > 12 * 12) {
            return;
        }
        level.sendParticles(ParticleTypes.HAPPY_VILLAGER, player.getX(), player.getY() + 1.0, player.getZ(), 40, 0.4, 0.9, 0.4, 0.0);
        TimeTravel.travel(player, level, to);
        player.resetFallDistance();
        level.sendParticles(ParticleTypes.HAPPY_VILLAGER, player.getX(), player.getY() + 1.0, player.getZ(), 40, 0.4, 0.9, 0.4, 0.0);
        level.playSound(null, to, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 1.0F, 1.4F);
    }
}
