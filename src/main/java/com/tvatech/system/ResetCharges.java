package com.tvatech.system;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import com.tvatech.ModContent;
import com.tvatech.TvaMessages;
import com.tvatech.TVATech;
import com.tvatech.block.ResetChargeBlockEntity;
import com.tvatech.network.TvaNetwork;
import com.tvatech.util.TvaFeedback;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;

/**
 * The reset charge: dial it in, arm it, and the countdown gives the world
 * those chunks back - completely back.
 *
 * <p>How a reset works once the countdown hits zero:</p>
 * <ol>
 *   <li>Every living thing still standing inside the blast is pruned, using
 *       the TemPad's own "you stopped being canon" removal - pruner credit
 *       goes to whoever armed the charge if they are still online. Mined
 *       scaffolding, boats, item frames and the like are simply discarded.</li>
 *   <li>Each chunk in the square is overwritten on disk with an empty-status
 *       chunk tag, exactly the shape a chunk that has never been generated
 *       would have. There is no public chunk-eviction API, so the trick
 *       instead is that every chunk still loaded in memory has its unsaved
 *       flag cleared first - the normal autosave then leaves the empty tags
 *       alone, and each chunk regenerates through full worldgen the next time
 *       it reloads from disk.</li>
 *   <li>A blast of particles says goodbye to whatever was there.</li>
 * </ol>
 *
 * <p>Countdowns live in memory: a server restart mid-countdown is the one
 * pardon the timeline does not rescind.</p>
 */
public final class ResetCharges {

    private ResetCharges() {}

    /** Countdown length: ten seconds of collecting your things. */
    public static final int COUNTDOWN_TICKS = 200;

    /** Reopening the menu nobody has confirmed yet offers this on the slider. */
    public static final int DEFAULT_RADIUS = 2;

    /** Slider limits, shared by the menu and the packet handler. */
    public static final int MIN_RADIUS = 1;
    public static final int MAX_RADIUS = 16;

    /** One armed charge, minding its own apocalypse. */
    private record Armed(ServerLevel level, BlockPos pos, int radius, long endTick, UUID armerId) {}

    private static final List<Armed> ARMED = new ArrayList<>();

    // ==================================================================
    // Configure (the slider menu's confirm button)
    // ==================================================================

    /**
     * Client asked to store a dial on the charge at these coordinates. The
     * payload radius is clamped here - the client is only a suggestion.
     */
    public static void handleConfigure(ServerPlayer player, TvaNetwork.ResetChargePayload payload) {
        int radius = Math.max(MIN_RADIUS, Math.min(MAX_RADIUS, payload.radius()));

        if (!(player.level() instanceof ServerLevel level)
                || !(level.getBlockEntity(
                        new BlockPos(payload.x(), payload.y(), payload.z()))
                        instanceof ResetChargeBlockEntity charge)) {
            TvaFeedback.actionBar(player, TvaMessages.resetGone());
            return;
        }

        charge.setDial(radius);
        TvaFeedback.actionBar(player, TvaMessages.resetDial(radius));
        level.playSound(null, charge.getBlockPos(), SoundEvents.AMETHYST_BLOCK_CHIME,
                SoundSource.BLOCKS, 0.8F, 1.2F);
        level.sendParticles(ParticleTypes.ELECTRIC_SPARK,
                payload.x() + 0.5, payload.y() + 0.9, payload.z() + 0.5, 12, 0.35, 0.4, 0.35, 0.02);
    }

    // ==================================================================
    // Arm (right-click on the placed block)
    // ==================================================================

    /**
     * Right-clicking a placed charge. Dial 0 retries the menu (it was never
     * confirmed), dial 1..16 arms the countdown.
     */
    public static InteractionResult interactPlaced(Player player, Level level, BlockPos pos) {
        if (!(level instanceof ServerLevel serverLevel)
                || !serverLevel.getBlockState(pos).is(ModContent.RESET_CHARGE.get())) {
            return InteractionResult.PASS;
        }
        if (!(player instanceof ServerPlayer serverPlayer)) {
            return InteractionResult.PASS;
        }
        if (!(serverLevel.getBlockEntity(pos) instanceof ResetChargeBlockEntity charge)) {
            return InteractionResult.PASS;
        }

        int dial = charge.dial();
        if (dial < MIN_RADIUS) {
            // Never confirmed - send the menu back instead of arming a blank.
            TvaNetwork.sendToPlayer(serverPlayer, new TvaNetwork.OpenResetChargeMenuPayload(
                    pos.getX(), pos.getY(), pos.getZ(), dial));
            return InteractionResult.SUCCESS;
        }

        if (isArmed(serverLevel, pos)) {
            TvaFeedback.actionBar(serverPlayer, TvaMessages.resetAlreadyArmed());
            return InteractionResult.SUCCESS;
        }

        arm(serverLevel, pos, dial, serverPlayer.getUUID());
        TvaFeedback.actionBar(serverPlayer, TvaMessages.resetArmed(10));
        // She noticed. She is not thrilled.
        com.tvatech.system.MinutesAI.onResetArmed(serverPlayer, dial);
        serverLevel.playSound(null, pos, SoundEvents.BELL_RESONATE, SoundSource.BLOCKS, 1.0F, 0.7F);
        serverLevel.sendParticles(ParticleTypes.FLAME,
                pos.getX() + 0.5, pos.getY() + 1.0, pos.getZ() + 0.5, 40, 0.4, 0.6, 0.4, 0.01);
        return InteractionResult.SUCCESS;
    }

    private static boolean isArmed(ServerLevel level, BlockPos pos) {
        for (Armed armed : ARMED) {
            if (armed.level() == level && armed.pos().equals(pos)) {
                return true;
            }
        }
        return false;
    }

    private static void arm(ServerLevel level, BlockPos pos, int radius, UUID armerId) {
        long end = level.getServer().getTickCount() + COUNTDOWN_TICKS;
        ARMED.add(new Armed(level, pos, radius, end, armerId));
    }

    /**
     * The charge at these coordinates is gone (someone mined it) - throw
     * away its countdown, if it had one. Wired from
     * {@code ResetChargeBlock}, so an armed charge breaks the same
     * way an unarmed one does: the past does not detonate from a block that
     * no longer exists.
     */
    public static void disarm(Level level, BlockPos pos) {
        boolean removed = ARMED.removeIf(armed ->
                armed.level() == level && armed.pos().equals(pos));
        if (removed && level instanceof ServerLevel serverLevel) {
            serverLevel.playSound(null, pos, SoundEvents.FIRE_EXTINGUISH,
                    SoundSource.BLOCKS, 0.8F, 1.4F);
            serverLevel.sendParticles(ParticleTypes.SMOKE,
                    pos.getX() + 0.5, pos.getY() + 0.7, pos.getZ() + 0.5, 14, 0.3, 0.3, 0.3, 0.01);
        }
    }

    // ==================================================================
    // The countdown
    // ==================================================================

    /**
     * Per-server-tick maintenance. Wired from {@code TvaEvents#onServerTick}.
     */
    public static void tick(MinecraftServer server) {
        if (ARMED.isEmpty()) {
            return;
        }

        long now = server.getTickCount();
        Iterator<Armed> it = ARMED.iterator();
        while (it.hasNext()) {
            Armed armed = it.next();
            long left = armed.endTick() - now;
            if (left <= 0) {
                it.remove();
                detonate(armed);
                continue;
            }
            if (left == 60 || left == 40) {
                pulse(armed, left == 60 ? 3 : 2);
            }
        }
    }

    /** A polite countdown beat: sound, sparks and the seconds left for people nearby. */
    private static void pulse(Armed armed, long secondsLeft) {
        ServerLevel level = armed.level();
        BlockPos pos = armed.pos();
        level.playSound(null, pos, SoundEvents.BELL_RESONATE, SoundSource.BLOCKS, 0.9F, 0.7F);
        level.sendParticles(ParticleTypes.FLAME,
                pos.getX() + 0.5, pos.getY() + 1.0, pos.getZ() + 0.5, 20, 0.35, 0.5, 0.35, 0.01);

        ChunkPos centre = chunkOf(pos);
        String text = String.valueOf(secondsLeft);
        for (ServerPlayer player : level.players()) {
            if (insideSquare(centre, player.chunkPosition(), armed.radius())) {
                TvaFeedback.actionBar(player, TvaMessages.resetCountdown(text));
            }
        }
    }

    // ==================================================================
    // Detonation
    // ==================================================================

    private static void detonate(Armed armed) {
        ServerLevel level = armed.level();
        BlockPos pos = armed.pos();
        int radius = armed.radius();
        ChunkPos centre = chunkOf(pos);

        // Credit anyone still online with the sweep, whatever the verdict.
        ServerPlayer armer = level.getServer().getPlayerList().getPlayer(armed.armerId());

        // 1. Everyone and everything inside loses its place in this timeline.
        // (Discards are deferred; the AABB covers the flat blast square from
        // bedrock to build limit.)
        int chunkMinX = (centre.x() - radius) * 16;
        int chunkMinZ = (centre.z() - radius) * 16;
        int chunkMaxX = (centre.x() + radius + 1) * 16 - 1;
        int chunkMaxZ = (centre.z() + radius + 1) * 16 - 1;
        var box = new net.minecraft.world.phys.AABB(
                chunkMinX, level.getMinY(), chunkMinZ,
                chunkMaxX, level.getMinY() + level.getHeight(), chunkMaxZ);
        java.util.function.Predicate<Entity> anyoneInside = e -> true;
        for (Entity entity : level.getEntities((Entity) null, box, anyoneInside)) {
            if (!insideSquare(centre, chunkOf(entity.blockPosition()), radius)) {
                continue;
            }
            if (entity instanceof LivingEntity living) {
                if (living.isAlive()) {
                    Pruning.prune(living, armer);
                }
            } else if (!entity.isRemoved()) {
                // Boats, item frames, the lot - the past has no furniture you
                // brought with you.
                Pruning.pruneNonLiving(entity);
            }
        }

        // 2. The disk is told these chunks never happened.
        eraseChunks(level, centre, radius);

        // 3. Goodbye particles.
        blastFx(level, pos, radius);

        TVATech.LOG.info("TVA: reset charge at {} (radius {}) handed {} chunk(s) back to the past",
                pos.toShortString(), radius, (radius * 2 + 1) * (radius * 2 + 1));
    }

    /**
     * Writes an empty-status chunk tag for every chunk in the square.
     *
     * <p>Open chunks load through {@code ServerChunkCache.chunkMap}, which
     * extends {@code SimpleRegionStorage} - the same I/O worker every later save
     * goes through, so the empty tags simply wait in the worker queue in the
     * order they were written.</p>
     */
    private static void eraseChunks(ServerLevel level, ChunkPos centre, int radius) {
        var cache = level.getChunkSource();
        if (cache == null || cache.chunkMap == null) {
            return;
        }

        CompoundTag empty = new CompoundTag();
        empty.putInt("DataVersion",
                net.minecraft.SharedConstants.getCurrentVersion().dataVersion().version());
        empty.putString("Status", "minecraft:empty");

        int written = 0;
        for (int ox = -radius; ox <= radius; ox++) {
            for (int oz = -radius; oz <= radius; oz++) {
                int cx = centre.x() + ox;
                int cz = centre.z() + oz;

                // A chunk still in memory would overwrite us at next autosave
                // with the world as it is now, which is exactly what this is
                // meant to undo. 26.3's ChunkAccess only has markUnsaved() (a
                // one-way trip), so the flag is cleared reflectively; on
                // failure the chunk simply may not regen until the next
                // worldgen pass, which is the graceful fallback.
                clearUnsavedFlag(cache.getChunkNow(cx, cz));

                cache.chunkMap.write(new ChunkPos(cx, cz), empty);
                written++;
            }
        }
        // Push the queue out now, so the tags are not hostage to a crash.
        cache.chunkMap.synchronize(true);
        TVATech.LOG.debug("TVA: {} empty chunk tag(s) written", written);
    }

    /** Reflects the unsaved flag on {@code ChunkAccess} back to false. */
    private static void clearUnsavedFlag(LevelChunk chunk) {
        if (chunk == null) {
            return;
        }
        try {
            var field = LevelChunk.class.getDeclaredField("unsaved");
            field.setAccessible(true);
            field.set(chunk, false);
        } catch (ReflectiveOperationException | RuntimeException e) {
            // Field renamed or locked down in a future snapshot: not fatal,
            // the charge is just less thorough on this loader.
        }
    }

    /** A ring of collapsing particles and the door sound, for ceremony. */
    private static void blastFx(ServerLevel level, BlockPos pos, int radius) {
        level.playSound(null, pos, SoundEvents.TOTEM_USE, SoundSource.PLAYERS, 1.2F, 0.6F);
        level.playSound(null, pos, SoundEvents.BEACON_DEACTIVATE, SoundSource.PLAYERS, 1.2F, 0.5F);

        // Collapse: sparks rushing inward along the axis above the charge.
        level.sendParticles(ParticleTypes.PORTAL,
                pos.getX() + 0.5, pos.getY() + 1.0, pos.getZ() + 0.5,
                120, radius + 1.0, 1.4, radius + 1.0, Math.max(0.06, radius / 24.0));
        level.sendParticles(ParticleTypes.SMOKE,
                pos.getX() + 0.5, pos.getY() + 1.0, pos.getZ() + 0.5,
                80, radius + 0.5, 1.0, radius + 0.5, 0.03);
    }

    // ==================================================================
    // Small helpers
    // ==================================================================

    private static ChunkPos chunkOf(BlockPos pos) {
        return new ChunkPos(pos.getX() >> 4, pos.getZ() >> 4);
    }

    /** True when {@code at} lies within {@code radius} chunks of {@code centre} (X/Z square). */
    private static boolean insideSquare(ChunkPos centre, ChunkPos at, int radius) {
        return Math.abs(at.x() - centre.x()) <= radius && Math.abs(at.z() - centre.z()) <= radius;
    }
}
