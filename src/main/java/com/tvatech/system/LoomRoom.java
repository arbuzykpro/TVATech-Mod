package com.tvatech.system;

import com.tvatech.ModContent;
import com.tvatech.TvaConfig;
import com.tvatech.TvaMessages;
import com.tvatech.entity.BranchEntity;
import com.tvatech.entity.LoomEntity;
import com.tvatech.util.TvaFeedback;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * The TVA's own Temporal Loom, in a deep shaft behind the reset room, with
 * O.B.'s workshop next door, and what happens to whoever takes it.
 *
 * <p>It is an annex: it is added to a building that already stands, so nothing
 * players keep in the Authority has to move. How the Loom is doing is kept in
 * the world as one block walled in under it, {@link #MARK}.</p>
 */
public final class LoomRoom {

    private LoomRoom() {}

    private static final int FLOOR = TvaBuilding.BASEMENT;
    private static final int CX = -66;
    private static final int RADIUS = 22;
    private static final int BOTTOM = -26;
    private static final int TOP = 30;
    /** The gangway starts here. */
    private static final int EDGE = -45;

    /** Where the Loom belongs. */
    public static final BlockPos LOOM = new BlockPos(CX, FLOOR + 2, 0);
    private static final BlockPos MARK = new BlockPos(CX, FLOOR - 1, 0);
    private static final BlockPos GANGWAY = new BlockPos(EDGE + 2, FLOOR + 1, 0);
    private static final String HOME = "gold_block";
    private static final String BROKEN = "crying_obsidian";
    private static final String TREE = "emerald_block";
    /** Where the one who holds it all sits down. */
    static final BlockPos THRONE = LOOM.offset(2, -1, 0);
    /** Added on top of {@link #GIANT}: not a loom any more, but a tree. */
    private static final int GROWN = 1000;

    /** How long a thief has to think again. */
    static final int HEIST = 60 * 20;
    /** How long the multiverse takes to calm down. */
    private static final int CHAOS = 200 * 20;
    /** Branches in the world at once, so old computers live through it too. */
    private static final int BRANCHES = 6;
    /** Added to the load of the big one, so that it is drawn big. */
    static final int GIANT = 1000;

    private static final Random RANDOM = new Random();

    private static final Map<BranchEntity, Integer> WILD = new HashMap<>();
    private static ServerLevel checked;
    private static int chaos;
    private static int missing;
    /** Somebody at the end of time lets it all grow, for a while. */
    private static int growing;
    private static LoomEntity lights;

    // ------------------------------------------------------------------
    // The rooms
    // ------------------------------------------------------------------

    /** Is this spot in the annex? */
    static boolean holds(BlockPos pos) {
        int x = pos.getX();
        int y = pos.getY();
        int z = pos.getZ();
        if (x <= -20 && x >= EDGE && y > FLOOR && y < FLOOR + 6) {
            return Math.abs(z) < 3 || x > -42 && x < -26 && z > 0 && z < 18;
        }
        return y > BOTTOM && y < TOP && (x - CX) * (x - CX) + z * z < (RADIUS - 2) * (RADIUS - 2);
    }

    /** @param again the building was just written, so the way in has to be cut again */
    static void ensureBuilt(ServerLevel level, boolean again) {
        if (checked == level && !again) {
            return;
        }
        boolean there = mark(level, HOME) || mark(level, BROKEN) || mark(level, TREE);
        if (!there) {
            build(level);
        }
        if (!there || again) {
            box(level, -20, FLOOR, -2, -14, FLOOR, 2, "orange_terracotta");
            box(level, -20, FLOOR + 1, -2, -17, FLOOR + 4, 2, "air");
        }
        checked = level;
    }

    private static boolean mark(ServerLevel level, String name) {
        return level.getBlockState(MARK).is(TvaBuilding.parse(level, name).getBlock());
    }

    private static void set(ServerLevel level, int x, int y, int z, String name) {
        level.setBlock(new BlockPos(x, y, z), TvaBuilding.parse(level, name), 2 | 16);
    }

    private static void box(ServerLevel level, int x0, int y0, int z0, int x1, int y1, int z1, String name) {
        BlockState state = TvaBuilding.parse(level, name);
        for (BlockPos pos : BlockPos.betweenClosed(x0, y0, z0, x1, y1, z1)) {
            level.setBlock(pos, state, 2 | 16);
        }
    }

    private static void build(ServerLevel level) {
        List<ItemStack> found = new ArrayList<>();
        for (BlockPos pos : BlockPos.betweenClosed(CX - RADIUS, BOTTOM, -RADIUS, -21, TOP, RADIUS)) {
            boolean hall = pos.getX() >= EDGE && pos.getY() >= FLOOR && pos.getY() <= FLOOR + 6
                    && pos.getZ() >= -3 && pos.getZ() <= 18;
            int dx = pos.getX() - CX;
            if (!hall && dx * dx + pos.getZ() * pos.getZ() > RADIUS * RADIUS || level.getBlockState(pos).isAir()) {
                continue;
            }
            // Worlds from before the rebuilt Authority have solid rock here, so
            // only things somebody can have stored are worth keeping.
            if (level.getBlockEntity(pos) instanceof Container box) {
                for (int i = 0; i < box.getContainerSize(); i++) {
                    found.add(box.getItem(i).copy());
                }
                box.clearContent();
                found.add(new ItemStack(level.getBlockState(pos).getBlock()));
            }
            level.setBlock(pos, TvaBuilding.parse(level, "air"), 2 | 16);
        }
        shaft(level);
        hallway(level);
        workshop(level);
        for (ItemStack stack : found) {
            if (!stack.isEmpty()) {
                Block.popResource(level, TvaVault.LANDING, stack);
            }
        }
        set(level, MARK.getX(), MARK.getY(), MARK.getZ(), HOME);
        placeLoom(level);
        com.tvatech.TVATech.LOG.info("TVA: added the Loom and the workshop");
    }

    private static void shaft(ServerLevel level) {
        for (int x = -RADIUS; x <= RADIUS; x++) {
            for (int z = -RADIUS; z <= RADIUS; z++) {
                double d = Math.sqrt(x * x + z * z);
                if (d > RADIUS) {
                    continue;
                }
                boolean wall = d > RADIUS - 1.6;
                int slice = (int) Math.floor((Math.atan2(z, x) + Math.PI) / Math.PI * 20);
                for (int y = BOTTOM; y <= TOP; y++) {
                    if (!wall && y != BOTTOM && y != TOP) {
                        continue;
                    }
                    int row = Math.floorMod(y - FLOOR, 9);
                    String name = !wall ? (int) d % 5 == 0 ? "ochre_froglight" : "gray_concrete"
                            : row == 7 ? "waxed_cut_copper"
                            : slice % 5 == 0 ? row == 3 || row == 4 ? "ochre_froglight" : "waxed_cut_copper"
                            : row == 0 ? "brown_terracotta" : "polished_deepslate";
                    set(level, CX + x, y, z, name);
                }
                // The platform, on its own thin leg.
                if (d < 6.4) {
                    set(level, CX + x, FLOOR, z, d > 5.2 ? "waxed_cut_copper" : (int) d == 3 ? "ochre_froglight" : "gray_concrete");
                    if (d > 5.6 && !(x > 0 && Math.abs(z) < 2)) {
                        set(level, CX + x, FLOOR + 1, z, "waxed_cut_copper_slab");
                    }
                }
                if (d < 2.3) {
                    for (int y = BOTTOM + 1; y < FLOOR; y++) {
                        set(level, CX + x, y, z, d < 1.2 && y % 6 == 0 ? "ochre_froglight" : "waxed_cut_copper");
                    }
                }
            }
        }
        // The long walk out to it.
        box(level, CX + 6, FLOOR, -1, EDGE, FLOOR, 1, "waxed_cut_copper");
        for (int x = CX + 6; x <= EDGE; x++) {
            set(level, x, FLOOR, 0, x % 4 == 0 ? "ochre_froglight" : "gray_concrete");
            for (int side = -2; side <= 2; side += 4) {
                set(level, x, FLOOR, side, "brown_terracotta");
                set(level, x, FLOOR + 1, side, "waxed_cut_copper_slab");
            }
        }
        box(level, -48, FLOOR + 1, -1, EDGE, FLOOR + 4, 1, "air");
        BlockPos under = LOOM.below();
        set(level, under.getX(), under.getY(), 0, "tvatech:arc_reactor");
        for (int i = -2; i <= 2; i += 4) {
            set(level, CX + i, under.getY(), 0, "tvatech:chronovium_block");
            set(level, CX, under.getY(), i, "tvatech:chronovium_block");
        }
    }

    private static void hallway(ServerLevel level) {
        box(level, EDGE + 1, FLOOR, -3, -21, FLOOR + 6, 3, "polished_deepslate");
        box(level, EDGE + 1, FLOOR + 1, -2, -21, FLOOR + 4, 2, "air");
        box(level, EDGE + 1, FLOOR, -2, -21, FLOOR, 2, "smooth_sandstone");
        for (int x = EDGE + 1; x <= -21; x++) {
            if (x % 4 == 0) {
                box(level, x, FLOOR + 1, -3, x, FLOOR + 4, -3, "waxed_cut_copper");
                set(level, x, FLOOR + 5, 0, "ochre_froglight");
                set(level, x, FLOOR + 3, -3, "ochre_froglight");
            }
            set(level, x, FLOOR, 0, "orange_terracotta");
        }
    }

    /** Ouroboros has not tidied up for about four hundred years. */
    private static void workshop(ServerLevel level) {
        box(level, -42, FLOOR, 3, -26, FLOOR + 6, 18, "brown_terracotta");
        box(level, -41, FLOOR + 1, 4, -27, FLOOR + 5, 17, "air");
        box(level, -41, FLOOR, 4, -27, FLOOR, 17, "spruce_planks");
        box(level, -36, FLOOR + 1, 3, -32, FLOOR + 3, 3, "air");
        box(level, -36, FLOOR, 3, -32, FLOOR, 3, "orange_terracotta");
        for (int x = -39; x <= -29; x += 5) {
            for (int z = 6; z <= 16; z += 5) {
                set(level, x, FLOOR + 6, z, "ochre_froglight");
            }
        }
        // The counter he talks over, with whatever is in for repair.
        box(level, -38, FLOOR + 1, 10, -31, FLOOR + 1, 10, "waxed_cut_copper");
        String[] top = {"tvatech:computer", null, "lantern", null, null, "tvatech:console", "potted_cactus", null};
        for (int i = 0; i < top.length; i++) {
            if (top[i] != null) {
                set(level, -38 + i, FLOOR + 2, 10, top[i]);
            }
        }
        // Shelves and machines along the walls.
        String[] junk = {"barrel", "bookshelf", "waxed_copper_block", "smithing_table", "tvatech:terminal", "barrel",
                "crafting_table", "bookshelf", "redstone_lamp", "fletching_table", "iron_block", "bookshelf",
                "cartography_table", "barrel", "tvatech:terminal"};
        for (int i = 0; i < junk.length; i++) {
            set(level, -41 + i, FLOOR + 1, 17, junk[i]);
            set(level, -41 + i, FLOOR + 2, 17, junk[(i * 7 + 3) % junk.length]);
            if (i % 3 != 1) {
                set(level, -41 + i, FLOOR + 3, 17, junk[(i * 4 + 5) % junk.length]);
            }
        }
        for (int z = 5; z <= 15; z += 2) {
            set(level, -41, FLOOR + 1, z, junk[z % junk.length]);
            set(level, -27, FLOOR + 1, z, junk[(z + 6) % junk.length]);
            set(level, -27, FLOOR + 2, z, junk[(z + 3) % junk.length]);
        }
        set(level, -40, FLOOR + 1, 13, "anvil");
        set(level, -29, FLOOR + 1, 14, "blast_furnace");
    }

    private static void placeLoom(ServerLevel level) {
        level.setBlock(LOOM, ModContent.TEMPORAL_LOOM.get().defaultBlockState(), 3);
        missing = 0;
    }

    // ------------------------------------------------------------------
    // Every tick
    // ------------------------------------------------------------------

    /** Is this the TVA's own Loom? That one feeds itself. */
    static boolean isOurs(Level level, BlockPos pos) {
        return LOOM.equals(pos) && TemPadMenu.TVA.equals(level.dimension());
    }

    static boolean isBack(MinecraftServer server) {
        ServerLevel level = server.getLevel(TemPadMenu.TVA);
        return level != null && level.hasChunkAt(LOOM) && level.getBlockState(LOOM).is(ModContent.TEMPORAL_LOOM.get());
    }

    static void tick(MinecraftServer server) {
        if (chaos > 0 || growing > 0) {
            unravel(server);
        }
        ServerLevel level = server.getLevel(TemPadMenu.TVA);
        if (level == null || level.players().isEmpty()) {
            return;
        }
        for (ServerPlayer player : level.players()) {
            double dx = player.getX() - CX;
            if (player.getY() < FLOOR - 9 && player.getY() > BOTTOM - 40 && dx * dx + player.getZ() * player.getZ()
                    < RADIUS * RADIUS && !player.isSpectator()) {
                TimeTravel.travel(player, level, GANGWAY);
                player.resetFallDistance();
                TvaFeedback.actionBar(player, TvaMessages.tell("heist.fell").withStyle(ChatFormatting.GOLD));
            }
        }
        if (!level.hasChunkAt(LOOM)) {
            return;
        }
        if (mark(level, TREE)) {
            light(level, GIANT + GROWN);
            return;
        }
        if (isBack(server)) {
            missing = 0;
            return;
        }
        if (chaos > 0) {
            // What is left of it, coming apart.
            light(level, GIANT + 125);
            for (ServerPlayer player : new ArrayList<>(level.players())) {
                if (GodLoki.walk(level, player)) {
                    becomeTree(level);
                    return;
                }
            }
        }
        ServerPlayer thief = null;
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (NexusEvents.state(player) == NexusEvents.HEIST) {
                thief = player;
            }
        }
        if (thief != null) {
            if (level.getGameTime() % 20 == 0) {
                for (ServerPlayer player : level.players()) {
                    player.level().playSound(null, player.blockPosition(), SoundEvents.BELL_BLOCK, SoundSource.HOSTILE,
                            1.0F, level.getGameTime() % 40 == 0 ? 0.6F : 0.9F);
                }
            }
            return;
        }
        if (missing++ == 0 && chaos == 0) {
            blame(level);
        } else if (missing > 100 && chaos == 0) {
            // He keeps a spare.
            placeLoom(level);
            set(level, MARK.getX(), MARK.getY(), MARK.getZ(), HOME);
            for (ServerPlayer player : level.players()) {
                TvaFeedback.chat(player, TvaMessages.tell("heist.spare").withStyle(ChatFormatting.GOLD));
            }
        }
    }

    private static void light(ServerLevel level, int load) {
        if (lights == null || lights.isRemoved() || lights.level() != level) {
            lights = new LoomEntity(ModContent.LOOM.get(), level);
            lights.setPos(LOOM.getX() + 0.5, LOOM.getY() + 1.0, LOOM.getZ() + 0.5);
            level.addFreshEntity(lights);
        }
        lights.keepAlive(load);
    }

    /** No machine needed any more. */
    private static void becomeTree(ServerLevel level) {
        chaos = 0;
        WILD.keySet().forEach(BranchEntity::discard);
        WILD.clear();
        set(level, MARK.getX(), MARK.getY(), MARK.getZ(), TREE);
        BlockPos seat = LOOM.below();
        box(level, CX - 2, seat.getY(), -2, CX + 2, seat.getY() + 1, 2, "air");
        box(level, CX - 1, seat.getY(), -1, CX, seat.getY(), 1, "gold_block");
        set(level, CX + 1, seat.getY(), 0, "waxed_cut_copper_stairs[facing=west]");
        set(level, CX, seat.getY() + 1, 0, "waxed_cut_copper_stairs[facing=west]");
        for (int side = -1; side <= 1; side += 2) {
            set(level, CX, seat.getY() + 1, side, "gold_block");
        }
        box(level, CX - 1, seat.getY() + 1, -1, CX - 1, seat.getY() + 2, 1, "gold_block");
        set(level, CX - 1, seat.getY() + 3, 0, "emerald_block");
        light(level, GIANT + GROWN);
    }

    static void grow() {
        growing = 90 * 20;
    }

    static void stopGrowing() {
        growing = 0;
        WILD.keySet().forEach(BranchEntity::discard);
        WILD.clear();
    }

    /** It is gone. Whoever stands next to the empty pedestal did it. */
    private static void blame(ServerLevel level) {
        ServerPlayer thief = null;
        double best = 14.0 * 14.0;
        for (ServerPlayer player : level.players()) {
            double far = player.distanceToSqr(Vec3.atCenterOf(LOOM));
            if (far < best && !player.isCreative() && !player.isSpectator() && player.isAlive()) {
                thief = player;
                best = far;
            }
        }
        if (thief == null || !NexusEvents.steal(thief)) {
            return;
        }
        // Straight into their pockets, or they could not put it back.
        for (ItemEntity drop : level.getEntitiesOfClass(ItemEntity.class, new AABB(LOOM).inflate(6.0))) {
            if (drop.getItem().is(ModContent.TEMPORAL_LOOM_ITEM.get())) {
                drop.discard();
            }
        }
        if (!holds(thief)) {
            ItemStack loom = new ItemStack(ModContent.TEMPORAL_LOOM_ITEM.get());
            if (!thief.getInventory().add(loom)) {
                thief.drop(loom, false, net.minecraft.util.Prediction.SERVER_ONLY);
            }
        }
        for (ServerPlayer player : level.players()) {
            TvaFeedback.chat(player, TvaMessages.tell(player == thief ? "heist.stolen" : "heist.alarm", thief.getName())
                    .withStyle(ChatFormatting.RED));
        }
        level.playSound(null, LOOM, SoundEvents.BEACON_DEACTIVATE, SoundSource.BLOCKS, 3.0F, 0.5F);
        TimeTravel.log(thief, "Stole the Temporal Loom");
    }

    private static boolean holds(ServerPlayer thief) {
        return thief.getInventory().contains(new ItemStack(ModContent.TEMPORAL_LOOM_ITEM.get()));
    }

    /** Takes the Loom out of a thief's pockets. */
    private static boolean confiscate(ServerPlayer thief) {
        for (int i = 0; i < thief.getInventory().getContainerSize(); i++) {
            ItemStack stack = thief.getInventory().getItem(i);
            if (stack.is(ModContent.TEMPORAL_LOOM_ITEM.get())) {
                stack.shrink(1);
                return true;
            }
        }
        return false;
    }

    /** The Minutemen got to them in time. @return false when they do not have it on them */
    static boolean takeBack(ServerPlayer thief) {
        ServerLevel level = thief.level().getServer().getLevel(TemPadMenu.TVA);
        if (level == null || !confiscate(thief)) {
            return false;
        }
        placeLoom(level);
        return true;
    }

    // ------------------------------------------------------------------
    // The multiverse
    // ------------------------------------------------------------------

    /** Nobody put it back. */
    static void tooLate(ServerPlayer thief) {
        MinecraftServer server = thief.level().getServer();
        confiscate(thief);
        ServerLevel level = server.getLevel(TemPadMenu.TVA);
        if (level != null) {
            set(level, MARK.getX(), MARK.getY(), MARK.getZ(), BROKEN);
        }
        chaos = CHAOS;
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            TvaFeedback.chat(player, TvaMessages.tell("heist.broken", thief.getName()).withStyle(ChatFormatting.RED));
            player.level().playSound(null, player.blockPosition(), SoundEvents.WITHER_SPAWN, SoundSource.AMBIENT, 1.0F, 0.5F);
        }
        TimeTravel.log(thief, "Broke the multiverse");
        Career.grant(thief, "multiverse");
    }

    /** Branches shoot up around everybody and doors open to nowhere. It looks worse than it is. */
    private static void unravel(MinecraftServer server) {
        boolean broken = chaos > 0;
        chaos = Math.max(0, chaos - 1);
        growing = Math.max(0, growing - 1);
        int left = Math.max(chaos, growing);
        WILD.entrySet().removeIf(wild -> {
            int age = wild.getValue() + 1;
            wild.setValue(age);
            wild.getKey().setGrowth(Math.min(100, age / 4));
            if (age > 700 || left <= 0) {
                wild.getKey().discard();
            }
            return wild.getKey().isRemoved();
        });
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (TheVoid.isIn(player) || TemPadMenu.TVA.equals(player.level().dimension())) {
                continue;
            }
            ServerLevel level = (ServerLevel) player.level();
            int beat = (left + player.getId() * 17) % 120;
            if (beat == 0 && WILD.size() < BRANCHES) {
                Vec3 root = near(level, player, 26.0 + RANDOM.nextInt(40));
                if (root != null) {
                    BranchEntity branch = new BranchEntity(ModContent.BRANCH.get(), level);
                    branch.setPos(root.x, root.y, root.z);
                    level.addFreshEntity(branch);
                    WILD.put(branch, 0);
                }
            } else if (beat == 60 && broken) {
                Vec3 at = near(level, player, 8.0 + RANDOM.nextInt(10));
                if (at != null) {
                    ArrivalPortal.open(level, at, RANDOM.nextInt(360), TvaPortalStyle.FACTORY, false);
                    level.sendParticles(ParticleTypes.REVERSE_PORTAL, at.x, at.y + 1.5, at.z, 60, 0.6, 1.2, 0.6, 0.1);
                }
            }
            if (beat % 40 == 0 && broken) {
                level.playSound(null, player.blockPosition(), SoundEvents.WARDEN_HEARTBEAT, SoundSource.AMBIENT, 2.0F, 0.5F);
            }
            if (broken && chaos % 5 == 0 && NexusEvents.state(player) == NexusEvents.CALM) {
                TvaFeedback.actionBar(player, TvaMessages.plain("heist.chaos", String.valueOf(chaos / 20))
                        .withStyle(chaos % 20 < 10 ? ChatFormatting.RED : ChatFormatting.LIGHT_PURPLE));
            }
        }
        if (broken && chaos == 0) {
            missing = 1;
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                TvaFeedback.chat(player, TvaMessages.tell("heist.calm").withStyle(ChatFormatting.GOLD));
            }
        }
    }

    /** Solid ground about this far away, or null when nothing around is loaded yet. */
    private static Vec3 near(ServerLevel level, ServerPlayer player, double far) {
        for (int tries = 0; tries < 10; tries++) {
            double angle = RANDOM.nextDouble() * Math.PI * 2.0;
            // Closer and closer, for worlds that load slowly.
            double reach = far * (1.0 - tries * 0.05);
            int x = player.getBlockX() + (int) (Math.cos(angle) * reach);
            int z = player.getBlockZ() + (int) (Math.sin(angle) * reach);
            if (!level.hasChunkAt(new BlockPos(x, 64, z))) {
                continue;
            }
            int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
            if (Math.abs(y - player.getY()) <= 40) {
                return new Vec3(x + 0.5, y, z + 0.5);
            }
        }
        return null;
    }

    /** Is everything where it should be? For the self-test. */
    static boolean isStanding(ServerLevel level) {
        return mark(level, HOME) && level.getBlockState(LOOM).is(ModContent.TEMPORAL_LOOM.get())
                && level.getBlockState(new BlockPos(-19, FLOOR + 1, 0)).isAir()
                && level.getBlockState(new BlockPos(-34, FLOOR + 1, 3)).isAir()
                && level.getBlockState(new BlockPos(EDGE, FLOOR + 1, 0)).isAir()
                && !level.getBlockState(new BlockPos(CX + 10, FLOOR, 0)).isAir()
                && holds(GANGWAY) && TvaVault.allows(level, GANGWAY);
    }
}
