package com.tvatech.system;

import com.tvatech.ModContent;
import com.tvatech.TvaConfig;
import com.tvatech.entity.NoodleEntity;
import com.tvatech.util.TvaData;
import com.tvatech.util.TvaFeedback;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

/**
 * Spaghettification: what time radiation does to a traveller who is already
 * sick and keeps on jumping.
 *
 * <p>It is an accident, never an ability. A trip made while badly sick may
 * start a 30 second warning; three water bottles call it off. Otherwise the
 * traveller unravels into strands, is pulled through a crack in time, and
 * wakes up at their respawn point with everything they were carrying.</p>
 *
 * <p>While it plays the victim is a spectator watching from a camera entity.
 * That hides the real body from everyone and keeps it out of harm's way. The
 * game mode to give back is stored with the player, so quitting halfway
 * through cannot leave anybody stuck.</p>
 */
public final class Noodle {

    private Noodle() {}

    /** Length of the whole animation. {@code NoodleGeometry} is timed to fit. */
    public static final int DURATION = 80;
    /** Sickness needed before a trip can go this wrong: about six long jumps. */
    public static final int MIN_DOSE = 30;
    /** How long the victim has to find some water. */
    public static final int WARNING_SECONDS = 30;

    /** The stand-in needs a moment to reach the clients before the body goes. */
    private static final int HIDE_AT = 2;
    private static final int CAMERA_AT = 4;

    private static final String KEY_LEFT = "tva_noodle_left";
    private static final String KEY_MODE = "tva_noodle_mode";

    private static final Random RANDOM = new Random();
    private static final Map<UUID, Session> SESSIONS = new HashMap<>();

    private static final class Session {
        final ServerPlayer player;
        final ServerLevel level;
        final NoodleEntity body;
        final NoodleEntity camera;
        final Vec3 crack;
        int age;

        Session(ServerPlayer player, ServerLevel level, NoodleEntity body, NoodleEntity camera, Vec3 crack) {
            this.player = player;
            this.level = level;
            this.body = body;
            this.camera = camera;
            this.crack = crack;
        }

        void discard() {
            body.discard();
            camera.discard();
        }
    }

    // ------------------------------------------------------------------
    // The warning
    // ------------------------------------------------------------------

    /** Chance that one more trip at this level of sickness goes badly wrong. */
    public static double chance(int dose) {
        return dose < MIN_DOSE ? 0.0 : Math.min(0.35, (dose - MIN_DOSE + 6) * 0.01);
    }

    /** Called for every trip made by a player who was already sick. */
    static void onTrip(ServerPlayer player, int dose) {
        if (TvaConfig.noodleEnabled && !isWarned(player) && RANDOM.nextDouble() < chance(dose)) {
            warn(player);
        }
    }

    static void warn(ServerPlayer player) {
        TvaData.setEntityInt(player, KEY_LEFT, WARNING_SECONDS);
        MinutesAI.say(player, "Sug, hold still. You are coming apart at the seams! Drink "
                + TimeGlitch.WATER_CURE + " bottles of water, and I mean right now!");
        player.level().playSound(null, player.blockPosition(), SoundEvents.SCULK_SHRIEKER_SHRIEK,
                SoundSource.PLAYERS, 0.5F, 0.6F);
    }

    public static boolean isWarned(ServerPlayer player) {
        return TvaData.entityInt(player, KEY_LEFT, 0) > 0;
    }

    /** The sickness is gone, and the danger with it. */
    static void calm(ServerPlayer player) {
        if (isWarned(player)) {
            TvaData.removeEntity(player, KEY_LEFT);
            player.removeEffect(MobEffects.CONFUSION);
        }
    }

    private static void countDown(ServerPlayer player) {
        if (!TvaConfig.noodleEnabled) {
            calm(player);
            return;
        }
        int left = TvaData.entityInt(player, KEY_LEFT, 0) - 1;
        if (left <= 0) {
            // A doorway trip in progress gets to finish first.
            if (start(player)) {
                TvaData.removeEntity(player, KEY_LEFT);
            }
            return;
        }
        TvaData.setEntityInt(player, KEY_LEFT, left);
        if (left % 3 == 2) {
            player.addEffect(new MobEffectInstance(MobEffects.CONFUSION, 160, 0, false, false));
        }
        if (left == 10) {
            MinutesAI.say(player, "Ten seconds, sug! Your legs already look a little... al dente.");
        }
        TvaFeedback.actionBar(player, Component.literal("You are unravelling: " + left
                + "s. Drink " + TimeGlitch.WATER_CURE + " water bottles!").withStyle(ChatFormatting.RED));
        player.level().playSound(null, player.blockPosition(), SoundEvents.WARDEN_HEARTBEAT,
                SoundSource.PLAYERS, 0.8F, left <= 10 ? 1.5F : 1.0F);
    }

    // ------------------------------------------------------------------
    // The accident
    // ------------------------------------------------------------------

    public static boolean isNoodling(ServerPlayer player) {
        return SESSIONS.containsKey(player.getUUID());
    }

    /** Unravels the player right now. False when this is not a good moment. */
    public static boolean start(ServerPlayer player) {
        if (!player.isAlive() || player.isSpectator() || isNoodling(player)
                || TemporalTravelFX.isTravelling(player)) {
            return false;
        }
        ServerLevel level = (ServerLevel) player.level();
        player.stopRiding();
        player.closeContainer();

        float yaw = player.getYRot();
        Vec3 feet = player.position();
        double sin = Math.sin(Math.toRadians(yaw));
        double cos = Math.cos(Math.toRadians(yaw));
        Vec3 left = new Vec3(cos, 0.0, sin);
        Vec3 chest = feet.add(0.0, 1.3, 0.0);
        int side = clear(level, player, chest, left, 2.2) >= clear(level, player, chest, left.scale(-1.0), 2.2)
                ? 1 : -1;
        Vec3 crack = feet.add(left.scale(side * 1.75)).add(sin * 0.5, 1.35, -cos * 0.5);

        NoodleEntity body = new NoodleEntity(ModContent.NOODLE.get(), level);
        body.configure(player.getUUID(), side);
        body.setPos(feet.x, feet.y, feet.z);
        body.setYRot(yaw);
        level.addFreshEntity(body);

        Session session = new Session(player, level, body, camera(level, player, chest, feet, left, side), crack);
        level.addFreshEntity(session.camera);
        SESSIONS.put(player.getUUID(), session);
        TvaData.setEntityInt(player, KEY_MODE, player.gameMode.getGameModeForPlayer().getId() + 1);

        level.playSound(null, player.blockPosition(), SoundEvents.PORTAL_TRIGGER,
                SoundSource.PLAYERS, 0.7F, 1.4F);
        return true;
    }

    /** A viewpoint in front of the victim, or wherever around them there is room. */
    private static NoodleEntity camera(ServerLevel level, ServerPlayer player, Vec3 chest, Vec3 feet,
                                       Vec3 left, int side) {
        Vec3 best = null;
        double room = -1.0;
        for (int turn : new int[]{20, -20, 60, -60, 100, -100, 150, -150, 180}) {
            double angle = Math.toRadians(player.getYRot() + turn);
            Vec3 way = new Vec3(-Math.sin(angle), 0.12, Math.cos(angle)).normalize();
            double distance = clear(level, player, chest, way, 3.3);
            if (distance > room + 0.5) {
                room = distance;
                best = chest.add(way.scale(Math.max(0.3, distance - 0.3)));
            }
        }
        Vec3 look = feet.add(left.scale(side * 0.7)).add(0.0, 1.05, 0.0).subtract(best);
        NoodleEntity camera = new NoodleEntity(ModContent.NOODLE.get(), level);
        camera.setPos(best.x, best.y - camera.getEyeHeight(), best.z);
        camera.setYRot((float) Math.toDegrees(Math.atan2(-look.x, look.z)));
        camera.setXRot((float) -Math.toDegrees(Math.atan2(look.y, Math.sqrt(look.x * look.x + look.z * look.z))));
        return camera;
    }

    /** How far one can go that way before hitting a block. */
    private static double clear(ServerLevel level, ServerPlayer player, Vec3 from, Vec3 way, double max) {
        return level.clip(new ClipContext(from, from.add(way.scale(max)), ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, player)).getLocation().distanceTo(from);
    }

    /** Called once per server tick. */
    public static void tick(MinecraftServer server) {
        for (Session session : java.util.List.copyOf(SESSIONS.values())) {
            advance(server, session);
        }
        for (ServerPlayer player : java.util.List.copyOf(server.getPlayerList().getPlayers())) {
            if (!player.isAlive() || isNoodling(player)) {
                continue;
            }
            if (TvaData.entityInt(player, KEY_MODE, 0) > 0) {
                // They left the game halfway through; pick up at the end.
                finish(player);
            } else if (player.tickCount % 20 == 0 && isWarned(player)) {
                countDown(player);
            }
        }
    }

    private static void advance(MinecraftServer server, Session s) {
        UUID id = s.player.getUUID();
        ServerPlayer current = server.getPlayerList().getPlayer(id);
        if (current != s.player || s.level.getServer() != server) {
            // Logged out, or another world was opened. The stored mode sorts it out.
            s.discard();
            SESSIONS.remove(id);
            return;
        }
        if (!s.player.isAlive()) {
            s.discard();
            SESSIONS.remove(id);
            restoreMode(s.player);
            return;
        }
        s.age++;
        if (s.age == HIDE_AT) {
            s.player.setGameMode(GameType.SPECTATOR);
        }
        if (s.age >= CAMERA_AT && s.player.getCamera() != s.camera) {
            // Also puts the view back when the victim sneaks out of it.
            s.player.setCamera(s.camera);
        }
        if (s.age % 3 == 0) {
            s.level.sendParticles(ParticleTypes.ELECTRIC_SPARK, s.crack.x, s.crack.y, s.crack.z,
                    4, 0.15, 0.5, 0.15, 0.05);
        }
        if (s.age % 12 == 6) {
            s.level.playSound(null, s.body.blockPosition(), SoundEvents.HONEY_BLOCK_SLIDE,
                    SoundSource.PLAYERS, 1.0F, 0.6F + s.age * 0.012F);
        }
        if (s.age >= DURATION) {
            s.level.playSound(null, s.body.blockPosition(), SoundEvents.BEACON_DEACTIVATE,
                    SoundSource.PLAYERS, 0.8F, 1.8F);
            s.discard();
            SESSIONS.remove(id);
            finish(s.player);
        }
    }

    private static void finish(ServerPlayer player) {
        player.setCamera(player);
        Pruning.sendHome(player);
        restoreMode(player);
        TimeGlitch.clear(player);
        TimeTravel.log(player, "Spaghettified by time radiation");
        TvaFeedback.chat(player, Component.literal("You got turned into noodles. Time put you back together, mostly.")
                .withStyle(ChatFormatting.GOLD, ChatFormatting.ITALIC));
    }

    private static void restoreMode(ServerPlayer player) {
        int stored = TvaData.entityInt(player, KEY_MODE, 0);
        if (stored > 0) {
            player.setGameMode(GameType.byId(stored - 1));
            TvaData.removeEntity(player, KEY_MODE);
        }
    }
}
