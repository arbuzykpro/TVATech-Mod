package com.tvatech.system;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import com.tvatech.ModContent;
import com.tvatech.TvaMessages;
import com.tvatech.entity.TvaPortalEntity;
import com.tvatech.util.TvaFeedback;

/**
 * Time doors you can walk through.
 *
 * <p>Pressing TRAVEL does not blink you anywhere. The TemPad opens a real
 * animated TVA portal a few paces in front of you: a glowing doorway
 * whose colour and opening/closing animations are configurable. It stands for
 * ten seconds. Walk into it and you travel; stand still and it closes on its
 * own.</p>
 *
 * <p>Every door is a session: where it was built, where it is going, how far
 * through its own life it is, and the short-lived {@link TvaPortalEntity} that
 * carries its look to every client. The server owns the session; no blocks are
 * placed or removed at all.</p>
 */
public final class TimedoorPortal {

    private TimedoorPortal() {}

    /** How long a door stays open, in ticks. Ten seconds. */
    public static final int LIFETIME = 200;

    /** The portal's visible size, in blocks.*/
    static final float WIDTH = 1.4F;
    static final float HEIGHT = 2.4F;

    private static final Map<UUID, Session> SESSIONS = new HashMap<>();
    /** The latest test door of each player. */
    private static final Map<UUID, TvaPortalEntity> PREVIEWS = new HashMap<>();

    /** Where walking through a door takes you. */
    public record Destination(ServerLevel level, BlockPos pos, long day, int hour,
                              boolean useTime, boolean tva, boolean cell,
                              int facing, boolean floor) {

        public static Destination to(ServerLevel level, BlockPos pos) {
            return new Destination(level, pos.immutable(), 0, 0, false, false, false,
                    TvaMarks.ANY_FACING, false);
        }

        public static Destination timed(ServerLevel level, BlockPos pos,
                                        long day, int hour) {
            return new Destination(level, pos.immutable(), day, hour, true, false, false,
                    TvaMarks.ANY_FACING, false);
        }

        public static Destination toTva() {
            return new Destination(null, new BlockPos(0, 0, 0), 0, 0, false, true, false,
                    TvaMarks.ANY_FACING, false);
        }

        /** The same trip, run as a time cell - the red trap doorway. */
        public Destination withCell() {
            return new Destination(level, pos, day, hour, useTime, tva, true, facing, floor);
        }

        /** The same trip, with the way you face and where you may land. */
        public Destination arriving(int facing, boolean floor) {
            return new Destination(level, pos, day, hour, useTime, tva, cell, facing, floor);
        }

        /** Where a traveller really comes out, looked up when they step in. */
        BlockPos landing() {
            return floor ? TimeTravel.floorSpot(level, pos) : TimeTravel.nearestSafe(level, pos);
        }

        /** The yaw to arrive with, for someone who walked in with this one. */
        float yaw(float walkedIn) {
            return facing == TvaMarks.ANY_FACING ? walkedIn : facing;
        }
    }

    // ------------------------------------------------------------------
    // The session
    // ------------------------------------------------------------------

    /** One open doorway, and where walking into it takes you. */
    private static final class Session {
        final UUID playerId;
        /** The traveller. Held directly, so a door never depends on a lookup. */
        final ServerPlayer player;
        final ServerLevel origin;
        /** Bottom-centre of the doorway. */
        final Vec3 pos;
        /** The block it stands in, for sounds. */
        final BlockPos base;
        /** The way the doorway faces, in radians. */
        final double yaw;
            /** The animated portal body, synced to every nearby client. */
        final TvaPortalEntity entity;
        /** The walk-through volume of the doorway. */
        final AABB area;
        final Destination destination;
        /** True when this doorway runs red: a time cell trap. */
        final boolean cell;

        /** True once the owner has taken their own trip; the door stays up
         * for anyone else who wants to follow through. */
        boolean openerDeparted;
        /** True when the owner logged out: the door outlives them until its
         * lifetime runs out, so followers are not stranded mid-walk. */
        boolean openerLost;

        int age;
        /** The age at which the door shuts itself. */
        int expires;
        int closeAge;
        boolean closing;

        Session(ServerPlayer player, ServerLevel origin, Vec3 pos, float yaw,
                Destination destination) {
            this.playerId = player.getUUID();
            this.player = player;
            this.expires = Workshop.doorTime(player);
            this.origin = origin;
            this.pos = pos;
            this.base = BlockPos.containing(pos);
            this.yaw = Math.toRadians(yaw);
                        this.destination = destination;
            this.cell = destination.cell();

            double spanX = Math.abs(Math.cos(this.yaw)) * (WIDTH * 0.5 + 0.15)
                    + Math.abs(Math.sin(this.yaw)) * 0.5;
            double spanZ = Math.abs(Math.sin(this.yaw)) * (WIDTH * 0.5 + 0.15)
                    + Math.abs(Math.cos(this.yaw)) * 0.5;
            this.area = new AABB(pos.x - spanX, pos.y, pos.z - spanZ,
                    pos.x + spanX, pos.y + HEIGHT, pos.z + spanZ);

            TvaPortalEntity portal = new TvaPortalEntity(ModContent.TVA_PORTAL.get(), origin);
            portal.setPos(pos);
            portal.setYRot(yaw);
            portal.setOldPosAndRot();
            TvaPortalStyle.Look look = TvaPortalStyle.of(player);
            portal.configure(look.color(this.cell), look.openAnim(), look.closeAnim(),
                    look.openTicks(), look.closeTicks(), WIDTH, HEIGHT);
            origin.addFreshEntity(portal);
            this.entity = portal;
        }
    }

    // ------------------------------------------------------------------
    // Opening
    // ------------------------------------------------------------------

    /**
     * Opens a doorway in front of the player.
     *
     * @return true if a door went up, false if there was no room for one
     */
    public static boolean open(ServerPlayer player, Destination destination) {
        if (TheVoid.blocks(player)) {
            return false;
        }
        // Building a door means reaching for the TemPad again; that is the
        // one gesture a time cell respects, so it lets its prisoner go.
        TimeCells.release(player.getUUID());
        ServerLevel level = player.level();
        close(player, false);

        DoorPlacement.Spot spot = DoorPlacement.find(player, level, WIDTH, HEIGHT);
        if (spot == null) {
            return false;
        }

        BlockPos base = BlockPos.containing(spot.pos());
        Session session = new Session(player, level, spot.pos(), spot.yaw(),
                destination);
        SESSIONS.put(player.getUUID(), session);

        // Dialling a door is a real TemPad use, even if the owner only watches
        // it stand there. Followers do not pick up this residue.
        ServerLevel glitchLevel = (ServerLevel) player.level();
        long[] clock = WorldTime.now(glitchLevel);
        long dialled = destination.day() * 24L + destination.hour();
        long current = clock[0] * 24L + clock[1];
        int hours = destination.useTime()
                ? (int) Math.min(72L, Math.abs(dialled - current))
                : 0;
        BlockPos glitchTarget = destination.tva() ? player.blockPosition() : destination.pos();
        TimeGlitch.noteUse(player, player.blockPosition(), glitchTarget, hours);

        // A short charge, so the door hums to life rather than simply appearing.
        level.playSound(null, base, SoundEvents.RESPAWN_ANCHOR_CHARGE,
                SoundSource.PLAYERS, 0.6F, 1.4F);
        level.playSound(null, base, SoundEvents.BEACON_POWER_SELECT,
                SoundSource.PLAYERS, 0.7F, 1.7F);

        TvaFeedback.actionBar(player, TvaMessages.doorOpened(LIFETIME / 20));
        return true;
    }

    /**
     * Spawns a standalone doorway to show off the player's portal style.
     *
     * <p>No travel, no session, no TemPad charge: the entity plays the open
     * animation, holds for a moment, then plays the close animation and
     * discards itself.</p>
     */
    public static boolean preview(ServerPlayer player, boolean cell) {
        ServerLevel level = player.level();
        DoorPlacement.Spot spot = DoorPlacement.find(player, level, WIDTH, HEIGHT);
        if (spot == null) {
            return false;
        }
        TvaPortalEntity portal = new TvaPortalEntity(ModContent.TVA_PORTAL.get(), level);
        portal.setPos(spot.pos());
        portal.setYRot(spot.yaw());
        portal.setOldPosAndRot();
        TvaPortalStyle.Look look = TvaPortalStyle.of(player);
        portal.configure(look.color(cell), look.openAnim(), look.closeAnim(),
                look.openTicks(), look.closeTicks(), WIDTH, HEIGHT);
        level.addFreshEntity(portal);
        portal.startPreview();
        // One at a time, or trying out colours fills the room with doors.
        TvaPortalEntity last = PREVIEWS.put(player.getUUID(), portal);
        if (last != null) {
            last.discard();
        }
        level.playSound(null, BlockPos.containing(spot.pos()), SoundEvents.RESPAWN_ANCHOR_CHARGE,
                SoundSource.PLAYERS, 0.6F, 1.4F);
        return true;
    }

    // ------------------------------------------------------------------
    // Ticking
    // ------------------------------------------------------------------

    /** Called once per server tick. */
    public static void tick(MinecraftServer server) {
        ArrivalPortal.tick();
        if (SESSIONS.isEmpty()) {
            return;
        }
        for (Session session : new ArrayList<>(SESSIONS.values())) {
            step(session);
        }
    }

    private static void step(Session session) {
        session.age++;
        if (session.closing) {
            session.closeAge++;
            sync(session);
            if (session.closeAge >= session.entity.closeTicks()) {
                SESSIONS.remove(session.playerId);
                tearDown(session);
            }
            return;
        }
        sync(session);
        stepMobs(session);

        ServerPlayer opener = session.player;
        boolean openerHere = !session.openerLost && opener != null && opener.isAlive()
                && opener.level() == session.origin;

        // Any other agent standing in the doorway takes the same trip. The
        // door was already paid for and dialled by its owner, so following
        // costs nothing - just step in.
        for (ServerPlayer follower : session.origin.getEntitiesOfClass(ServerPlayer.class,
                fieldArea(session), p -> p != opener && p.isAlive() && !p.isRemoved())) {
            if (TemporalTravelFX.isTravelling(follower)) {
                continue;
            }
            if (inside(session, follower)) {
                departFollower(session, follower);
            }
        }

        if (openerHere && !session.openerDeparted && !TemporalTravelFX.isTravelling(opener)
                && inside(session, opener)) {
            // The owner takes their own course. The door no longer shuts
            // behind them: it stands until its lifetime runs out, so the
            // rest of the crew can follow through the same doorway.
            if (depart(session, opener)) {
                session.openerDeparted = true;
                session.expires = session.age + Workshop.doorTime(opener);   // a full window for whoever follows
            } else {
                // Refused (no charge, cooling down, ...): the gadget's
                // feedback already said why. Shut the door as before.
                session.closing = true;
                session.closeAge = 0;
            }
            return;
        }

        if (!openerHere && !session.openerDeparted && !session.openerLost) {
            // Died or left the dimension before ever going through: the door
            // has nobody to hold it open. After a logout it stays up, so
            // followers are not stranded.
            remove(session);
            return;
        }

        if (session.age >= session.expires) {
            session.closing = true;
            session.closeAge = 0;
            if (openerHere) {
                TvaFeedback.actionBar(opener, TvaMessages.doorExpired());
            }
        }
    }

    /** Drives the portal's animation phase. */
    private static void sync(Session session) {
        TvaPortalEntity entity = session.entity;
        if (entity.isRemoved()) {
            return;
        }
        byte phase;
        if (session.closing) {
            phase = TvaPortalEntity.PHASE_CLOSING;
        } else if (session.age < entity.openTicks()) {
            phase = TvaPortalEntity.PHASE_OPENING;
        } else {
            phase = TvaPortalEntity.PHASE_OPEN;
        }
        entity.setPhase(phase);
    }

    /**
     * Is this entity touching the doorway's surface?
     *
     * <p>Measured along the door itself: the axis-aligned area around a door
     * standing diagonally reaches well past the light.</p>
     */
    private static boolean inside(Session session, Entity entity) {
        AABB box = entity.getBoundingBox();
        if (!box.intersects(session.area)) {
            return false;
        }
        double dx = entity.getX() - session.pos.x;
        double dz = entity.getZ() - session.pos.z;
        double across = dx * Math.cos(session.yaw) - dz * Math.sin(session.yaw);
        double out = dx * Math.sin(session.yaw) + dz * Math.cos(session.yaw);
        double half = entity.getBbWidth() * 0.5;
        return Math.abs(across) <= WIDTH * 0.5 + half * 0.5
                && Math.abs(out) <= 0.25 + half;
    }

    // ------------------------------------------------------------------
    // Other travellers
    // ------------------------------------------------------------------

    /**
     * Anything standing in the field takes the trip with the door's course.
     *
     * <p>Mobs, dropped items, minecarts - whatever wanders in moves to the
     * destination just as the owner would, minus the bookkeeping only a
     * player can carry: no clock pinning, no timeline log. Other players
     * take the trip too, with full bookkeeping, through {@link
     * #departFollower} - the door is dialled once and anyone may follow.</p>
     */
    private static void stepMobs(Session session) {
        List<Entity> travellers = session.origin.getEntitiesOfClass(Entity.class,
                fieldArea(session),
                e -> canBeSent(e) && inside(session, e));
        for (Entity traveller : travellers) {
            sendEntity(session, traveller);
        }
    }

    /**
     * Whether a doorway carries this entity off when it touches the light.
     *
     * <p>Never the doors themselves: a portal always stands in its own field,
     * so it would send itself to the destination the moment it opened and
     * leave the traveller looking at an empty spot.</p>
     */
    static boolean canBeSent(Entity entity) {
        return entity.isAlive() && !entity.isRemoved()
                && !(entity instanceof Player) && !(entity instanceof TvaPortalEntity);
    }

    /** The space of the whole open doorway, for the entity sweep. */
    private static AABB fieldArea(Session session) {
        return session.area;
    }

    /** Moves one creature or object through to the door's destination. */
    private static void sendEntity(Session session, Entity entity) {
        Destination destination = session.destination;
        ServerLevel target;
        BlockPos arrival;

        if (session.cell) {
            // A red door: the traveller is taken by the cell, not ferried.
            TimeCells.trap(entity, destination);
            return;
        }

        if (destination.tva()) {
            // Past the first hour everything ends up at the landing gate.
            target = session.origin.getServer().getLevel(com.tvatech.system.TemPadMenu.TVA);
            if (target == null) {
                return;
            }
            com.tvatech.system.TvaVault.ensureBuilt(target, new BlockPos(0, TvaVault.FLOOR_Y, 0));
            arrival = new BlockPos(0, TvaVault.FLOOR_Y + 1, TvaVault.ARRIVAL_Z);
        } else {
            target = destination.level();
            arrival = destination.landing();
            if (destination.useTime()) {
                // The whole doorway shares the clock the owner dialled in,
                // so a beast stepping in first lands in the same moment.
                WorldTime.setTime(target, destination.day(), destination.hour());
                Timeline.arriveAt(target, arrival);
                arrival = TimeTravel.nearestSafe(target, arrival);
            }
        }

        // The same passage puff the hop uses, at both ends.
        session.origin.sendParticles(ParticleTypes.ELECTRIC_SPARK,
                entity.getX(), entity.getY() + 1.0, entity.getZ(),
                24, 0.4, 0.8, 0.4, 0.08);

        entity.setYRot(destination.yaw(entity.getYRot()));
        boolean moved = moveEntity(entity, target,
                arrival.getX() + 0.5, arrival.getY(), arrival.getZ() + 0.5);

        if (moved) {
            TvaPortalStyle.Look look = TvaPortalStyle.of(session.player);
            Vec3 spot = Vec3.atBottomCenterOf(arrival);
            if (!ArrivalPortal.openBehind(target, spot, entity.getYRot(), look, false)) {
                ArrivalPortal.open(target, spot, entity.getYRot(), look, false);
            }
            target.playSound(null, arrival, SoundEvents.PORTAL_TRAVEL,
                    SoundSource.PLAYERS, 0.7F, 1.0F);
        }
    }

    // ------------------------------------------------------------------
    // Travelling
    // ------------------------------------------------------------------

    /**
     * This version's cross-level {@code Entity#teleportTo} flavor.
     *
     * <p>Both flavors move a creature of any kind to an exact spot in another
     * dimension; the 26.3 one just carries one extra argument.</p>
     */
    static boolean moveEntity(Entity entity, ServerLevel target,
                              double x, double y, double z) {
        return entity.teleportTo(target, x, y, z, java.util.Set.of(),
                entity.getYRot(), entity.getXRot(), true);
    }

    private static boolean depart(Session session, ServerPlayer player) {
        Destination destination = session.destination;

        if (destination.cell()) {
            // The red door: the trip is the trap. The cell files them away,
            // lifts them into the sky above the destination and lets them
            // fall without harm, again and again, until a TemPad takes them
            // out.
            TimeCells.trap(player, destination);
            return true;
        }

        if (destination.tva()) {
            TemPadMenu.goToTva(player);
            // The vault may not exist on this world: then nobody went anywhere.
            return player.level() != session.origin;
        }

        if (destination.useTime()) {
            // Put the clock where they asked for it, then go.
            WorldTime.setTime(destination.level(), destination.day(), destination.hour());
            Timeline.arriveAt(destination.level(), destination.landing());
            TimeTravel.markExplicitClock(player);
        }
        return TimeTravel.hopTo(player, destination.level(), destination.landing(),
                destination.yaw(player.getYRot()));
    }

    /**
     * Another player walked into someone else's door: they take the same
     * trip, to the same dialled moment, without needing a gadget of their
     * own. The door's owner already spent the charge and did the dialling -
     * following is free.
     */
    private static void departFollower(Session session, ServerPlayer player) {
        Destination destination = session.destination;

        if (destination.cell()) {
            // A red door takes whoever steps in, owner or not.
            TimeCells.trap(player, destination);
            return;
        }

        if (destination.tva()) {
            TemPadMenu.goToTva(player);
            return;
        }

        if (destination.useTime()) {
            // The same dialled moment as the owner's course - not a fresh
            // dice roll that would shove the world while they watch.
            WorldTime.setTime(destination.level(), destination.day(), destination.hour());
            Timeline.arriveAt(destination.level(), destination.landing());
            TimeTravel.markExplicitClock(player);
        }
        BlockPos landing = TimeTravel.nearestSafe(destination.level(), destination.landing());
        TimeTravel.walkThrough(player, destination.level(), landing, destination.yaw(player.getYRot()));
        TimeTravel.onArrived(player, landing);
    }

    // ------------------------------------------------------------------
    // Closing
    // ------------------------------------------------------------------

    /** Shuts a door early - because the traveller is gone, or asked again. */
    public static void close(ServerPlayer player, boolean loudly) {
        Session session = SESSIONS.remove(player.getUUID());
        if (session == null) {
            return;
        }
        if (loudly) {
            session.origin.playSound(null, session.base, SoundEvents.BEACON_DEACTIVATE,
                    SoundSource.PLAYERS, 0.6F, 1.5F);
            TvaFeedback.actionBar(player, TvaMessages.doorClosed());
        }
        tearDown(session);
    }

    /** Shuts a door by identity, for the logout hook. */
    public static void close(UUID playerId) {
        Session session = SESSIONS.remove(playerId);
        if (session != null) {
            tearDown(session);
        }
    }

    /**
     * The door's owner logged out. The door itself stays up for the rest of
     * its lifetime, so anyone already walking towards it can still follow -
     * it just stops listening to its owner, who is no longer there.
     */
    public static void openerLeft(UUID playerId) {
        Session session = SESSIONS.get(playerId);
        if (session != null) {
            session.openerLost = true;
        }
    }

    private static void remove(Session session) {
        SESSIONS.remove(session.playerId);
        tearDown(session);
    }

    /** Takes the portal entity back out of the world with a last puff. */
    private static void tearDown(Session session) {
        AABB a = session.area;
        session.origin.sendParticles(ParticleTypes.PORTAL,
                a.minX + (a.maxX - a.minX) * 0.5,
                a.minY + (a.maxY - a.minY) * 0.5,
                a.minZ + (a.maxZ - a.minZ) * 0.5,
                12, 0.3, 0.7, 0.3, 0.1);
        if (!session.entity.isRemoved()) {
            session.entity.discard();
        }
        session.origin.playSound(null, session.base, SoundEvents.PORTAL_TRIGGER,
                SoundSource.PLAYERS, 0.7F, 0.7F);
    }

    /** Bottom-centre of this player's open door, or null without one. */
    static Vec3 doorPosition(ServerPlayer player) {
        Session session = SESSIONS.get(player.getUUID());
        return session == null ? null : session.pos;
    }

    /** True when this player already has a door standing. */
    public static boolean isOpen(ServerPlayer player) {
        return SESSIONS.containsKey(player.getUUID());
    }

    /**
     * Travels with no door at all.
     *
     * <p>The fallback for a player with no clear space in front of them. Being
     * unable to open a doorway is not a reason to be stranded where you
     * stand.</p>
     */
    public static void stepThroughNow(ServerPlayer player, Destination destination) {
        TimeCells.release(player.getUUID());
        Session session = new Session(player, player.level(), player.position(), 0.0F,
                destination);
        try {
            depart(session, player);
        } finally {
            if (!session.entity.isRemoved()) {
                session.entity.discard();
            }
        }
    }

    /** Drops every open door. */
    public static void closeAll() {
        for (Session session : new ArrayList<>(SESSIONS.values())) {
            remove(session);
        }
        SESSIONS.clear();
        PREVIEWS.clear();
        ArrivalPortal.clear();
    }
}
