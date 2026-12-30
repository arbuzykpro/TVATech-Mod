package com.tvatech.system;

import com.tvatech.ModContent;
import com.tvatech.TVATech;
import com.tvatech.TvaConfig;
import com.tvatech.TvaMessages;
import com.tvatech.entity.BranchEntity;
import com.tvatech.entity.TvaPerson;
import com.tvatech.util.TvaData;
import com.tvatech.util.TvaFeedback;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/**
 * What happens to people who bend time too often.
 *
 * <p>Every jump strains the timeline a little, and rest mends it. Strain it too
 * far and a branch grows out of the ground nearby. Stand at its root until it
 * is put right, or Minutemen come through a door to take you to court.</p>
 */
public final class NexusEvents {

    private NexusEvents() {}

    /** How strained this player's timeline is, 0 to 100. */
    private static final String KEY_STRAIN = "tva_nexus";
    private static final String KEY_STATE = "tva_nexus_state";
    private static final String KEY_X = "tva_nexus_x";
    private static final String KEY_Y = "tva_nexus_y";
    private static final String KEY_Z = "tva_nexus_z";
    /** Ticks left in the current state. */
    private static final String KEY_LEFT = "tva_nexus_left";
    /** Where they were arrested. */
    private static final String KEY_FROM = "tva_nexus_from";
    private static final String[] KEYS = {KEY_STRAIN, KEY_STATE, KEY_X, KEY_Y, KEY_Z, KEY_LEFT};

    static final int CALM = 0;
    static final int BRANCHING = 1;
    static final int WANTED = 2;
    static final int ARRESTED = 3;
    /** Has the TVA's own Loom, or did a moment ago. */
    static final int HEIST = 4;

    static final int FULL = 100;
    private static final int WARNING = 65;
    /** One point of strain goes away in this many ticks. */
    private static final int REST = 30 * 20;
    static final int TO_RED_LINE = 180 * 20;
    private static final int MEND = 6 * 20;
    private static final double REACH = 4.0;
    private static final int HUNTED = 60 * 20;
    private static final double GRAB = 1.9;
    /** What the judge takes, in merits. */
    public static final int FINE = 3;
    /** What putting it right pays. */
    static final int REWARD = 2;

    /** The three ways out of court. */
    public static final int PAY = 0;
    public static final int ADMIT = 1;
    public static final int ARGUE = 2;

    private static final Random RANDOM = new Random();

    /** The moving parts of one player's trouble. Rebuilt from the saved numbers. */
    private static final class Trouble {
        BranchEntity branch;
        final List<TvaPerson> squad = new ArrayList<>();
        int age;
        int mended;
        /** Ticks since anybody was close to them. */
        int lost;
        int stuck;
        int trial = -1;
    }

    private static final Map<UUID, Trouble> TROUBLES = new HashMap<>();

    // ------------------------------------------------------------------
    // The numbers
    // ------------------------------------------------------------------

    private static int get(ServerPlayer player, String key) {
        return TvaData.entityInt(player, key, 0);
    }

    private static void put(ServerPlayer player, String key, int value) {
        TvaData.setEntityInt(player, key, value);
    }

    public static int strain(ServerPlayer player) {
        return get(player, KEY_STRAIN);
    }

    static int state(ServerPlayer player) {
        return get(player, KEY_STATE);
    }

    /** What a jump costs the timeline: more for turning the clock than for a walk through a door. */
    static int strainOf(int hours) {
        return 7 + Math.min(9, Math.abs(hours) / 4);
    }

    /** Somebody bent time. */
    static void note(ServerPlayer player, int hours) {
        if (!TvaConfig.nexusEvents || player.isCreative() || player.isSpectator() || state(player) != CALM
                || Citadel.ending(player) == Citadel.THRONE || GodLoki.is(player)) {
            return;
        }
        int before = strain(player);
        int after = Math.min(FULL, before + strainOf(hours) * (Citadel.ending(player) == Citadel.FREE ? 2 : 1));
        put(player, KEY_STRAIN, after);
        if (before < WARNING && after >= WARNING) {
            TvaFeedback.chat(player, TvaMessages.tell("nexus.warning").withStyle(ChatFormatting.GOLD));
        }
    }

    static void copy(ServerPlayer from, ServerPlayer to) {
        GodLoki.copy(from, to);
        Council.copy(from, to);
        Workshop.copy(from, to);
        for (String key : KEYS) {
            put(to, key, get(from, key));
        }
        if (state(from) == WANTED) {
            // Nobody arrests a ghost.
            put(to, KEY_STATE, CALM);
            put(to, KEY_STRAIN, 0);
        }
    }

    /** Somebody left the game. */
    public static void left(UUID who) {
        clear(who);
        Council.clear(who);
        GodLoki.clear(who);
    }

    public static void clear(UUID who) {
        Trouble trouble = TROUBLES.remove(who);
        if (trouble != null) {
            if (trouble.branch != null) {
                trouble.branch.discard();
            }
            dismiss(trouble);
        }
    }

    private static void dismiss(Trouble trouble) {
        trouble.squad.forEach(TvaPerson::discard);
        trouble.squad.clear();
    }

    private static void calm(ServerPlayer player, int strain) {
        put(player, KEY_STATE, CALM);
        put(player, KEY_STRAIN, strain);
        clear(player.getUUID());
    }

    // ------------------------------------------------------------------
    // Every tick
    // ------------------------------------------------------------------

    public static void tick(MinecraftServer server) {
        Council.tick(server);
        GodLoki.tick(server);
        for (ServerPlayer player : new ArrayList<>(server.getPlayerList().getPlayers())) {
            if (!player.isAlive() || player.isChangingDimension()) {
                continue;
            }
            int state = state(player);
            if (state == CALM) {
                rest(player);
                continue;
            }
            if (!TvaConfig.nexusEvents) {
                calm(player, 0);
                continue;
            }
            Trouble trouble = TROUBLES.computeIfAbsent(player.getUUID(), k -> new Trouble());
            trouble.age++;
            switch (state) {
                case BRANCHING -> branch(server.overworld(), player, trouble);
                case WANTED, HEIST -> hunt(player, trouble);
                default -> court(player, trouble);
            }
        }
    }

    private static void rest(ServerPlayer player) {
        int strain = strain(player);
        if (strain == 0) {
            return;
        }
        if (strain >= FULL) {
            if (player.tickCount % 20 == 0 && player.level() == player.level().getServer().overworld()
                    && player.onGround() && !TemporalTravelFX.isTravelling(player) && !player.isCreative()
                    && !player.isSpectator()) {
                sprout(player);
            }
        } else if (player.tickCount % REST == 0) {
            put(player, KEY_STRAIN, strain - 1);
        }
    }

    // ------------------------------------------------------------------
    // The branch
    // ------------------------------------------------------------------

    /** Somewhere in view on loaded ground, but not on their doorstep. */
    static boolean sprout(ServerPlayer player) {
        ServerLevel level = (ServerLevel) player.level();
        for (int tries = 0; tries < 24; tries++) {
            double angle = RANDOM.nextDouble() * Math.PI * 2.0;
            double far = 34.0 + RANDOM.nextDouble() * 26.0;
            int x = player.getBlockX() + (int) (Math.cos(angle) * far);
            int z = player.getBlockZ() + (int) (Math.sin(angle) * far);
            if (!level.hasChunkAt(new BlockPos(x, 64, z))) {
                continue;
            }
            int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
            boolean wet = !level.getFluidState(new BlockPos(x, y - 1, z)).isEmpty();
            if (tries < 18 && (wet || Math.abs(y - player.getY()) > 24)) {
                continue;
            }
            put(player, KEY_STATE, BRANCHING);
            put(player, KEY_X, x);
            put(player, KEY_Y, y);
            put(player, KEY_Z, z);
            put(player, KEY_LEFT, TO_RED_LINE);
            TvaFeedback.chat(player, TvaMessages.tell("nexus.sprout").withStyle(ChatFormatting.RED));
            level.playSound(null, player.blockPosition(), SoundEvents.RESPAWN_ANCHOR_DEPLETE.value(),
                    SoundSource.AMBIENT, 1.0F, 0.5F);
            TimeTravel.log(player, "Caused a nexus event");
            return true;
        }
        return false;
    }

    private static void branch(ServerLevel level, ServerPlayer player, Trouble trouble) {
        int left = get(player, KEY_LEFT) - 1;
        put(player, KEY_LEFT, left);
        Vec3 root = new Vec3(get(player, KEY_X) + 0.5, get(player, KEY_Y), get(player, KEY_Z) + 0.5);
        int growth = 100 - left * 100 / TO_RED_LINE;
        if (trouble.branch != null && trouble.branch.isRemoved()) {
            trouble.branch = null;
        }
        if (trouble.branch == null && trouble.age % 10 == 1 && level.hasChunkAt(BlockPos.containing(root))) {
            trouble.branch = new BranchEntity(ModContent.BRANCH.get(), level);
            trouble.branch.setPos(root.x, root.y, root.z);
            trouble.branch.setGrowth(growth);
            level.addFreshEntity(trouble.branch);
        }
        boolean here = player.level() == level && player.position().distanceToSqr(root) < REACH * REACH;
        trouble.mended = Math.max(0, trouble.mended + (here ? 1 : -2));
        if (trouble.branch != null) {
            trouble.branch.setGrowth(growth);
            trouble.branch.setMended(trouble.mended * 100 / MEND);
            if (trouble.age % 4 == 0) {
                level.sendParticles(here ? ParticleTypes.END_ROD : ParticleTypes.FLAME, root.x, root.y + 0.4, root.z,
                        here ? 6 : 3, 0.5, 0.3, 0.5, 0.04);
            }
            if (trouble.age % Math.max(14, 60 - growth / 2) == 0) {
                level.playSound(null, trouble.branch.blockPosition(), SoundEvents.WARDEN_HEARTBEAT,
                        SoundSource.AMBIENT, 2.5F, 0.6F + growth * 0.006F);
            }
        }
        if (trouble.mended >= MEND) {
            mended(level, player, root);
            return;
        }
        if (left <= 0) {
            redLine(player, trouble);
            return;
        }
        if (trouble.age % 5 == 0) {
            TvaFeedback.actionBar(player, status(player, trouble, level, root, left, here));
        }
        if (here && trouble.age % 8 == 0) {
            level.playSound(null, player.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS,
                    0.8F, 0.6F + trouble.mended / (float) MEND);
        }
    }

    private static Component status(ServerPlayer player, Trouble trouble, ServerLevel level, Vec3 root, int left,
                                    boolean here) {
        String clock = String.format(java.util.Locale.ROOT, "%d:%02d", left / 1200, left / 20 % 60);
        if (here) {
            return TvaMessages.plain("nexus.mending", String.valueOf(trouble.mended * 100 / MEND))
                    .withStyle(ChatFormatting.GREEN);
        }
        if (player.level() != level) {
            return TvaMessages.plain("nexus.elsewhere", clock).withStyle(ChatFormatting.RED);
        }
        double dx = root.x - player.getX();
        double dz = root.z - player.getZ();
        return TvaMessages.plain("nexus.status", TheVoid.arrow(player.getYRot(), dx, dz),
                String.valueOf((int) Math.sqrt(dx * dx + dz * dz)), clock).withStyle(ChatFormatting.RED);
    }

    private static void mended(ServerLevel level, ServerPlayer player, Vec3 root) {
        calm(player, 0);
        level.sendParticles(ParticleTypes.END_ROD, root.x, root.y + 6.0, root.z, 120, 0.4, 5.0, 0.4, 0.08);
        level.playSound(null, player.blockPosition(), SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 1.0F, 1.2F);
        VariantHunts.pay(player, REWARD);
        TvaFeedback.chat(player, TvaMessages.tell("nexus.mended", String.valueOf(REWARD)).withStyle(ChatFormatting.GOLD));
        TimeTravel.log(player, "Put a nexus event right");
        Career.grant(player, "nexus");
    }

    // ------------------------------------------------------------------
    // The Minutemen
    // ------------------------------------------------------------------

    private static void redLine(ServerPlayer player, Trouble trouble) {
        if (trouble.branch != null) {
            trouble.branch.discard();
            trouble.branch = null;
        }
        if (!TvaConfig.tvaStaff || TheVoid.isIn(player)) {
            calm(player, 0);
            TvaFeedback.chat(player, TvaMessages.tell("nexus.faded").withStyle(ChatFormatting.GRAY));
            return;
        }
        put(player, KEY_STATE, WANTED);
        put(player, KEY_LEFT, HUNTED);
        trouble.lost = 60;
        TvaFeedback.chat(player, TvaMessages.tell("nexus.wanted").withStyle(ChatFormatting.RED));
        player.level().playSound(null, player.blockPosition(), SoundEvents.RAID_HORN.value(), SoundSource.HOSTILE,
                6.0F, 0.8F);
    }

    /** Can the one at the desk send somebody after them? */
    static boolean canChase(ServerPlayer player) {
        return TvaConfig.nexusEvents && TvaConfig.tvaStaff && player.isAlive() && state(player) == CALM
                && !player.isCreative() && !player.isSpectator() && Citadel.ending(player) != Citadel.THRONE
                && !GodLoki.is(player) && !TheVoid.isIn(player) && !TemPadMenu.TVA.equals(player.level().dimension());
    }

    static void chase(ServerPlayer player) {
        clear(player.getUUID());
        redLine(player, TROUBLES.computeIfAbsent(player.getUUID(), k -> new Trouble()));
    }

    /** Prunes whatever grows because of them. */
    static boolean soothe(ServerPlayer player) {
        int state = state(player);
        if (state == BRANCHING || state == CALM && strain(player) > 0) {
            calm(player, 0);
            return true;
        }
        return false;
    }

    /** They took the Loom. @return false when nobody minds */
    static boolean steal(ServerPlayer player) {
        if (!TvaConfig.nexusEvents || state(player) == ARRESTED) {
            return false;
        }
        clear(player.getUUID());
        put(player, KEY_STATE, HEIST);
        put(player, KEY_LEFT, LoomRoom.HEIST);
        Trouble trouble = new Trouble();
        // A head start.
        trouble.lost = -200;
        TROUBLES.put(player.getUUID(), trouble);
        return true;
    }

    /** @return true when the heist is over, one way or the other */
    private static boolean heist(ServerPlayer player, Trouble trouble, int left) {
        if (LoomRoom.isBack(player.level().getServer())) {
            calm(player, Math.min(strain(player), 60));
            TvaFeedback.chat(player, TvaMessages.tell("heist.returned").withStyle(ChatFormatting.GREEN));
            Career.grant(player, "heist");
            return true;
        }
        if (player.isCreative() || player.isSpectator()) {
            calm(player, 0);
            return true;
        }
        if (left <= 0) {
            LoomRoom.tooLate(player);
            arrest(player, trouble);
            return true;
        }
        return false;
    }

    private static void hunt(ServerPlayer player, Trouble trouble) {
        boolean heist = state(player) == HEIST;
        ServerLevel level = (ServerLevel) player.level();
        int left = get(player, KEY_LEFT) - 1;
        put(player, KEY_LEFT, left);
        if (heist) {
            if (heist(player, trouble, left)) {
                return;
            }
        } else if (left <= 0 || player.isCreative() || player.isSpectator() || TheVoid.isIn(player)) {
            calm(player, 40);
            TvaFeedback.chat(player, TvaMessages.tell("nexus.escaped").withStyle(ChatFormatting.GOLD));
            return;
        }
        if (!heist && TemPadMenu.TVA.equals(level.dimension())) {
            // Of all the places to hide.
            arrest(player, trouble);
            return;
        }
        trouble.squad.removeIf(person -> person.isRemoved() || person.level() != level);
        boolean close = false;
        boolean coming = false;
        for (TvaPerson person : trouble.squad) {
            double distance = person.distanceToSqr(player);
            close |= distance < 26.0 * 26.0;
            person.getLookControl().setLookAt(player, 30.0F, 30.0F);
            if (person.tickCount % 8 == 0 || person.getNavigation().isDone()) {
                person.getNavigation().moveTo(player, 1.3);
            }
            var path = person.getNavigation().getPath();
            coming |= path != null && path.canReach();
            if (distance < GRAB * GRAB && person.hasLineOfSight(player)) {
                if (heist && !LoomRoom.takeBack(player)) {
                    // They hid it. Now nobody can put it back in time.
                    LoomRoom.tooLate(player);
                }
                arrest(player, trouble);
                return;
            }
        }
        trouble.lost = close && coming ? 0 : trouble.lost + 1;
        if (trouble.lost > 100 && !TemporalTravelFX.isTravelling(player)
                && !(heist && (!TvaConfig.tvaStaff || TheVoid.isIn(player)))) {
            // They have doors as well.
            trouble.lost = 0;
            if (close) {
                // Up a tree or behind a wall: one of them skips the walk.
                TvaPerson first = trouble.squad.get(0);
                if (trouble.stuck++ == 0) {
                    VariantHunts.behind(level, player, first);
                } else {
                    // Nowhere to stand but on the very same block.
                    first.teleportTo(player.getX(), player.getY(), player.getZ());
                }
            } else {
                dismiss(trouble);
                arrive(level, player, trouble);
            }
        }
        if (trouble.age % 5 == 0) {
            TvaFeedback.actionBar(player, TvaMessages.plain(heist ? "heist.run" : "nexus.run", String.valueOf(left / 20))
                    .withStyle(ChatFormatting.RED));
        }
    }

    /** Three of them step out of a door, a little way off. */
    private static void arrive(ServerLevel level, ServerPlayer player, Trouble trouble) {
        double angle = RANDOM.nextDouble() * Math.PI * 2.0;
        BlockPos at = player.blockPosition();
        for (int i = 0; i < 12; i++) {
            double turn = angle + i * 0.9;
            BlockPos wanted = BlockPos.containing(player.getX() + Math.cos(turn) * 11.0, player.getY(),
                    player.getZ() + Math.sin(turn) * 11.0);
            if (!level.hasChunkAt(wanted)) {
                continue;
            }
            at = TimeTravel.floorSpot(level, wanted);
            if (at.distSqr(player.blockPosition()) > 36.0 && Math.abs(at.getY() - player.getY()) < 8.0) {
                break;
            }
        }
        Vec3 door = Vec3.atBottomCenterOf(at);
        double dx = player.getX() - door.x;
        double dz = player.getZ() - door.z;
        double far = Math.max(0.1, Math.sqrt(dx * dx + dz * dz));
        ArrivalPortal.open(level, door, (float) Math.toDegrees(Math.atan2(dx, dz)), TvaPortalStyle.FACTORY, false);
        for (int i = -1; i <= 1; i++) {
            BlockPos spot = TimeTravel.nearestSafe(level, BlockPos.containing(door.x + dx / far * 1.5 - dz / far * i,
                    door.y, door.z + dz / far * 1.5 + dx / far * i));
            trouble.squad.add(TvaStaff.officer(level, Vec3.atBottomCenterOf(spot), i + 1));
        }
        level.playSound(null, at, SoundEvents.PORTAL_TRAVEL, SoundSource.HOSTILE, 0.5F, 1.2F);
    }

    // ------------------------------------------------------------------
    // The trial
    // ------------------------------------------------------------------

    private static void arrest(ServerPlayer player, Trouble trouble) {
        ServerLevel tva = player.level().getServer().getLevel(TemPadMenu.TVA);
        dismiss(trouble);
        if (tva == null) {
            calm(player, 0);
            return;
        }
        TemporalTravelFX.cancel(player);
        player.stopRiding();
        TheVoid.markPlace(player, KEY_FROM);
        put(player, KEY_STATE, ARRESTED);
        trouble.trial = -1;
        toDock(player, tva);
        TvaFeedback.chat(player, TvaMessages.tell("nexus.arrested").withStyle(ChatFormatting.RED));
        TimeTravel.log(player, "Arrested by the TVA");
        Career.grant(player, "arrested");
    }

    private static void toDock(ServerPlayer player, ServerLevel tva) {
        // The judge sits to the north.
        player.setYRot(180.0F);
        TimeTravel.travel(player, tva, TimeTravel.nearestSafe(tva,
                BlockPos.containing(TvaStaff.DOCK_X, TvaBuilding.FLOOR + 1, TvaStaff.DOCK_Z)));
        player.resetFallDistance();
    }

    static boolean inCustody(ServerPlayer player) {
        return state(player) == ARRESTED;
    }

    /** Ticks between two lines in court. */
    private static final int LINE = 60;
    private static final int ASK = LINE * 4;

    private static void court(ServerPlayer player, Trouble trouble) {
        ServerLevel tva = player.level().getServer().getLevel(TemPadMenu.TVA);
        if (tva == null || !TvaConfig.tvaStaff) {
            calm(player, 0);
            return;
        }
        if (player.level() != tva || Math.abs(player.getX() - TvaStaff.DOCK_X) > 4.5
                || Math.abs(player.getZ() - TvaStaff.DOCK_Z) > 4.5) {
            // Nobody walks out on the judge.
            if (trouble.age % 10 == 0) {
                toDock(player, tva);
                TvaFeedback.actionBar(player, TvaMessages.tell("nexus.stay").withStyle(ChatFormatting.RED));
            }
            return;
        }
        Component judge = TvaMessages.plain("staff.name.judge");
        trouble.trial++;
        if (trouble.trial == LINE / 2) {
            TvaStaff.say(player, judge, "nexus.court.open", player.getName());
            tva.playSound(null, player.blockPosition(), SoundEvents.ANVIL_LAND, SoundSource.NEUTRAL, 0.5F, 1.6F);
        } else if (trouble.trial == LINE + LINE / 2) {
            TvaStaff.say(player, judge, "nexus.court.charge");
        } else if (trouble.trial == LINE * 2 + LINE / 2) {
            TvaStaff.say(player, judge, "nexus.court.excuse." + RANDOM.nextInt(3));
        } else if (trouble.trial == LINE * 3 + LINE / 2) {
            TvaStaff.say(player, judge, "nexus.court.ask");
        } else if (trouble.trial == ASK) {
            VariantHunts.send(player, 2, FINE, odds(player));
        } else if (trouble.trial > ASK && trouble.trial % 100 == 0) {
            TvaFeedback.actionBar(player, TvaMessages.plain("court.waiting").withStyle(ChatFormatting.GOLD));
        }
    }

    /** Clicking the judge brings the page back. */
    static boolean askAgain(ServerPlayer player) {
        Trouble trouble = TROUBLES.get(player.getUUID());
        if (!inCustody(player) || trouble == null || trouble.trial < ASK) {
            return false;
        }
        VariantHunts.send(player, 2, FINE, odds(player));
        return true;
    }

    /** The chance of talking yourself out of it, in percent. A good name helps. */
    static int odds(ServerPlayer player) {
        return 40 + 10 * VariantHunts.rankOf(player);
    }

    static void plead(ServerPlayer player, int choice) {
        Trouble trouble = TROUBLES.get(player.getUUID());
        if (!inCustody(player) || trouble == null || trouble.trial < ASK || choice < PAY || choice > ARGUE) {
            return;
        }
        if (choice == PAY && !VariantHunts.charge(player, FINE)) {
            return;
        }
        Component judge = TvaMessages.plain("staff.name.judge");
        boolean won = choice == ARGUE && RANDOM.nextInt(100) < odds(player);
        player.level().playSound(null, player.blockPosition(), SoundEvents.ANVIL_LAND, SoundSource.NEUTRAL, 0.6F, 1.8F);
        TvaStaff.say(player, judge, "nexus.court.verdict." + (choice == PAY ? "paid" : choice == ADMIT ? "admit"
                : won ? "won" : "lost"));
        calm(player, 0);
        if (choice == ADMIT) {
            player.giveExperienceLevels(-(player.experienceLevel + 1) / 2);
            Pruning.sendHome(player);
        } else if (choice == PAY || won) {
            TheVoid.returnTo(player, KEY_FROM);
        } else if (!TheVoid.send(player)) {
            Pruning.sendHome(player);
        }
        TVATech.LOG.debug("TVA: {} left court, choice {}", player.getUUID(), choice);
    }
}
