package com.tvatech.system;

import com.tvatech.ModContent;
import com.tvatech.TVATech;
import com.tvatech.TvaConfig;
import com.tvatech.TvaMessages;
import com.tvatech.entity.AliothEntity;
import com.tvatech.entity.TvaPortalEntity;
import com.tvatech.util.TvaData;
import com.tvatech.util.TvaFeedback;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.level.Level;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

/**
 * The Void: where pruned things really go.
 *
 * <p>A pruned player lands in it with everything they carry. There is a way out
 * some distance off, wrecks with loot in between, and Alioth, which starts out
 * slow and far behind and gets faster. Reach the door and you are back where
 * you were pruned; get eaten and you wake up at home without your levels.</p>
 */
public final class TheVoid {

    private TheVoid() {}

    public static final ResourceKey<Level> VOID = ResourceKey.create(Registries.DIMENSION,
            Identifier.fromNamespaceAndPath(TVATech.MODID, "the_void"));

    /** Set while a player has a way out waiting for them. */
    private static final String KEY_IN = "tva_void";
    private static final String KEY_EXIT_X = "tva_void_x";
    private static final String KEY_EXIT_Z = "tva_void_z";
    /** Where they were pruned. */
    private static final String KEY_FROM = "tva_void_from";
    private static final String KEY_FROM_X = "tva_void_from_x";
    private static final String KEY_FROM_Y = "tva_void_from_y";
    private static final String KEY_FROM_Z = "tva_void_from_z";

    private static final int EXIT_DISTANCE = 150;
    /** Alioth's starting distance, and how long it leaves a newcomer alone. */
    private static final int HEAD_START = 78;
    private static final int GRACE = 8 * 20;
    /** Blocks per tick. Walking is 0.216 and sprinting 0.28. */
    private static final double SLOW = 0.15;
    private static final double FAST = 0.255;
    private static final int ANGRY_AFTER = 110 * 20;
    private static final double BITE = 4.0;

    private static final Random RANDOM = new Random();

    /** Mobs pruned lately; some of them turn up in here. */
    private static final ArrayDeque<EntityType<?>> PRUNED = new ArrayDeque<>();

    /** One player's stay. Rebuilt from the saved keys after a restart. */
    private static final class Stay {
        int age;
        boolean exitBuilt;
        TvaPortalEntity door;
        AliothEntity alioth;
    }

    private static final Map<UUID, Stay> STAYS = new HashMap<>();

    // ------------------------------------------------------------------
    // Coming and going
    // ------------------------------------------------------------------

    public static boolean isIn(Entity entity) {
        return VOID.equals(entity.level().dimension());
    }

    /** Remembers a pruned mob, so it can be met again. */
    static void remember(Entity mob) {
        if (mob instanceof Mob living && living.getMaxHealth() <= 60.0F) {
            PRUNED.addLast(mob.getType());
            while (PRUNED.size() > 12) {
                PRUNED.removeFirst();
            }
        }
    }

    /** Drops a player into the Void. False when it is switched off or they cannot go. */
    public static boolean send(ServerPlayer player) {
        ServerLevel from = (ServerLevel) player.level();
        ServerLevel level = from.getServer().getLevel(VOID);
        if (level == null || !TvaConfig.voidEnabled || isIn(player) || player.isSpectator()) {
            return false;
        }
        TemporalTravelFX.cancel(player);
        player.stopRiding();
        BlockPos was = player.blockPosition();
        TvaData.setEntityInt(player, KEY_FROM, from.dimension().identifier().toString().hashCode());
        TvaData.setEntityInt(player, KEY_FROM_X, was.getX());
        TvaData.setEntityInt(player, KEY_FROM_Y, was.getY());
        TvaData.setEntityInt(player, KEY_FROM_Z, was.getZ());

        // People who are in there at the same time share a way out.
        BlockPos exit = null;
        for (ServerPlayer other : level.players()) {
            if (TvaData.entityInt(other, KEY_IN, 0) != 0) {
                exit = exitOf(other);
                break;
            }
        }
        if (exit == null) {
            double angle = RANDOM.nextDouble() * Math.PI * 2.0;
            double far = 1500.0 + RANDOM.nextDouble() * 20000.0;
            exit = ground((int) (Math.cos(angle) * far), (int) (Math.sin(angle) * far));
        }
        double angle = RANDOM.nextDouble() * Math.PI * 2.0;
        BlockPos landing = ground(exit.getX() + (int) (Math.cos(angle) * EXIT_DISTANCE),
                exit.getZ() + (int) (Math.sin(angle) * EXIT_DISTANCE));
        VoidLand.shapeAround(level, landing, 3, 49);
        VoidLand.clear(level, landing, 8);
        begin(player, exit);

        TimeTravel.travel(player, level, landing);
        player.resetFallDistance();
        player.clearFire();
        TvaFeedback.chat(player, TvaMessages.tell("void.welcome").withStyle(ChatFormatting.LIGHT_PURPLE));
        TimeTravel.log(player, "Pruned into the Void");
        meet(level, landing, exit);
        return true;
    }

    /** Ticks in which a second click counts as "yes, really". */
    private static final int DARE_TICKS = 60;
    private static final Map<UUID, Long> DARED = new HashMap<>();

    /** Looking at your own feet with the Time Stick: one click asks, a second one prunes yourself. */
    static boolean dare(ServerPlayer player) {
        if (player.getXRot() < 75.0F || !TvaConfig.voidEnabled || !TvaConfig.allowPruning || isIn(player)) {
            return false;
        }
        long now = player.level().getGameTime();
        Long asked = DARED.remove(player.getUUID());
        if (asked != null && now >= asked && now - asked <= DARE_TICKS) {
            Pruning.prune(player, player);
        } else {
            DARED.put(player.getUUID(), now);
            TvaFeedback.actionBar(player, TvaMessages.tell("void.dare").withStyle(ChatFormatting.LIGHT_PURPLE));
        }
        return true;
    }

    private static void begin(ServerPlayer player, BlockPos exit) {
        TvaData.setEntityInt(player, KEY_IN, 1);
        TvaData.setEntityInt(player, KEY_EXIT_X, exit.getX());
        TvaData.setEntityInt(player, KEY_EXIT_Z, exit.getZ());
        STAYS.put(player.getUUID(), new Stay());
    }

    private static BlockPos ground(int x, int z) {
        return new BlockPos(x, VoidLand.surface(x, z), z);
    }

    static BlockPos exitOf(ServerPlayer player) {
        return ground(TvaData.entityInt(player, KEY_EXIT_X, 0), TvaData.entityInt(player, KEY_EXIT_Z, 0));
    }

    /** A few old acquaintances along the way. */
    private static void meet(ServerLevel level, BlockPos landing, BlockPos exit) {
        List<EntityType<?>> cast = new ArrayList<>(PRUNED);
        for (int i = 0; i < 5; i++) {
            EntityType<?> type = cast.isEmpty()
                    ? List.of(net.minecraft.world.entity.EntityTypes.ZOMBIE, net.minecraft.world.entity.EntityTypes.SKELETON, net.minecraft.world.entity.EntityTypes.SPIDER).get(i % 3)
                    : cast.get(RANDOM.nextInt(cast.size()));
            double t = 0.22 + i * 0.05;
            BlockPos at = ground(landing.getX() + (int) ((exit.getX() - landing.getX()) * t) + RANDOM.nextInt(25) - 12,
                    landing.getZ() + (int) ((exit.getZ() - landing.getZ()) * t) + RANDOM.nextInt(25) - 12);
            level.getChunk(at);
            VoidLand.shapeAround(level, at, 0, 1);
            try {
                type.spawn(level, at.above(), EntitySpawnReason.EVENT);
            } catch (RuntimeException e) {
                TVATech.LOG.warn("TVA: {} did not want to live in the Void: {}", type, e.toString());
            }
        }
    }

    private static void leave(ServerPlayer player) {
        for (String key : new String[]{KEY_IN, KEY_EXIT_X, KEY_EXIT_Z, KEY_FROM, KEY_FROM_X, KEY_FROM_Y, KEY_FROM_Z}) {
            TvaData.removeEntity(player, key);
        }
        clear(player.getUUID());
    }

    /** Takes the props of somebody's stay away; what is saved with the player stays. */
    public static void clear(UUID who) {
        Stay stay = STAYS.remove(who);
        if (stay != null) {
            if (stay.door != null) {
                stay.door.discard();
            }
            if (stay.alioth != null) {
                stay.alioth.discard();
            }
        }
    }

    /** Through the door, back to where they were pruned. */
    private static void escape(ServerPlayer player) {
        ServerLevel level = (ServerLevel) player.level();
        int from = TvaData.entityInt(player, KEY_FROM, 0);
        BlockPos was = new BlockPos(TvaData.entityInt(player, KEY_FROM_X, 0),
                TvaData.entityInt(player, KEY_FROM_Y, 0), TvaData.entityInt(player, KEY_FROM_Z, 0));
        leave(player);
        ServerLevel home = null;
        for (ServerLevel candidate : level.getServer().getAllLevels()) {
            if (candidate.dimension().identifier().toString().hashCode() == from) {
                home = candidate;
            }
        }
        if (home == null || home == level) {
            Pruning.sendHome(player);
        } else {
            home.getChunk(was);
            TimeTravel.travel(player, home, TimeTravel.nearestSafe(home, was));
        }
        player.resetFallDistance();
        TvaFeedback.chat(player, TvaMessages.tell("void.escaped").withStyle(ChatFormatting.GOLD));
        TimeTravel.log(player, "Walked out of the Void");
    }

    /** Swallowed: home again with everything in their pockets, but no levels and barely alive. */
    private static void eat(ServerPlayer player) {
        ServerLevel level = (ServerLevel) player.level();
        level.playSound(null, player.blockPosition(), SoundEvents.WARDEN_ROAR, SoundSource.HOSTILE, 2.0F, 0.6F);
        leave(player);
        player.setExperienceLevels(0);
        player.setExperiencePoints(0);
        player.setHealth(Math.min(player.getHealth(), 4.0F));
        Pruning.sendHome(player);
        TvaFeedback.chat(player, TvaMessages.tell("void.eaten").withStyle(ChatFormatting.LIGHT_PURPLE));
        TimeTravel.log(player, "Eaten by Alioth");
    }

    // ------------------------------------------------------------------
    // Every tick
    // ------------------------------------------------------------------

    public static void tick(MinecraftServer server) {
        ServerLevel level = server.getLevel(VOID);
        if (level == null) {
            return;
        }
        for (ServerPlayer player : new ArrayList<>(server.getPlayerList().getPlayers())) {
            if (isIn(player)) {
                if (player.isAlive() && !player.isChangingDimension()) {
                    stay(level, player);
                }
            } else if (STAYS.containsKey(player.getUUID()) || TvaData.entityInt(player, KEY_IN, 0) != 0) {
                // Died, or was moved out by a command.
                leave(player);
            }
        }
    }

    private static void stay(ServerLevel level, ServerPlayer player) {
        VoidLand.shapeAround(level, player.blockPosition(), 7, 2);
        if (player.isSpectator()) {
            return;
        }
        if (TvaData.entityInt(player, KEY_IN, 0) == 0) {
            // Got here some other way: they still deserve a way out.
            double angle = RANDOM.nextDouble() * Math.PI * 2.0;
            begin(player, ground(player.getBlockX() + (int) (Math.cos(angle) * EXIT_DISTANCE),
                    player.getBlockZ() + (int) (Math.sin(angle) * EXIT_DISTANCE)));
        }
        Stay stay = STAYS.computeIfAbsent(player.getUUID(), k -> new Stay());
        stay.age++;
        BlockPos exit = exitOf(player);
        double dx = exit.getX() + 0.5 - player.getX();
        double dz = exit.getZ() + 0.5 - player.getZ();
        double distance = Math.sqrt(dx * dx + dz * dz);

        if (distance < 96.0) {
            showDoor(level, player, stay, exit);
        }
        if (distance < 1.6 && Math.abs(player.getY() - exit.getY()) < 3.0) {
            escape(player);
            return;
        }
        if (hunt(level, player, stay, exit)) {
            eat(player);
            return;
        }
        if (stay.age % 5 == 0) {
            TvaFeedback.actionBar(player, compass(player, dx, dz, (int) distance, stay.alioth));
        }
    }

    private static void showDoor(ServerLevel level, ServerPlayer player, Stay stay, BlockPos exit) {
        if (!stay.exitBuilt) {
            stay.exitBuilt = true;
            VoidLand.shapeAround(level, exit, 1, 9);
            VoidLand.exit(level, exit);
        }
        if (stay.door == null || stay.door.isRemoved()) {
            TvaPortalStyle.Look look = TvaPortalStyle.FACTORY;
            stay.door = new TvaPortalEntity(ModContent.TVA_PORTAL.get(), level);
            stay.door.setPos(exit.getX() + 0.5, exit.getY(), exit.getZ() + 0.5);
            stay.door.configure(look.color(), look.openAnim(), look.closeAnim(), look.openTicks(), look.closeTicks(),
                    2.6F, 4.2F);
            level.addFreshEntity(stay.door);
        } else if (stay.door.tickCount > stay.door.openTicks()) {
            stay.door.setPhase(TvaPortalEntity.PHASE_OPEN);
        }
        if (stay.age % 10 == 0) {
            // Something to steer by: sparks rising high above the doorway.
            level.sendParticles(player, ParticleTypes.END_ROD, true, true, exit.getX() + 0.5, exit.getY() + 14.0, exit.getZ() + 0.5,
                    10, 0.15, 7.0, 0.15, 0.0);
        }
    }

    /** Moves this player's Alioth; true when it has them. */
    private static boolean hunt(ServerLevel level, ServerPlayer player, Stay stay, BlockPos exit) {
        if (player.isCreative()) {
            if (stay.alioth == null || stay.alioth.isRemoved()) {
                return false;
            }
        } else if (stay.age < GRACE) {
            return false;
        }
        if (stay.alioth == null || stay.alioth.isRemoved()) {
            // Behind them, seen from the door.
            double ax = player.getX() - exit.getX();
            double az = player.getZ() - exit.getZ();
            double away = Math.max(1.0, Math.sqrt(ax * ax + az * az));
            double x = player.getX() + ax / away * HEAD_START;
            double z = player.getZ() + az / away * HEAD_START;
            stay.alioth = new AliothEntity(ModContent.ALIOTH.get(), level);
            stay.alioth.setPos(x, VoidLand.surface((int) x, (int) z), z);
            level.addFreshEntity(stay.alioth);
            TvaFeedback.chat(player, TvaMessages.tell("void.alioth").withStyle(ChatFormatting.DARK_PURPLE));
            level.playSound(null, player.blockPosition(), SoundEvents.ENDER_DRAGON_GROWL, SoundSource.HOSTILE, 1.5F, 0.5F);
            return false;
        }
        AliothEntity alioth = stay.alioth;
        double dx = player.getX() - alioth.getX();
        double dz = player.getZ() - alioth.getZ();
        double distance = Math.sqrt(dx * dx + dz * dz);
        double anger = Math.min(1.0, stay.age / (double) ANGRY_AFTER);
        double step = Math.min(distance, SLOW + (FAST - SLOW) * anger);
        if (distance > 0.1) {
            double x = alioth.getX() + dx / distance * step;
            double z = alioth.getZ() + dz / distance * step;
            double floor = VoidLand.surface((int) Math.floor(x), (int) Math.floor(z));
            alioth.setPos(x, alioth.getY() + (floor - alioth.getY()) * 0.08, z);
            alioth.setYRot((float) Math.toDegrees(Math.atan2(-dx, dz)));
        }
        alioth.setHunger((int) Math.max(0, Math.min(100, 100 - (distance - BITE) * 4)));
        if (distance < 45 && stay.age % (distance < 15 ? 12 : 26) == 0) {
            level.playSound(null, alioth.blockPosition(), SoundEvents.WARDEN_HEARTBEAT, SoundSource.HOSTILE, 3.0F, 0.6F);
        }
        if (stay.age % 220 == 0) {
            level.playSound(null, alioth.blockPosition(), SoundEvents.ENDER_DRAGON_GROWL, SoundSource.HOSTILE, 4.0F, 0.45F);
        }
        // Whatever else lives here gets out of the way or gets eaten.
        if (stay.age % 10 == 0) {
            for (Mob mob : level.getEntitiesOfClass(Mob.class, alioth.getBoundingBox())) {
                if (!mob.hasCustomName()) {
                    mob.discard();
                }
            }
        }
        return !player.isCreative() && distance < BITE && player.getY() < alioth.getY() + 14.0;
    }

    private static final String[] ARROWS = {"\u2191", "\u2197", "\u2192", "\u2198", "\u2193", "\u2199", "\u2190", "\u2196"};

    /** An arrow relative to where they are looking. */
    static String arrow(float yaw, double dx, double dz) {
        double turn = Math.toDegrees(Math.atan2(-dx, dz)) - yaw;
        return ARROWS[Math.floorMod((int) Math.round(turn / 45.0), 8)];
    }

    private static Component compass(ServerPlayer player, double dx, double dz, int distance, AliothEntity alioth) {
        MutableComponent line = TvaMessages.plain("void.exit", arrow(player.getYRot(), dx, dz), String.valueOf(distance))
                .withStyle(ChatFormatting.GOLD);
        if (alioth != null && !alioth.isRemoved()) {
            double ax = alioth.getX() - player.getX();
            double az = alioth.getZ() - player.getZ();
            line.append(Component.literal("   ")).append(TvaMessages.plain("void.hunter",
                    arrow(player.getYRot(), ax, az), String.valueOf((int) Math.sqrt(ax * ax + az * az)))
                    .withStyle(ChatFormatting.LIGHT_PURPLE));
        }
        return line;
    }

    /** Gadgets have no signal in here. Tells the player so. */
    public static boolean blocks(ServerPlayer player) {
        if (!isIn(player)) {
            return false;
        }
        TvaFeedback.actionBar(player, TvaMessages.tell("void.no_signal"));
        return true;
    }
}
