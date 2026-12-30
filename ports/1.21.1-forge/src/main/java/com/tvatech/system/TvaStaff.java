package com.tvatech.system;

import com.tvatech.ModContent;
import com.tvatech.TvaConfig;
import com.tvatech.TvaMessages;
import com.tvatech.entity.TvaPerson;
import com.tvatech.util.TvaData;
import com.tvatech.util.TvaFeedback;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.phys.Vec3;

/**
 * The people who work at the Authority.
 *
 * <p>Every post in the building is on a list. While somebody visits, posts near
 * them are filled; when the last visitor leaves, everybody goes home.</p>
 */
public final class TvaStaff {

    private TvaStaff() {}

    private static final int F = TvaBuilding.FLOOR;
    private static final int S = TvaBuilding.STOREY;
    /** Posts closer to a visitor than this are filled. */
    private static final double NEAR = 52.0;
    /** How many hired variants one player can have around. */
    public static final int CREW = 4;

    /** Where the accused stands, facing the bench. */
    static final double DOCK_X = -29.0;
    static final double DOCK_Z = -27.0;

    /** One job: who does it, where, and the round they walk, if any. */
    private static final class Post {
        final int role;
        final int look;
        final double x;
        final double y;
        final double z;
        final float yaw;
        boolean sitting;
        boolean cuffed;
        boolean floating;
        double[] round;
        int leg;
        TvaPerson person;
        /** Only hired variants have one. */
        String id = "";
        String face = "";
        Component name;

        Post(int role, int look, double x, double y, double z, float yaw) {
            this.role = role;
            this.look = look;
            this.x = x;
            this.y = y;
            this.z = z;
            this.yaw = yaw;
            this.name = TvaMessages.plain(switch (role) {
                case TvaPerson.MOBIUS -> "staff.name.mobius";
                case TvaPerson.JUDGE -> "staff.name.judge";
                case TvaPerson.MINUTEMAN -> "staff.name.minuteman";
                case TvaPerson.CLERK -> "staff.name.clerk";
                case TvaPerson.OB -> "staff.name.ob";
                default -> "staff.name.cuffed";
            });
        }
    }

    private static final List<Post> POSTS = new ArrayList<>();
    /** Hired variants, for as long as whoever hired them is online. */
    private static final List<Post> HIRED = new ArrayList<>();

    static {
        // Just off the landing, where nobody can miss him.
        POSTS.add(new Post(TvaPerson.MOBIUS, 0, 3.5, F + 1, -21.5, 180.0F));
        // Behind his counter in the basement.
        POSTS.add(new Post(TvaPerson.OB, 0, -34.5, TvaBuilding.BASEMENT + 1, 12.5, 180.0F));
        // Reception, both desks.
        POSTS.add(new Post(TvaPerson.CLERK, 0, 7.6, F + 1, -29.5, 90.0F));
        POSTS.add(new Post(TvaPerson.CLERK, 3, -6.6, F + 1, -29.5, -90.0F));
        // The bench is high, so the judge stands on something nobody sees.
        Post judge = new Post(TvaPerson.JUDGE, 0, DOCK_X, F + 4.3, -34.5, 0.0F);
        judge.floating = true;
        POSTS.add(judge);
        // Guards: the dock, the courtroom door, the armory.
        POSTS.add(new Post(TvaPerson.MINUTEMAN, 0, -25.5, F + 1, -25.5, 90.0F));
        POSTS.add(new Post(TvaPerson.MINUTEMAN, 1, -32.5, F + 1, -25.5, -90.0F));
        POSTS.add(new Post(TvaPerson.MINUTEMAN, 2, -17.5, F + 1, -17.5, -90.0F));
        POSTS.add(new Post(TvaPerson.MINUTEMAN, 0, 30.5, F + 2 * S + 1, -20.5, 90.0F));
        // Patrols round the hall.
        round(1, -7, -12, -7, 12, 7, 12, 7, -12);
        round(2, 7, 27, -7, 27, -7, 16, 7, 16);
        round(0, 2, 22, -5, 20, -5, -10, 4, 8);
        // Offices: every third desk is taken.
        desks(-1, 1, 1, 0);
        desks(-1, 1, 2, 1);
        desks(1, -1, 1, 2);
        desks(1, 1, 2, 3);
        // Watching the timeline.
        for (int i = 0; i < 3; i++) {
            sit(TvaPerson.CLERK, i + 1, 1, 12 - 4 * i, 1, 6 + 8 * i + (i == 1 ? 8 : 0), 3, -90.0F);
        }
        // Lunch.
        sit(TvaPerson.CLERK, 4, 1, 3, -1, 8, 0, 180.0F);
        sit(TvaPerson.CLERK, 1, 1, 5, -1, 8, 0, 180.0F);
        sit(TvaPerson.MINUTEMAN, 1, 1, 11, -1, 20, 0, 180.0F);
        // Waiting for their number to come up.
        for (int i = 0; i < 3; i++) {
            Post waiting = sit(i == 1 ? TvaPerson.BRUISER : TvaPerson.RUNNER, i, -1, i == 1 ? 15 : 3 + i, 1,
                    25 + 3 * i, 0, 0.0F);
            waiting.cuffed = true;
        }
    }

    private static void round(int look, double... points) {
        Post post = new Post(TvaPerson.MINUTEMAN, look, points[0] + 0.5, F + 1, points[1] + 0.5, 0.0F);
        post.round = points;
        POSTS.add(post);
    }

    /** Somebody in a chair, in a room's own coordinates (see TvaBuilding.Room). */
    private static Post sit(int role, int look, int side, int u, int end, int v, int storey, float yaw) {
        Post post = new Post(role, look, side * (20 + u) + 0.5, F + storey * S + 1.5, end * (5 + v) + 0.5, yaw);
        post.sitting = true;
        POSTS.add(post);
        return post;
    }

    private static void desks(int side, int end, int storey, int seed) {
        int n = seed;
        for (int v = 2; v <= 30; v += 5) {
            if (v == 12) {
                continue;
            }
            int row = v > 12 ? v + 1 : v;
            for (int u = 2; u <= 14; u += 6) {
                if (n++ % 4 == 0) {
                    sit(TvaPerson.CLERK, n / 4 + seed, side, u + 1, end, row + 1, storey, end > 0 ? 180.0F : 0.0F);
                }
            }
        }
    }

    // ------------------------------------------------------------------
    // Every tick
    // ------------------------------------------------------------------

    public static void tick(MinecraftServer server) {
        ServerLevel level = server.getLevel(TemPadMenu.TVA);
        if (level == null) {
            return;
        }
        boolean open = TvaConfig.tvaStaff && !level.players().isEmpty();
        if (server.getTickCount() % 10 == 0) {
            if (open) {
                lowerTheBench(level);
                hire(server);
            }
            for (Post post : POSTS) {
                fill(level, post, open);
            }
            for (Post post : HIRED) {
                fill(level, post, open);
            }
        }
        if (open) {
            for (Post post : POSTS) {
                work(level, post);
            }
            for (Post post : HIRED) {
                work(level, post);
            }
        }
    }

    /** Takes a post, or sends whoever holds it home. */
    private static void fill(ServerLevel level, Post post, boolean open) {
        TvaPerson person = post.person;
        if (person != null && (person.isRemoved() || person.level() != level)) {
            // Gone, or left behind in the world that was open before this one.
            post.person = person = null;
        }
        boolean wanted = open && level.getNearestPlayer(person == null ? post.x : person.getX(), post.y,
                person == null ? post.z : person.getZ(), person == null ? NEAR : NEAR + 16.0, false) != null;
        if (!wanted) {
            if (person != null) {
                person.discard();
                post.person = null;
            }
            return;
        }
        if (person == null && level.hasChunkAt(BlockPos.containing(post.x, post.y, post.z))) {
            post.person = start(level, post);
        }
    }

    private static TvaPerson start(ServerLevel level, Post post) {
        return start(level, post, new Vec3(post.x, post.y, post.z));
    }

    private static TvaPerson start(ServerLevel level, Post post, Vec3 at) {
        TvaPerson person = new TvaPerson(ModContent.PERSON.get(), level);
        person.become(post.role, post.look, post.face);
        person.setEmployed(true);
        person.setSitting(post.sitting);
        person.setCuffed(post.cuffed);
        person.setNoGravity(post.sitting || post.floating);
        person.noPhysics = post.sitting || post.floating;
        person.setPos(at.x, at.y, at.z);
        turn(person, post.yaw);
        person.setCustomName(post.name);
        dress(person, post.look);
        post.leg = 0;
        level.addFreshEntity(person);
        return person;
    }

    /** Self-test: posts where somebody would stand in a wall, on thin air, or sit on nothing. */
    static List<String> badPosts(ServerLevel level) {
        TvaVault.ensureBuilt(level, BlockPos.ZERO);
        List<String> bad = new ArrayList<>();
        for (Post post : POSTS) {
            if (post.floating) {
                continue;
            }
            BlockPos at = BlockPos.containing(post.x, post.y, post.z);
            boolean fine = post.sitting
                    ? level.getBlockState(at).getBlock() instanceof StairBlock
                    : TimeTravel.isSafe(level, at) && !level.getBlockState(at.below()).isAir();
            for (int leg = 0; post.round != null && leg < post.round.length; leg += 2) {
                fine &= TimeTravel.isSafe(level, new BlockPos((int) post.round[leg], F + 1, (int) post.round[leg + 1]));
            }
            if (!fine) {
                bad.add(post.role + " at " + at.getX() + " " + at.getY() + " " + at.getZ());
            }
        }
        return bad;
    }

    static void turn(TvaPerson person, float yaw) {
        person.setYRot(yaw);
        person.setYBodyRot(yaw);
        person.setYHeadRot(yaw);
    }

    private static void wear(TvaPerson person, EquipmentSlot slot, Item item) {
        person.setItemSlot(slot, new ItemStack(item));
    }

    private static void dress(TvaPerson person, int look) {
        if (person.role() == TvaPerson.MINUTEMAN) {
            if (look == 2) {
                wear(person, EquipmentSlot.HEAD, ModContent.MINUTEMAN_HELMET.get());
            }
            wear(person, EquipmentSlot.CHEST, ModContent.MINUTEMAN_CHESTPLATE.get());
            wear(person, EquipmentSlot.LEGS, ModContent.MINUTEMAN_LEGGINGS.get());
            wear(person, EquipmentSlot.FEET, ModContent.MINUTEMAN_BOOTS.get());
            if (!person.isSitting()) {
                wear(person, EquipmentSlot.MAINHAND, ModContent.TIME_STICK.get());
            }
        } else if (person.role() == TvaPerson.MOBIUS) {
            wear(person, EquipmentSlot.CHEST, ModContent.MOBIUS_JACKET.get());
            wear(person, EquipmentSlot.LEGS, ModContent.MOBIUS_TROUSERS.get());
            wear(person, EquipmentSlot.FEET, ModContent.MOBIUS_SHOES.get());
        } else if (person.role() >= TvaPerson.RUNNER) {
            wear(person, EquipmentSlot.CHEST, ModContent.VARIANT_JACKET.get());
        }
    }

    private static void work(ServerLevel level, Post post) {
        TvaPerson person = post.person;
        if (person == null || person.isRemoved()) {
            return;
        }
        Player near = level.getNearestPlayer(person, post.sitting || post.floating ? 9.0 : 5.0);
        if (near != null) {
            person.getLookControl().setLookAt(near, 12.0F, 40.0F);
        }
        if (post.sitting || post.floating) {
            person.setDeltaMovement(Vec3.ZERO);
            return;
        }
        if (post.round == null) {
            if (near == null && person.tickCount % 40 == 0) {
                turn(person, post.yaw);
            }
            if (person.distanceToSqr(post.x, person.getY(), post.z) > 2.0 && person.getNavigation().isDone()) {
                person.getNavigation().moveTo(post.x, post.y, post.z, 0.6);
            }
            return;
        }
        // On patrol: stop for people in the way, carry on when they are gone.
        if (near != null && person.distanceToSqr(near) < 6.0) {
            person.getNavigation().stop();
            return;
        }
        int legs = post.round.length / 2;
        double x = post.round[post.leg * 2] + 0.5;
        double z = post.round[post.leg * 2 + 1] + 0.5;
        double dx = person.getX() - x;
        double dz = person.getZ() - z;
        if (dx * dx + dz * dz < 2.5) {
            post.leg = (post.leg + 1) % legs;
        } else if (person.getNavigation().isDone() && (person.tickCount + post.look * 7) % 15 == 0) {
            person.getNavigation().moveTo(x, F + 1, z, 0.6);
        }
    }

    /** Buildings from before 5.1.0 have a bench nobody can see the judge over. */
    private static void lowerTheBench(ServerLevel level) {
        for (int u = 8; u <= 11; u++) {
            BlockPos top = new BlockPos(-20 - u, F + 5, -33);
            if (level.getBlockState(top).is(Blocks.DARK_OAK_SLAB)) {
                level.setBlock(top.below(), level.getBlockState(top), 2);
                level.setBlock(top, Blocks.AIR.defaultBlockState(), 2);
            }
        }
    }

    // ------------------------------------------------------------------
    // Hired variants
    // ------------------------------------------------------------------

    private static final String KEY_CREW = "tva_crew_";

    /** How many this player has hired. */
    public static int crew(ServerPlayer player) {
        int count = 0;
        for (int i = 0; i < CREW; i++) {
            if (TvaData.entityInt(player, KEY_CREW + i, 0) != 0) {
                count++;
            }
        }
        return count;
    }

    /** Who is hired for this slot, as one number, or 0. */
    static int packed(ServerPlayer player, int slot) {
        return TvaData.entityInt(player, KEY_CREW + slot, 0);
    }

    /** One of them away from the building, on a case. */
    static TvaPerson partner(ServerPlayer player, int slot, ServerLevel level, Vec3 at) {
        int packed = packed(player, slot);
        Post post = hired(player, slot, (packed - 1) / 10000, (packed - 1) % 10000, "");
        return start(level, post, at);
    }

    /** A Minuteman on an errand outside the building. */
    static TvaPerson officer(ServerLevel level, Vec3 at, int look) {
        return start(level, new Post(TvaPerson.MINUTEMAN, look, at.x, at.y, at.z, 0.0F), at);
    }

    /** Puts a variant on the payroll. False when there is no room. */
    static boolean employ(ServerPlayer player, int kind, int look) {
        for (int i = 0; i < CREW; i++) {
            if (TvaData.entityInt(player, KEY_CREW + i, 0) == 0) {
                TvaData.setEntityInt(player, KEY_CREW + i, kind * 10000 + look + 1);
                return true;
            }
        }
        return false;
    }

    static void copy(ServerPlayer from, ServerPlayer to) {
        for (int i = 0; i < CREW; i++) {
            TvaData.setEntityInt(to, KEY_CREW + i, TvaData.entityInt(from, KEY_CREW + i, 0));
        }
    }

    /** Keeps the list of hired variants in step with the players who are online. */
    private static void hire(MinecraftServer server) {
        List<String> now = new ArrayList<>();
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            for (int i = 0; i < CREW; i++) {
                int packed = TvaData.entityInt(player, KEY_CREW + i, 0);
                if (packed == 0 || VariantHunts.isOut(player, i)) {
                    continue;
                }
                String id = player.getUUID() + "/" + i + "/" + packed;
                now.add(id);
                if (HIRED.stream().noneMatch(post -> post.id.equals(id))) {
                    HIRED.add(hired(player, i, (packed - 1) / 10000, (packed - 1) % 10000, id));
                }
            }
        }
        HIRED.removeIf(post -> {
            if (now.contains(post.id)) {
                return false;
            }
            if (post.person != null) {
                post.person.discard();
            }
            return true;
        });
    }

    private static Post hired(ServerPlayer player, int slot, int kind, int look, String id) {
        int side = slot % 2 == 0 ? 1 : -1;
        int z = slot < 2 ? 3 : 24;
        Post post = new Post(kind, look, side * 6 + 0.5, F + 1, z + 0.5, 0.0F);
        post.round = new double[]{side * 6, z, side * 6, z + 9, side * 2, z + 9, side * 2, z};
        post.id = id;
        post.face = player.getUUID().toString();
        post.name = kind == TvaPerson.DOUBLE
                ? TvaMessages.plain("staff.name.double", player.getGameProfile().getName())
                : TvaMessages.plain("staff.name.hired", VariantHunts.code(look));
        return post;
    }

    // ------------------------------------------------------------------
    // Talking to them
    // ------------------------------------------------------------------

    /** How many lines each of them knows. */
    private static final int CLERK_LINES = 10;
    private static final int GUARD_LINES = 6;
    private static final int JUDGE_LINES = 4;
    private static final int CUFFED_LINES = 4;
    private static final int HIRED_LINES = 5;

    /** Right-click on somebody who works here, or waits here. */
    static void talk(ServerPlayer player, TvaPerson person) {
        turn(person, person.isSitting() ? person.getYRot() : (float) Math.toDegrees(Math.atan2(
                person.getX() - player.getX(), player.getZ() - person.getZ())));
        String who;
        int lines;
        if (person.isCuffed()) {
            who = "cuffed";
            lines = CUFFED_LINES;
        } else if (person.role() >= TvaPerson.RUNNER) {
            who = "hired";
            lines = HIRED_LINES;
        } else if (person.role() == TvaPerson.JUDGE) {
            who = "judge";
            lines = JUDGE_LINES;
        } else if (person.role() == TvaPerson.MINUTEMAN) {
            who = "guard";
            lines = GUARD_LINES;
        } else {
            who = "clerk";
            lines = CLERK_LINES;
        }
        // Everybody starts somewhere else on the list, so neighbours do not chant.
        int line = Math.floorMod(person.getId() * 3 + person.chatter++, lines);
        say(player, person.getName(), "staff." + who + "." + line);
    }

    /** One line of speech, to one player. */
    static void say(ServerPlayer player, Component who, String key, Object... args) {
        TvaFeedback.chat(player, TvaMessages.plain("staff.says", who.copy().withStyle(ChatFormatting.GOLD),
                TvaMessages.plain(key, args)));
        player.level().playSound(null, player.blockPosition(), SoundEvents.VILLAGER_AMBIENT, SoundSource.NEUTRAL,
                0.35F, 0.8F);
    }
}
