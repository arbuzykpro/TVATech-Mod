package com.tvatech.system;

import com.tvatech.ModContent;
import com.tvatech.TvaConfig;
import com.tvatech.TvaMessages;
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
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;

/**
 * What comes after the ending. Beat He Who Remains, and his variants want a
 * word: three visits, three of them each time. Take his place instead, and
 * his desk lets you run the timeline.
 */
public final class Council {

    private Council() {}

    /** Seconds until the next visit. */
    private static final String KEY_NEXT = "tva_kang_next";
    /** Visits survived. */
    private static final String KEY_WAVE = "tva_kang_wave";
    public static final int WAVES = 3;
    private static final int FIRST = 12 * 60;
    private static final int PAUSE = 25 * 60;
    private static final int STAY = 90 * 20;
    private static final float HEALTH = 36.0F;
    private static final int PAY = 5;

    // The desk.
    public static final int SEND = 0;
    public static final int PRUNE = 1;
    public static final int GROW = 2;
    private static final int DESK_REST = 5 * 60 * 20;

    private static final Random RANDOM = new Random();

    private static final class Visit {
        final List<TvaPerson> kangs = new ArrayList<>();
        int left = STAY;
        int lost;
    }

    private static final Map<UUID, Visit> VISITS = new HashMap<>();
    private static final Map<UUID, Long> ORDERS = new HashMap<>();
    private static final Map<UUID, Boolean> SNEAKING = new HashMap<>();

    static void copy(ServerPlayer from, ServerPlayer to) {
        TvaData.setEntityInt(to, KEY_NEXT, TvaData.entityInt(from, KEY_NEXT, FIRST));
        TvaData.setEntityInt(to, KEY_WAVE, TvaData.entityInt(from, KEY_WAVE, 0));
    }

    static void clear(UUID who) {
        Visit visit = VISITS.remove(who);
        if (visit != null) {
            visit.kangs.forEach(TvaPerson::discard);
        }
        SNEAKING.remove(who);
    }

    static boolean has(TvaPerson person) {
        for (Visit visit : VISITS.values()) {
            if (visit.kangs.contains(person)) {
                return true;
            }
        }
        return false;
    }

    /** One of them is down. @return false when it was not one of ours */
    static boolean beaten(TvaPerson person) {
        for (Visit visit : VISITS.values()) {
            if (visit.kangs.remove(person)) {
                ServerLevel level = (ServerLevel) person.level();
                level.sendParticles(ParticleTypes.REVERSE_PORTAL, person.getX(), person.getY() + 1.0, person.getZ(),
                        90, 0.3, 0.8, 0.3, 0.12);
                level.playSound(null, person.blockPosition(), SoundEvents.ILLUSIONER_MIRROR_MOVE, SoundSource.HOSTILE, 1.0F, 0.6F);
                person.discard();
                return true;
            }
        }
        return false;
    }

    static void tick(MinecraftServer server) {
        for (ServerPlayer player : new ArrayList<>(server.getPlayerList().getPlayers())) {
            int ending = Citadel.ending(player);
            if (ending == Citadel.THRONE) {
                desk(player);
            } else if (ending == Citadel.FREE && player.isAlive() && !player.isChangingDimension()) {
                Visit visit = VISITS.get(player.getUUID());
                if (visit != null) {
                    fight(player, visit);
                } else if (player.tickCount % 20 == 0) {
                    wait(player);
                }
            }
        }
    }

    private static void wait(ServerPlayer player) {
        if (!TvaConfig.nexusEvents || GodLoki.is(player) || TvaData.entityInt(player, KEY_WAVE, 0) >= WAVES) {
            return;
        }
        int next = TvaData.entityInt(player, KEY_NEXT, FIRST);
        if (next > 0) {
            TvaData.setEntityInt(player, KEY_NEXT, next - 1);
            return;
        }
        if (player.level() == player.level().getServer().overworld() && player.onGround() && !player.isCreative()
                && !player.isSpectator() && NexusEvents.state(player) == NexusEvents.CALM
                && !TemporalTravelFX.isTravelling(player) && player.getHealth() > 10.0F) {
            Visit visit = new Visit();
            VISITS.put(player.getUUID(), visit);
            TvaFeedback.chat(player, TvaMessages.tell("council.come").withStyle(ChatFormatting.LIGHT_PURPLE));
            arrive(player, visit, 3);
            TimeTravel.log(player, "The Council of Kangs came to visit");
        }
    }

    private static void arrive(ServerPlayer player, Visit visit, int count) {
        ServerLevel level = (ServerLevel) player.level();
        double turn = RANDOM.nextDouble() * Math.PI * 2.0;
        BlockPos at = TimeTravel.floorSpot(level, BlockPos.containing(player.getX() + Math.cos(turn) * 9.0,
                player.getY(), player.getZ() + Math.sin(turn) * 9.0));
        Vec3 door = Vec3.atBottomCenterOf(at);
        ArrivalPortal.open(level, door, (float) Math.toDegrees(Math.atan2(player.getX() - door.x, player.getZ() - door.z)),
                TvaPortalStyle.FACTORY, false);
        level.playSound(null, at, SoundEvents.PORTAL_TRAVEL, SoundSource.HOSTILE, 0.5F, 0.7F);
        for (int i = 0; i < count; i++) {
            BlockPos spot = TimeTravel.nearestSafe(level, at.offset(i - 1, 0, i % 2));
            TvaPerson kang = new TvaPerson(ModContent.PERSON.get(), level);
            kang.become(TvaPerson.REMAINS, i, "");
            kang.setPos(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5);
            kang.setCustomName(TvaMessages.plain("council.name." + i));
            kang.getAttribute(Attributes.MAX_HEALTH).setBaseValue(HEALTH);
            kang.setHealth(HEALTH);
            level.addFreshEntity(kang);
            visit.kangs.add(kang);
        }
    }

    private static void fight(ServerPlayer player, Visit visit) {
        ServerLevel level = (ServerLevel) player.level();
        int before = visit.kangs.size();
        if (before == 0) {
            int wave = TvaData.entityInt(player, KEY_WAVE, 0) + 1;
            TvaData.setEntityInt(player, KEY_WAVE, wave);
            TvaData.setEntityInt(player, KEY_NEXT, PAUSE);
            VISITS.remove(player.getUUID());
            VariantHunts.pay(player, PAY);
            player.giveExperiencePoints(150);
            TvaFeedback.chat(player, TvaMessages.tell(wave >= WAVES ? "council.over" : "council.won", String.valueOf(PAY))
                    .withStyle(ChatFormatting.GOLD));
            if (wave >= WAVES) {
                Career.grant(player, "council");
            }
            return;
        }
        if (--visit.left <= 0 || player.isCreative() || player.isSpectator() || TheVoid.isIn(player)) {
            clear(player.getUUID());
            TvaData.setEntityInt(player, KEY_NEXT, PAUSE / 2);
            TvaFeedback.chat(player, TvaMessages.tell("council.left").withStyle(ChatFormatting.LIGHT_PURPLE));
            return;
        }
        boolean close = false;
        for (TvaPerson kang : new ArrayList<>(visit.kangs)) {
            if (kang.level() != level || kang.isRemoved()) {
                continue;
            }
            double far = kang.distanceToSqr(player);
            close |= far < 24.0 * 24.0;
            kang.getLookControl().setLookAt(player, 30.0F, 30.0F);
            if (kang.tickCount % 8 == 0 || kang.getNavigation().isDone()) {
                kang.getNavigation().moveTo(player, 1.15);
            }
            if (far < 5.0 && (kang.tickCount + kang.getId() * 7) % 24 == 0) {
                kang.swing(InteractionHand.MAIN_HAND,
                        net.minecraft.world.item.component.SwingAnimation.DEFAULT);
                player.hurtServer((ServerLevel) player.level(), player.damageSources().mobAttack(kang), 4.0F);
                if (!player.isAlive()) {
                    clear(player.getUUID());
                    return;
                }
            } else if (far > 7.0 * 7.0 && (kang.tickCount + kang.getId() * 13) % 90 == 0 && far < 24.0 * 24.0) {
                // No tree or wall keeps them out for long.
                VariantHunts.behind(level, player, kang);
            }
        }
        visit.lost = close ? 0 : visit.lost + 1;
        if (visit.lost > 60 && !TemporalTravelFX.isTravelling(player)) {
            visit.lost = 0;
            visit.kangs.forEach(TvaPerson::discard);
            visit.kangs.clear();
            arrive(player, visit, before);
        }
        if (visit.left % 5 == 0) {
            TvaFeedback.actionBar(player, TvaMessages.plain("council.fight", String.valueOf(before))
                    .withStyle(ChatFormatting.LIGHT_PURPLE));
        }
    }

    // ------------------------------------------------------------------
    // The desk at the end of time
    // ------------------------------------------------------------------

    private static boolean atDesk(ServerPlayer player) {
        return Citadel.at(player) && Math.abs(player.getX() - 0.5) < 5.0
                && Math.abs(player.getZ() - CitadelLand.DESK_Z - 0.5) < 5.0;
    }

    private static void desk(ServerPlayer player) {
        boolean down = player.isShiftKeyDown();
        boolean was = Boolean.TRUE.equals(SNEAKING.put(player.getUUID(), down));
        if (!atDesk(player)) {
            return;
        }
        if (down && !was) {
            VariantHunts.send(player, 5);
        } else if (player.tickCount % 60 == 0) {
            TvaFeedback.actionBar(player, TvaMessages.plain("desk.hint").withStyle(ChatFormatting.LIGHT_PURPLE));
        }
    }

    static void order(ServerPlayer player, int what) {
        if (Citadel.ending(player) != Citadel.THRONE || !atDesk(player)) {
            return;
        }
        MinecraftServer server = player.level().getServer();
        long now = server.overworld().getGameTime();
        Long rest = ORDERS.get(player.getUUID());
        if (rest != null && now < rest && now > rest - DESK_REST) {
            TvaFeedback.chat(player, TvaMessages.tell("desk.rest", String.valueOf((rest - now) / 1200 + 1))
                    .withStyle(ChatFormatting.GRAY));
            return;
        }
        List<ServerPlayer> others = new ArrayList<>(server.getPlayerList().getPlayers());
        others.remove(player);
        if (what == SEND) {
            others.removeIf(other -> !NexusEvents.canChase(other));
            if (others.isEmpty()) {
                TvaFeedback.chat(player, TvaMessages.tell("desk.nobody").withStyle(ChatFormatting.GRAY));
                return;
            }
            ServerPlayer target = others.get(RANDOM.nextInt(others.size()));
            NexusEvents.chase(target);
            TvaFeedback.chat(player, TvaMessages.tell("desk.sent", target.getName()).withStyle(ChatFormatting.GOLD));
        } else if (what == PRUNE) {
            LoomRoom.stopGrowing();
            int count = 0;
            for (ServerPlayer other : server.getPlayerList().getPlayers()) {
                count += NexusEvents.soothe(other) ? 1 : 0;
            }
            TvaFeedback.chat(player, TvaMessages.tell("desk.pruned", String.valueOf(count)).withStyle(ChatFormatting.GOLD));
        } else if (what == GROW) {
            LoomRoom.grow();
            for (ServerPlayer other : server.getPlayerList().getPlayers()) {
                TvaFeedback.chat(other, TvaMessages.tell("desk.grown").withStyle(ChatFormatting.LIGHT_PURPLE));
            }
        } else {
            return;
        }
        ORDERS.put(player.getUUID(), now + DESK_REST);
        player.level().playSound(null, player.blockPosition(), SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 0.4F, 1.7F);
    }
}
