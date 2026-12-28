package com.tvatech.system;

import com.tvatech.ModContent;
import com.tvatech.TvaMessages;
import com.tvatech.entity.TvaPerson;
import com.tvatech.entity.TvaPortalEntity;
import com.tvatech.util.TvaData;
import com.tvatech.util.TvaFeedback;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;

/**
 * The end of time, and the man who lives there.
 *
 * <p>He offers whoever gets this far his place. They can take it, or fight him
 * for everybody's freedom. Either way there is only one ending per person.</p>
 */
public final class Citadel {

    private Citadel() {}

    /** Which ending a player has seen. */
    private static final String KEY_ENDING = "tva_ending";
    public static final int NONE = 0;
    /** Took his place: Alioth obeys, and nobody arrests the boss. */
    public static final int THRONE = 1;
    /** Beat him: an endless battery, and a timeline that branches twice as fast. */
    public static final int FREE = 2;

    // What the guest can click.
    public static final int TAKE = 0;
    public static final int FIGHT = 1;
    public static final int THINK = 2;

    private static final int LINE = 80;
    private static final int LINES = 5;
    private static final int ASK = LINE * LINES;
    private static final float HEALTH = 180.0F;
    private static final Random RANDOM = new Random();

    private static TvaPerson host;
    private static final List<TvaPerson> ECHOES = new ArrayList<>();
    private static TvaPortalEntity door;
    private static int talk;
    private static boolean fighting;
    private static int swing;
    private static int trick;
    /** Ticks until the blast he is gathering goes off, or 0. */
    private static int blast;
    /** Ticks he stays away after giving his place up. */
    private static int away;
    private static long ticked;

    public static int ending(ServerPlayer player) {
        return TvaData.entityInt(player, KEY_ENDING, NONE);
    }

    static void copy(ServerPlayer from, ServerPlayer to) {
        TvaData.setEntityInt(to, KEY_ENDING, ending(from));
    }

    /** Is this up on the rock, and not down in the grass below it? */
    static boolean at(Entity entity) {
        return TheVoid.isIn(entity) && Math.abs(entity.getX()) < 150.0 && Math.abs(entity.getZ()) < 150.0
                && entity.getY() > 70.0;
    }

    static void enter(ServerPlayer player) {
        ServerLevel level = (ServerLevel) player.level();
        CitadelLand.ensureBuilt(level);
        player.setYRot(0.0F);
        TimeTravel.travel(player, level, CitadelLand.LANDING);
        player.resetFallDistance();
        TvaFeedback.chat(player, TvaMessages.tell(ending(player) == THRONE ? "citadel.back" : "citadel.welcome")
                .withStyle(ChatFormatting.LIGHT_PURPLE));
        TimeTravel.log(player, "Reached the Citadel at the End of Time");
        Career.grant(player, "citadel");
    }

    // ------------------------------------------------------------------
    // Every tick
    // ------------------------------------------------------------------

    /** Called for every player up here. The place itself only moves once per tick. */
    static void visit(ServerLevel level, ServerPlayer player) {
        if (player.getY() < CitadelLand.Y - 34 && !player.isSpectator()) {
            TimeTravel.travel(player, level, CitadelLand.LANDING);
            player.resetFallDistance();
            TvaFeedback.actionBar(player, TvaMessages.tell("citadel.fell").withStyle(ChatFormatting.LIGHT_PURPLE));
            return;
        }
        if (level.getGameTime() != ticked) {
            boolean deserted = level.getGameTime() > ticked + 1;
            ticked = level.getGameTime();
            if (deserted && fighting && host != null && !host.isRemoved()) {
                // The last guest left in the middle of the fight: start over.
                sitDown(level);
            }
            run(level);
        }
        if (!player.isSpectator() && Math.abs(player.getX() - 0.5) < 1.6
                && Math.abs(player.getZ() - (CitadelLand.LANDING_Z - 2.5)) < 0.9
                && Math.abs(player.getY() - CitadelLand.Y - 1) < 3.0) {
            TheVoid.escape(player);
        }
    }

    private static void run(ServerLevel level) {
        if (door == null || door.isRemoved() || door.level() != level) {
            TvaPortalStyle.Look look = TvaPortalStyle.FACTORY;
            door = new TvaPortalEntity(ModContent.TVA_PORTAL.get(), level);
            door.setPos(0.5, CitadelLand.Y + 1, CitadelLand.LANDING_Z - 2.5);
            door.configure(look.color(), look.openAnim(), look.closeAnim(), look.openTicks(), look.closeTicks(), 2.6F, 4.2F);
            level.addFreshEntity(door);
        } else if (door.tickCount > door.openTicks()) {
            door.setPhase(TvaPortalEntity.PHASE_OPEN);
        }
        if (host != null && (host.isRemoved() || host.level() != level)) {
            host = null;
            fighting = false;
        }
        ECHOES.removeIf(Entity::isRemoved);
        away = Math.max(0, away - 1);
        List<ServerPlayer> guests = guests(level);
        if (host == null) {
            if (away == 0 && level.players().stream().anyMatch(p -> at(p) && ending(p) == NONE)
                    && level.hasChunkAt(new BlockPos(0, CitadelLand.Y, CitadelLand.DESK_Z))) {
                sitDown(level);
            }
            return;
        }
        if (fighting) {
            if (guests.isEmpty()) {
                // Everybody ran, or was sent home.
                sitDown(level);
            } else {
                fight(level, guests);
            }
        } else if (guests.isEmpty()) {
            talk = 0;
        } else {
            speak(guests);
        }
    }

    /** Everybody in the hall who has not had an ending yet. A blow through the doors does not end a fight. */
    private static List<ServerPlayer> guests(ServerLevel level) {
        List<ServerPlayer> out = new ArrayList<>();
        for (ServerPlayer player : level.players()) {
            if (player.isAlive() && !player.isSpectator() && ending(player) == NONE
                    && (CitadelLand.inHall(player) || fighting && at(player) && player.getZ() > CitadelLand.LANDING_Z + 8)) {
                out.add(player);
            }
        }
        return out;
    }

    private static TvaPerson appear(ServerLevel level, double x, double y, double z, boolean echo) {
        TvaPerson person = new TvaPerson(ModContent.PERSON.get(), level);
        person.become(TvaPerson.REMAINS, 0, "");
        person.setIllusion(echo);
        person.setPos(x, y, z);
        person.setCustomName(TvaMessages.plain("citadel.name"));
        person.getAttribute(Attributes.MAX_HEALTH).setBaseValue(HEALTH);
        person.setHealth(HEALTH);
        level.addFreshEntity(person);
        return person;
    }

    private static void sitDown(ServerLevel level) {
        if (host != null) {
            host.discard();
        }
        dropEchoes();
        host = appear(level, 0.5, CitadelLand.Y + CitadelLand.DAIS + 1.5, CitadelLand.DESK_Z + 2.5, false);
        host.setSitting(true);
        host.setNoGravity(true);
        host.noPhysics = true;
        TvaStaff.turn(host, 180.0F);
        fighting = false;
        talk = 0;
        blast = 0;
    }

    private static void dropEchoes() {
        ECHOES.forEach(TvaPerson::discard);
        ECHOES.clear();
    }

    // ------------------------------------------------------------------
    // The offer
    // ------------------------------------------------------------------

    private static void speak(List<ServerPlayer> guests) {
        host.getLookControl().setLookAt(guests.get(0), 20.0F, 40.0F);
        if (talk < ASK && talk % LINE == 20) {
            for (ServerPlayer guest : guests) {
                TvaStaff.say(guest, host.getName(), "citadel.talk." + talk / LINE, guest.getName());
            }
        }
        talk++;
        if (talk == ASK) {
            guests.forEach(Citadel::ask);
        } else if (talk > ASK && talk % 100 == 0) {
            guests.forEach(guest -> TvaFeedback.actionBar(guest,
                    TvaMessages.plain("citadel.waiting").withStyle(ChatFormatting.LIGHT_PURPLE)));
        }
    }

    private static void ask(ServerPlayer player) {
        VariantHunts.send(player, 4);
    }

    /** Right-click on him. */
    static void click(ServerPlayer player) {
        if (host != null && !fighting && ending(player) == NONE && talk >= ASK) {
            ask(player);
        }
    }

    static void choose(ServerPlayer player, int choice) {
        if (host == null || fighting || talk < ASK || ending(player) != NONE || !at(player)
                || !CitadelLand.inHall(player)) {
            return;
        }
        ServerLevel level = (ServerLevel) player.level();
        if (choice == TAKE) {
            TvaStaff.say(player, host.getName(), "citadel.taken");
            vanish(level);
            finish(player, THRONE);
        } else if (choice == FIGHT) {
            List<ServerPlayer> guests = guests(level);
            for (ServerPlayer guest : guests) {
                TvaStaff.say(guest, host.getName(), "citadel.fight");
            }
            host.discard();
            host = appear(level, 0.5, CitadelLand.Y + CitadelLand.DAIS + 1, CitadelLand.DESK_Z - 1.5, false);
            float health = HEALTH + 90.0F * (guests.size() - 1);
            host.getAttribute(Attributes.MAX_HEALTH).setBaseValue(health);
            host.setHealth(health);
            fighting = true;
            swing = 30;
            trick = 60;
            blast = 0;
            level.playSound(null, host.blockPosition(), SoundEvents.WITHER_SPAWN, SoundSource.HOSTILE, 1.0F, 1.3F);
        }
    }

    private static void vanish(ServerLevel level) {
        double x = host.getX();
        double y = host.getY() + 1.0;
        double z = host.getZ();
        level.sendParticles(ParticleTypes.REVERSE_PORTAL, x, y, z, 160, 0.4, 0.9, 0.4, 0.15);
        level.sendParticles(ParticleTypes.END_ROD, x, y, z, 60, 0.3, 0.8, 0.3, 0.12);
        host.discard();
        host = null;
        fighting = false;
        away = 30 * 20;
        talk = 0;
        dropEchoes();
    }

    private static void finish(ServerPlayer player, int ending) {
        TvaData.setEntityInt(player, KEY_ENDING, ending);
        String name = ending == THRONE ? "throne" : "free";
        TvaFeedback.chat(player, TvaMessages.tell("citadel.ending." + name).withStyle(ChatFormatting.GOLD));
        TvaFeedback.chat(player, TvaMessages.tell("citadel.perk." + name).withStyle(ChatFormatting.LIGHT_PURPLE));
        TvaFeedback.chat(player, TvaMessages.tell("citadel.home").withStyle(ChatFormatting.GRAY));
        player.level().playSound(null, player.blockPosition(), SoundEvents.UI_TOAST_CHALLENGE_COMPLETE,
                SoundSource.PLAYERS, 1.0F, 0.9F);
        if (ending == FREE) {
            ItemStack prize = new ItemStack(ModContent.ENDLESS_BATTERY.get());
            if (!player.getInventory().add(prize)) {
                player.drop(prize, false, net.minecraft.util.Prediction.SERVER_ONLY);
            }
        }
        player.giveExperiencePoints(600);
        Career.grant(player, name);
        TimeTravel.log(player, ending == THRONE ? "Took the place of He Who Remains" : "Freed the timeline");
    }

    // ------------------------------------------------------------------
    // The fight
    // ------------------------------------------------------------------

    static boolean mayHurt(ServerPlayer player) {
        return fighting && ending(player) == NONE;
    }

    /** The last blow landed. */
    static void beaten(TvaPerson person) {
        if (person != host || !fighting) {
            return;
        }
        ServerLevel level = (ServerLevel) person.level();
        for (ServerPlayer guest : guests(level)) {
            TvaStaff.say(guest, person.getName(), "citadel.beaten");
            finish(guest, FREE);
        }
        level.playSound(null, person.blockPosition(), SoundEvents.TOTEM_USE, SoundSource.HOSTILE, 1.0F, 0.7F);
        vanish(level);
    }

    /** Nobody dies up here. Whoever would is sent home instead, and may try again. */
    private static void hit(ServerPlayer player, float damage) {
        if (player.isCreative()) {
            return;
        }
        if (player.getHealth() <= damage) {
            player.setHealth(6.0F);
            player.clearFire();
            TvaFeedback.chat(player, TvaMessages.tell("citadel.lost").withStyle(ChatFormatting.LIGHT_PURPLE));
            TheVoid.escape(player);
            return;
        }
        player.hurtServer(player.level(), player.damageSources().mobAttack(host), damage);
    }

    private static void fight(ServerLevel level, List<ServerPlayer> guests) {
        ServerPlayer target = guests.get(0);
        for (ServerPlayer guest : guests) {
            if (guest.distanceToSqr(host) < target.distanceToSqr(host)) {
                target = guest;
            }
        }
        boolean angry = host.getHealth() < host.getMaxHealth() * 0.5F;
        if (host.tickCount % 5 == 0) {
            Component bar = bar(host.getHealth() / host.getMaxHealth());
            guests.forEach(guest -> TvaFeedback.actionBar(guest, bar));
        }
        swing--;
        trick--;
        for (TvaPerson echo : ECHOES) {
            chase(echo, target, 1.0);
            if (echo.distanceToSqr(target) < 4.0 && echo.tickCount % 25 == 0) {
                echo.swing(InteractionHand.MAIN_HAND,
                    net.minecraft.world.item.component.SwingAnimation.DEFAULT);
                hit(target, 2.0F);
            }
        }
        if (blast > 0) {
            gather(level, guests);
            return;
        }
        chase(host, target, angry ? 1.25 : 1.05);
        if (host.getY() < CitadelLand.Y - 2 || host.distanceToSqr(target) > 24.0 * 24.0) {
            VariantHunts.behind(level, target, host);
        }
        if (host.distanceToSqr(target) < 6.0 && swing <= 0) {
            swing = angry ? 18 : 26;
            host.swing(InteractionHand.MAIN_HAND,
                    net.minecraft.world.item.component.SwingAnimation.DEFAULT);
            hit(target, angry ? 7.0F : 5.0F);
        }
        if (trick > 0) {
            return;
        }
        trick = (angry ? 55 : 95) + RANDOM.nextInt(40);
        switch (RANDOM.nextInt(4)) {
            case 0 -> VariantHunts.behind(level, target, host);
            case 1 -> stopTime(level, guests, target);
            case 2 -> {
                if (ECHOES.isEmpty()) {
                    split(level, target, angry ? 4 : 2);
                } else {
                    VariantHunts.behind(level, target, host);
                }
            }
            default -> {
                blast = 32;
                host.getNavigation().stop();
                level.playSound(null, host.blockPosition(), SoundEvents.WARDEN_SONIC_CHARGE, SoundSource.HOSTILE, 1.5F, 1.2F);
            }
        }
    }

    private static void chase(TvaPerson person, Entity target, double speed) {
        person.getLookControl().setLookAt(target, 30.0F, 30.0F);
        if (person.tickCount % 8 == 0 || person.getNavigation().isDone()) {
            person.getNavigation().moveTo(target, speed);
        }
    }

    /** Everybody else's time stands still for a moment. His does not. */
    private static void stopTime(ServerLevel level, List<ServerPlayer> guests, ServerPlayer target) {
        for (ServerPlayer guest : guests) {
            if (!guest.isCreative()) {
                guest.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 34, 5, false, false));
            }
            level.sendParticles(ParticleTypes.ELECTRIC_SPARK, guest.getX(), guest.getY() + 1.0, guest.getZ(),
                    40, 0.5, 0.9, 0.5, 0.02);
        }
        level.playSound(null, target.blockPosition(), SoundEvents.BEACON_DEACTIVATE, SoundSource.HOSTILE, 1.5F, 0.5F);
        VariantHunts.behind(level, target, host);
        swing = Math.max(swing, 16);
    }

    private static void split(ServerLevel level, ServerPlayer target, int count) {
        for (int i = 0; i < count; i++) {
            double angle = RANDOM.nextDouble() * Math.PI * 2.0;
            BlockPos at = TimeTravel.nearestSafe(level, BlockPos.containing(target.getX() + Math.cos(angle) * 5.0,
                    target.getY(), target.getZ() + Math.sin(angle) * 5.0));
            level.sendParticles(ParticleTypes.PORTAL, at.getX() + 0.5, at.getY() + 1.0, at.getZ() + 0.5,
                    30, 0.3, 0.8, 0.3, 0.1);
            ECHOES.add(appear(level, at.getX() + 0.5, at.getY(), at.getZ() + 0.5, true));
        }
        level.playSound(null, target.blockPosition(), SoundEvents.ILLUSIONER_MIRROR_MOVE, SoundSource.HOSTILE, 1.0F, 0.7F);
    }

    private static final double BLAST = 6.5;

    /** A ring on the floor says how far to run before it goes off. */
    private static void gather(ServerLevel level, List<ServerPlayer> guests) {
        blast--;
        host.getNavigation().stop();
        if (blast > 0) {
            if (blast % 3 == 0) {
                for (int i = 0; i < 36; i++) {
                    double a = i * Math.PI / 18.0;
                    level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, host.getX() + Math.cos(a) * BLAST, host.getY() + 0.2,
                            host.getZ() + Math.sin(a) * BLAST, 1, 0.0, 0.0, 0.0, 0.0);
                }
                level.sendParticles(ParticleTypes.REVERSE_PORTAL, host.getX(), host.getY() + 1.2, host.getZ(),
                        14, 0.2, 0.4, 0.2, 0.05);
            }
            return;
        }
        level.sendParticles(ParticleTypes.EXPLOSION, host.getX(), host.getY() + 1.0, host.getZ(), 14, 3.0, 0.6, 3.0, 0.0);
        level.playSound(null, host.blockPosition(), SoundEvents.WARDEN_SONIC_BOOM, SoundSource.HOSTILE, 1.5F, 0.9F);
        for (ServerPlayer guest : guests) {
            if (guest.distanceToSqr(host) < BLAST * BLAST) {
                hit(guest, 9.0F);
            }
        }
    }

    private static Component bar(float share) {
        int full = Math.max(1, Math.round(share * 20.0F));
        return TvaMessages.plain("citadel.name").withStyle(ChatFormatting.LIGHT_PURPLE)
                .append(Component.literal("  " + "\u2588".repeat(full)).withStyle(ChatFormatting.DARK_PURPLE))
                .append(Component.literal("\u2588".repeat(20 - full)).withStyle(ChatFormatting.DARK_GRAY));
    }
}
