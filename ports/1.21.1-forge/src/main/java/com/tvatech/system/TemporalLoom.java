package com.tvatech.system;

import com.tvatech.ModContent;
import com.tvatech.TvaConfig;
import com.tvatech.TvaMessages;
import com.tvatech.block.TemporalLoomBlock;
import com.tvatech.block.TemporalLoomBlockEntity;
import com.tvatech.entity.LoomEntity;
import com.tvatech.util.TvaFeedback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

import java.util.HashMap;
import java.util.Map;

/**
 * The Temporal Loom: feed it chronovium and gadgets near it run for free.
 *
 * <p>It is a machine you build: the loom stands on an Arc Reactor, with a
 * Block of Chronovium two steps away in each of the four directions, level
 * with the reactor. It can be wound past 100%, but not for long: after a
 * countdown it goes off, unless somebody lets the pressure out.</p>
 */
public final class TemporalLoom {

    private TemporalLoom() {}

    /** Running time one ingot buys, in ticks: six minutes. */
    public static final int INGOT = 6 * 60 * 20;
    /** As much as it can take: ten ingots, or an hour. */
    public static final int SAFE = 10 * INGOT;
    /** How far its power reaches, in blocks. */
    public static final int RANGE = 24;
    /** Ticks between the first warning and the bang. */
    public static final int FUSE = 12 * 20;

    private static final int[][] CORNERS = {{2, 0}, {-2, 0}, {0, 2}, {0, -2}};

    /** Running looms, with the tick each one last ran. A loom that stops ticking stops counting. */
    private static final Map<ResourceKey<Level>, Map<BlockPos, Long>> RUNNING = new HashMap<>();

    /** Is the rest of the machine there? */
    public static boolean isBuilt(Level level, BlockPos pos) {
        if (LoomRoom.isOurs(level, pos)) {
            return true;
        }
        BlockPos floor = pos.below();
        if (!level.getBlockState(floor).is(ModContent.ARC_REACTOR.get())) {
            return false;
        }
        for (int[] c : CORNERS) {
            if (!level.getBlockState(floor.offset(c[0], 0, c[1])).is(ModContent.CHRONOVIUM_BLOCK.get())) {
                return false;
            }
        }
        return true;
    }

    /** Does a running loom power this player's gadgets? */
    public static boolean powers(ServerPlayer player) {
        Map<BlockPos, Long> looms = RUNNING.get(player.level().dimension());
        if (looms == null) {
            return false;
        }
        long now = player.level().getGameTime();
        looms.values().removeIf(last -> Math.abs(now - last) > 10);
        for (BlockPos pos : looms.keySet()) {
            if (player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) <= RANGE * RANGE) {
                return true;
            }
        }
        return false;
    }

    public static int percent(int fuel) {
        return (int) Math.ceil(fuel * 100.0 / SAFE);
    }

    public static void tick(ServerLevel level, BlockPos pos, TemporalLoomBlockEntity loom) {
        if (LoomRoom.isOurs(level, pos)) {
            loom.set(SAFE * 3 / 5, 0);
        }
        BlockState state = level.getBlockState(pos);
        int fuel = loom.fuel();
        boolean running = fuel > 0 && isBuilt(level, pos);
        if (state.getValue(TemporalLoomBlock.LIT) != running) {
            level.setBlock(pos, state.setValue(TemporalLoomBlock.LIT, running), 3);
            level.playSound(null, pos, running ? SoundEvents.BEACON_ACTIVATE : SoundEvents.BEACON_DEACTIVATE,
                    SoundSource.BLOCKS, 1.0F, 0.6F);
        }
        if (!running) {
            if (loom.fuse() > 0) {
                loom.set(fuel, 0);
            }
            return;
        }
        long now = level.getGameTime();
        RUNNING.computeIfAbsent(level.dimension(), k -> new HashMap<>()).put(pos.immutable(), now);
        showRings(level, pos, loom, fuel);

        int fuse = loom.fuse();
        if (fuel > SAFE) {
            fuse = fuse == 0 ? FUSE : fuse - 1;
            if (fuse <= 0) {
                blow(level, pos, loom);
                return;
            }
            if (fuse % 20 == 0) {
                warn(level, pos, TvaMessages.tell("loom.unstable", String.valueOf(fuse / 20)));
                level.playSound(null, pos, SoundEvents.BELL_BLOCK, SoundSource.BLOCKS, 1.4F,
                        1.9F - fuse / (float) FUSE);
                level.sendParticles(ParticleTypes.FLAME, pos.getX() + 0.5, pos.getY() + 1.8, pos.getZ() + 0.5,
                        20, 0.9, 0.9, 0.9, 0.04);
            }
        } else {
            fuse = 0;
            if (now % 80 == 0) {
                level.playSound(null, pos, SoundEvents.BEACON_AMBIENT, SoundSource.BLOCKS, 0.8F,
                        0.7F + 0.6F * fuel / SAFE);
            }
        }
        loom.set(fuel - 1, fuse);
        if (fuel == 1) {
            warn(level, pos, TvaMessages.tell("loom.empty"));
        }
    }

    /** The loom's visible half is an entity, because it is far bigger than its block. */
    private static void showRings(ServerLevel level, BlockPos pos, TemporalLoomBlockEntity loom, int fuel) {
        if (loom.rings == null || loom.rings.isRemoved()) {
            loom.rings = new LoomEntity(ModContent.LOOM.get(), level);
            loom.rings.setPos(pos.getX() + 0.5, pos.getY() + 1.0, pos.getZ() + 0.5);
            level.addFreshEntity(loom.rings);
        }
        loom.rings.keepAlive(percent(fuel) + (LoomRoom.isOurs(level, pos) ? LoomRoom.GIANT : 0));
    }

    private static void warn(ServerLevel level, BlockPos pos, net.minecraft.network.chat.Component line) {
        for (ServerPlayer player : level.players()) {
            if (player.distanceToSqr(pos.getX(), pos.getY(), pos.getZ()) < 32 * 32) {
                TvaFeedback.actionBar(player, line);
            }
        }
    }

    private static void blow(ServerLevel level, BlockPos pos, TemporalLoomBlockEntity loom) {
        loom.set(0, 0);
        if (loom.rings != null) {
            loom.rings.discard();
        }
        double x = pos.getX() + 0.5;
        double y = pos.getY() + 1.0;
        double z = pos.getZ() + 0.5;
        level.sendParticles(ParticleTypes.END_ROD, x, y, z, 160, 0.5, 0.5, 0.5, 0.5);
        level.sendParticles(ParticleTypes.ELECTRIC_SPARK, x, y, z, 200, 2.5, 2.5, 2.5, 0.8);
        if (TvaConfig.loomExplodes) {
            level.setBlock(pos, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);
            level.explode(null, x, y, z, 6.0F, Level.ExplosionInteraction.BLOCK);
        } else {
            level.playSound(null, pos, SoundEvents.BEACON_DEACTIVATE, SoundSource.BLOCKS, 2.0F, 0.5F);
        }
    }

    /** Right-click: feed it, look at the gauge, or sneak with an empty hand to let it all out. */
    public static InteractionResult interact(Player player, Level level, BlockPos pos, InteractionHand hand) {
        if (!level.getBlockState(pos).is(ModContent.TEMPORAL_LOOM.get()) || hand != InteractionHand.MAIN_HAND) {
            return InteractionResult.PASS;
        }
        ItemStack stack = player.getItemInHand(hand);
        int meal = stack.is(ModContent.CHRONOVIUM_INGOT.get()) ? 1
                : stack.is(ModContent.CHRONOVIUM_BLOCK_ITEM.get()) ? 9 : 0;
        // With anything else in hand you are building, not running a machine.
        if (meal == 0 && !stack.isEmpty() || meal == 9 && player.isShiftKeyDown()) {
            return InteractionResult.PASS;
        }
        if (!(player instanceof ServerPlayer agent) || !(level instanceof ServerLevel server)
                || !(server.getBlockEntity(pos) instanceof TemporalLoomBlockEntity loom)) {
            return InteractionResult.SUCCESS;
        }
        if (LoomRoom.isOurs(level, pos)) {
            TvaFeedback.actionBar(agent, TvaMessages.tell("heist.look"));
        } else if (!isBuilt(level, pos)) {
            TvaFeedback.actionBar(agent, TvaMessages.tell("loom.unbuilt"));
        } else if (meal > 0) {
            loom.set(Math.min(loom.fuel() + meal * INGOT, 3 * SAFE), loom.fuse());
            if (!player.getAbilities().instabuild) {
                stack.shrink(1);
            }
            server.playSound(null, pos, SoundEvents.RESPAWN_ANCHOR_CHARGE, SoundSource.BLOCKS, 1.0F,
                    0.8F + 0.6F * loom.fuel() / SAFE);
            server.sendParticles(ParticleTypes.ELECTRIC_SPARK, pos.getX() + 0.5, pos.getY() + 1.2,
                    pos.getZ() + 0.5, 16, 0.4, 0.4, 0.4, 0.1);
            TvaFeedback.actionBar(agent, status(loom));
        } else if (player.isShiftKeyDown() && loom.fuel() > 0) {
            loom.set(0, 0);
            server.playSound(null, pos, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 1.0F, 0.6F);
            server.sendParticles(ParticleTypes.CLOUD, pos.getX() + 0.5, pos.getY() + 1.5, pos.getZ() + 0.5,
                    60, 0.6, 0.8, 0.6, 0.08);
            TvaFeedback.actionBar(agent, TvaMessages.tell("loom.vented"));
        } else {
            TvaFeedback.actionBar(agent, status(loom));
        }
        return InteractionResult.SUCCESS;
    }

    private static net.minecraft.network.chat.Component status(TemporalLoomBlockEntity loom) {
        int percent = percent(loom.fuel());
        return percent == 0 ? TvaMessages.tell("loom.hungry")
                : percent > 100 ? TvaMessages.tell("loom.overfed", String.valueOf(percent))
                : TvaMessages.tell("loom.status", String.valueOf(percent),
                        String.valueOf((loom.fuel() + 1199) / 1200));
    }
}
