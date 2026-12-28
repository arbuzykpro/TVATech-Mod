package com.tvatech.system;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import com.tvatech.ModContent;
import com.tvatech.entity.TvaPortalEntity;

/**
 * The portal that greets a traveller on the far side.
 *
 * <p>It is only a sight: it opens behind whoever just landed, as if they had
 * stepped out of it, stands for a moment and closes itself. With a wall at
 * their back it opens in view instead. Walking into it does nothing.</p>
 */
public final class ArrivalPortal {

    private ArrivalPortal() {}

    /** Ticks a portal stands open between its two animations. */
    private static final int HOLD = 50;
    /** The same after changing dimension, when the traveller's screen is still loading. */
    private static final int HOLD_NEW_WORLD = 110;
    /** Ticks to let the traveller's client settle before the portal opens. */
    private static final int SETTLE = 3;
    private static final int SETTLE_NEW_WORLD = 20;
    /** After this long without room for a portal, a puff of particles has to do. */
    private static final int GIVE_UP = 40;

    private static final class Landing {
        final ServerPlayer player;
        final ServerLevel level;
        final boolean newWorld;
        int age;

        Landing(ServerPlayer player, boolean newWorld) {
            this.player = player;
            this.level = (ServerLevel) player.level();
            this.newWorld = newWorld;
        }
    }

    private static final Map<UUID, Landing> LANDINGS = new HashMap<>();

    /** Call right after a player has been moved; {@code from} is null when they respawned. */
    public static void greet(ServerPlayer player, ServerLevel from) {
        LANDINGS.put(player.getUUID(), new Landing(player, player.level() != from));
    }

    /**
     * Call right after a player walked through a door: they step out of one
     * that already stands open behind them. Without room for it there, it
     * opens in view as {@link #greet} does.
     */
    static void stepOut(ServerPlayer player, ServerLevel from) {
        if (openBehind((ServerLevel) player.level(), player.position(), player.getYRot(),
                TvaPortalStyle.of(player), player.level() != from)) {
            LANDINGS.remove(player.getUUID());
        } else {
            greet(player, from);
        }
    }

    /** @return false when a wall is in the way */
    static boolean openBehind(ServerLevel level, Vec3 feet, float yaw, TvaPortalStyle.Look look,
                              boolean newWorld) {
        double gaze = Math.toRadians(yaw);
        double dx = -Math.sin(gaze);
        double dz = Math.cos(gaze);
        // On a slope the ground behind them may be a step or two higher.
        Vec3 pos = null;
        for (int rise = 0; rise <= 2 && pos == null; rise++) {
            Vec3 spot = feet.add(-dx, rise, -dz);
            if (DoorPlacement.fits(level, spot, dx, dz, TimedoorPortal.WIDTH, TimedoorPortal.HEIGHT)) {
                pos = spot;
            }
        }
        if (pos == null) {
            return false;
        }
        TvaPortalEntity portal = open(level, pos, (float) Math.toDegrees(Math.atan2(dx, dz)), look, false,
                newWorld ? HOLD_NEW_WORLD : HOLD);
        if (portal != null) {
            portal.skipOpening();
        }
        return true;
    }

    /** Called once per server tick. */
    static void tick() {
        for (Iterator<Landing> it = LANDINGS.values().iterator(); it.hasNext(); ) {
            Landing landing = it.next();
            ServerPlayer player = landing.player;
            if (player.isRemoved() || !player.isAlive() || player.level() != landing.level) {
                it.remove();
                continue;
            }
            if (player.isChangingDimension()) {
                continue;
            }
            landing.age++;
            int settle = landing.newWorld ? SETTLE_NEW_WORLD : SETTLE;
            if (landing.age < settle) {
                continue;
            }
            boolean patient = landing.age < settle + GIVE_UP;
            if (patient && player.connection != null && !player.onGround() && !player.getAbilities().flying) {
                // Still falling: the portal belongs where they come down.
                continue;
            }
            if (openBehind(landing.level, player.position(), player.getYRot(), TvaPortalStyle.of(player),
                    landing.newWorld)) {
                it.remove();
                continue;
            }
            DoorPlacement.Spot spot = DoorPlacement.find(player, landing.level,
                    TimedoorPortal.WIDTH, TimedoorPortal.HEIGHT);
            if (spot != null) {
                it.remove();
                open(landing.level, spot.pos(), spot.yaw(), TvaPortalStyle.of(player), false,
                        landing.newWorld ? HOLD_NEW_WORLD : HOLD);
            } else if (!patient) {
                it.remove();
                landing.level.sendParticles(ParticleTypes.PORTAL,
                        player.getX(), player.getY() + 1.0, player.getZ(), 48, 0.6, 1.0, 0.6, 0.08);
            }
        }
    }

    /** Opens one at an exact spot, for travellers without a view of their own. */
    static void open(ServerLevel level, Vec3 pos, float yaw, TvaPortalStyle.Look look, boolean cell) {
        open(level, pos, yaw, look, cell, HOLD);
    }

    /** @return the new portal, or null when one already stands there */
    private static TvaPortalEntity open(ServerLevel level, Vec3 pos, float yaw, TvaPortalStyle.Look look,
                                        boolean cell, int hold) {
        // A crowd coming through together shares one portal.
        if (!level.getEntitiesOfClass(TvaPortalEntity.class, AABB.ofSize(pos, 3.0, 3.0, 3.0),
                p -> p.phase() != TvaPortalEntity.PHASE_CLOSING
                        && p.position().distanceToSqr(pos) < 1.5 * 1.5).isEmpty()) {
            return null;
        }
        TvaPortalEntity portal = new TvaPortalEntity(ModContent.TVA_PORTAL.get(), level);
        portal.setPos(pos);
        portal.setYRot(yaw);
        portal.setOldPosAndRot();
        portal.configure(look.color(cell), look.openAnim(), look.closeAnim(),
                look.openTicks(), look.closeTicks(), TimedoorPortal.WIDTH, TimedoorPortal.HEIGHT);
        level.addFreshEntity(portal);
        portal.playOnce(hold);
        level.playSound(null, BlockPos.containing(pos), SoundEvents.RESPAWN_ANCHOR_CHARGE,
                SoundSource.PLAYERS, 0.5F, 1.4F);
        return portal;
    }

    /** True while a traveller has landed but their portal has not opened yet. */
    static boolean isExpected(ServerPlayer player) {
        return LANDINGS.containsKey(player.getUUID());
    }

    static void clear() {
        LANDINGS.clear();
    }
}
