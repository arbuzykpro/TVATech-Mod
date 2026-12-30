package com.tvatech.system;

import com.tvatech.ModContent;
import com.tvatech.TVATech;
import com.tvatech.TvaConfig;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.SpawnerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;

/**
 * Makes the world follow the clock.
 *
 * <p>The chunks around every player are copied, and compared with the live
 * world about every two seconds. Whatever differs is filed in
 * {@link TimelineHistory}, and the insides of block entities in
 * {@link TimelineObjects}. No event has to report anything, so placing,
 * mining, explosions, pistons and trees all count, on every mod loader.</p>
 *
 * <p>Changes are filed under {@link #hour}: the hour the world is showing. It
 * only moves in {@link #sync}, which files everything first. So it does not
 * matter who moves the clock, or when.</p>
 */
public final class Timeline {

    private Timeline() {}

    /** Chunks watched around a player, in every direction. */
    private static final int RADIUS = 2;
    /** Every watched chunk is compared once in this many ticks. */
    private static final int ROUND = 40;
    /** The most block entities looked at in one chunk per round. */
    private static final int SLICE = 64;

    private static final Map<ResourceKey<Level>, Map<Long, PalettedContainer<BlockState>[]>> COPIES = new HashMap<>();
    /** Chunks that came in showing another hour. Fixed on the next tick, never inside the load event. */
    private static final Map<ResourceKey<Level>, Set<Long>> PENDING = new HashMap<>();

    private static MinecraftServer running;
    private static long shown;
    private static int round;
    /** The mod itself is moving the clock, so the world has to follow. */
    private static boolean travelling;
    private static boolean applying;
    /** Test hook: behave like a world with several players in it. */
    static boolean shared;

    // ------------------------------------------------------------------
    // The clock
    // ------------------------------------------------------------------

    /** The hour the world is showing right now. */
    public static long hour(ServerLevel level) {
        start(level.getServer());
        return shown;
    }

    private static void start(MinecraftServer server) {
        if (running != server) {
            running = server;
            COPIES.clear();
            travelling = false;
            shown = WorldTime.hourIndex(server.overworld());
        }
    }

    /** Called right before the mod moves the clock on purpose. */
    static void beforeTravel(ServerLevel level) {
        start(level.getServer());
        travelling = true;
    }

    /**
     * Brings the world to the hour on the clock.
     *
     * <p>A clock that went back without the mod, like {@code /time set day}, is
     * not time travel: nobody wants to lose a base to that. The records move
     * along with it instead.</p>
     */
    public static void sync(MinecraftServer server) {
        start(server);
        long now = WorldTime.hourIndex(server.overworld());
        boolean asked = travelling && rewinds(server);
        travelling = false;
        if (now == shown || applying || !TvaConfig.timelineBlocks) {
            if (!TvaConfig.timelineBlocks) {
                shown = now;
            }
            return;
        }
        for (ServerLevel level : server.getAllLevels()) {
            sweep(level);
        }
        long old = shown;
        shown = now;
        for (ServerLevel level : server.getAllLevels()) {
            if (!follows(level)) {
                continue;
            }
            if (now < old && !asked) {
                history(level).shift(now - old);
                TimelineItems.objects(level).shift(now - old);
            } else if (now < old || history(level).newest() > old
                    || TimelineItems.objects(level).newest() > old) {
                int blocks = switchTo(level, now);
                TVATech.LOG.debug("TVA: {} shows hour {}, {} blocks changed", level.dimension(), now, blocks);
            }
        }
    }

    /**
     * Whether a trip to the past really changes the world.
     *
     * <p>Everybody on a server shares one world, so one traveller would take
     * away what all the others built. There a trip only moves the clock,
     * unless the owner allows it with {@code multiplayerRewind}.</p>
     */
    private static boolean rewinds(MinecraftServer server) {
        return TvaConfig.multiplayerRewind
                || !shared && !server.isDedicatedServer() && server.getPlayerCount() <= 1;
    }

    /**
     * Whether changes are filed here. A server that never goes back does not
     * need to, except while its world still shows an older hour.
     */
    static boolean records(ServerLevel level) {
        if (!follows(level)) {
            return false;
        }
        return TvaConfig.multiplayerRewind || !level.getServer().isDedicatedServer()
                || history(level).newest() > hour(level) || TimelineItems.objects(level).newest() > hour(level)
                || !history(level).stale().isEmpty();
    }

    /** The mod's own dimensions are outside of time. */
    private static boolean follows(ServerLevel level) {
        return TvaConfig.timelineBlocks
                && !level.dimension().location().getNamespace().equals(TVATech.MODID);
    }

    public static void tick(MinecraftServer server) {
        if (!TvaConfig.timelineBlocks) {
            return;
        }
        sync(server);
        round = (round + 1) % ROUND;
        for (ServerLevel level : server.getAllLevels()) {
            drainPendingChunks(level);
            if (records(level)) {
                watch(level);
            } else if (follows(level) && (history(level).size() > 0 || TimelineItems.objects(level).hasItems()
                    || TimelineItems.objects(level).hasContainers())) {
                // Old records would undo everything built since, if going back
                // were ever switched on again.
                history(level).clear();
                TimelineItems.objects(level).clear();
                copies(level).clear();
            }
            if (TvaConfig.timelineSweepTicks > 0 && server.getTickCount() % TvaConfig.timelineSweepTicks == 0) {
                TimelineItems.sweepItems(level);
            }
        }
    }

    // ------------------------------------------------------------------
    // Watching
    // ------------------------------------------------------------------

    static long key(int chunkX, int chunkZ) {
        return (long) chunkX << 32 | chunkZ & 0xFFFFFFFFL;
    }

    static long key(BlockPos pos) {
        return key(pos.getX() >> 4, pos.getZ() >> 4);
    }

    private static LevelChunk loaded(ServerLevel level, long key) {
        return level.getChunkSource().getChunkNow((int) (key >> 32), (int) key);
    }

    private static Map<Long, PalettedContainer<BlockState>[]> copies(ServerLevel level) {
        return COPIES.computeIfAbsent(level.dimension(), dimension -> new HashMap<>());
    }

    private static void watch(ServerLevel level) {
        Map<Long, PalettedContainer<BlockState>[]> copies = copies(level);
        if (copies.isEmpty() && level.players().isEmpty()) {
            return;
        }
        Set<Long> near = new HashSet<>();
        for (ServerPlayer player : level.players()) {
            int x = player.blockPosition().getX() >> 4;
            int z = player.blockPosition().getZ() >> 4;
            for (int dx = -RADIUS; dx <= RADIUS; dx++) {
                for (int dz = -RADIUS; dz <= RADIUS; dz++) {
                    near.add(key(x + dx, z + dz));
                }
            }
        }
        for (long key : near) {
            if (!copies.containsKey(key)) {
                copy(level, key);
            } else if (Math.floorMod(Long.hashCode(key * 31), ROUND) == round) {
                compare(level, key, false);
            }
        }
        if (round == 0) {
            for (long key : new ArrayList<>(copies.keySet())) {
                if (!near.contains(key)) {
                    compare(level, key, true);
                    copies.remove(key);
                }
            }
        }
    }

    /** Starts watching the chunk around a position. */
    static void watch(ServerLevel level, BlockPos pos) {
        if (!copies(level).containsKey(key(pos))) {
            copy(level, key(pos));
        }
    }

    @SuppressWarnings("unchecked")
    private static void copy(ServerLevel level, long key) {
        LevelChunk chunk = loaded(level, key);
        if (chunk == null || history(level).isStale(key)) {
            return;
        }
        LevelChunkSection[] sections = chunk.getSections();
        PalettedContainer<BlockState>[] copy = new PalettedContainer[sections.length];
        for (int i = 0; i < sections.length; i++) {
            copy[i] = sections[i].hasOnlyAir() ? null : sections[i].getStates().copy();
        }
        copies(level).put(key, copy);
        // Whatever changed here while nobody was near counts from now on.
        history(level).adopt(level, key, shown);
        fileInsides(level, chunk, true);
    }

    private static void compare(ServerLevel level, long key, boolean everything) {
        PalettedContainer<BlockState>[] copy = copies(level).get(key);
        LevelChunk chunk = loaded(level, key);
        if (copy == null || chunk == null) {
            copies(level).remove(key);
            return;
        }
        TimelineHistory history = history(level);
        BlockState air = Blocks.AIR.defaultBlockState();
        LevelChunkSection[] sections = chunk.getSections();
        for (int i = 0; i < sections.length; i++) {
            LevelChunkSection section = sections[i];
            PalettedContainer<BlockState> old = copy[i];
            if (old == null && section.hasOnlyAir()) {
                continue;
            }
            boolean changed = false;
            int bottom = chunk.getSectionYFromSectionIndex(i) << 4;
            for (int y = 0; y < 16; y++) {
                for (int z = 0; z < 16; z++) {
                    for (int x = 0; x < 16; x++) {
                        BlockState before = old == null ? air : old.get(x, y, z);
                        BlockState after = section.getBlockState(x, y, z);
                        if (before == after) {
                            continue;
                        }
                        changed = true;
                        if (isDoor(before) || isDoor(after)) {
                            continue;
                        }
                        long pos = BlockPos.asLong(((int) (key >> 32) << 4) + x, bottom + y, ((int) key << 4) + z);
                        // Wild crops and blinking redstone only matter once
                        // somebody really changed that spot.
                        if (before.getBlock() != after.getBlock() || history.isTracked(pos)) {
                            history.record(pos, shown, Block.getId(before), Block.getId(after));
                        }
                    }
                }
            }
            if (changed) {
                copy[i] = section.hasOnlyAir() ? null : section.getStates().copy();
            }
        }
        fileInsides(level, chunk, everything);
    }

    /** An open time door only borrows its place. */
    static boolean isDoor(BlockState state) {
        return state.is(ModContent.TIMEDOOR_FIELD.get());
    }

    /** Files what is inside chests, furnaces, signs and every other block that holds something. */
    private static void fileInsides(ServerLevel level, LevelChunk chunk, boolean everything) {
        List<BlockEntity> all = new ArrayList<>(chunk.getBlockEntities().values());
        int slices = everything ? 1 : (all.size() + SLICE - 1) / SLICE;
        int turn = slices <= 1 ? 0 : (int) (level.getGameTime() / ROUND % slices);
        for (int i = turn; i < all.size(); i += Math.max(1, slices)) {
            BlockEntity block = all.get(i);
            // A spawner counts down all the time, there is nothing to remember.
            if (!block.isRemoved() && !(block instanceof SpawnerBlockEntity)) {
                TimelineItems.objects(level).recordContainer(level, block.getBlockPos(), shown);
            }
        }
    }

    /** Files everything that changed in the watched chunks. */
    public static void sweep(ServerLevel level) {
        if (applying || !records(level)) {
            return;
        }
        for (long key : new ArrayList<>(copies(level).keySet())) {
            compare(level, key, true);
        }
    }

    // ------------------------------------------------------------------
    // Rebuilding
    // ------------------------------------------------------------------

    /**
     * Rebuilds a dimension for an hour. Chunks that are not loaded are marked,
     * and rebuilt when they come back.
     *
     * @return how many blocks were rebuilt
     */
    public static int switchTo(ServerLevel level, long hour) {
        TimelineHistory history = history(level);
        TimelineObjects objects = TimelineItems.objects(level);
        // An open chest screen would keep showing, and saving, the old insides.
        for (ServerPlayer player : level.players()) {
            if (player.containerMenu != player.inventoryMenu) {
                player.closeContainer();
            }
        }
        history.markStale(objects.chunks());
        int changed = 0;
        for (long key : history.stale()) {
            if (loaded(level, key) != null) {
                changed += settle(level, key, hour);
            }
        }
        TimelineItems.applyDropped(level, hour);
        copies(level).clear();
        for (ServerPlayer player : new ArrayList<>(level.players())) {
            if (!player.isSpectator() && !level.noCollision(player)) {
                BlockPos free = TimeTravel.nearestSafe(level, player.blockPosition());
                player.teleportTo(free.getX() + 0.5, free.getY(), free.getZ() + 0.5);
            }
        }
        return changed;
    }

    private static int settle(ServerLevel level, long key, long hour) {
        TimelineHistory history = history(level);
        boolean outer = applying;
        applying = true;
        TimelineItems.setArmed(true);
        try {
            history.settled(key);
            int changed = history.applyChunk(level, key, hour);
            return changed + TimelineItems.objects(level).applyChunk(level, key, hour);
        } finally {
            applying = outer;
            TimelineItems.setArmed(false);
            copies(level).remove(key);
        }
    }

    /** Loads and rebuilds the place somebody is about to land in, so the landing spot is a real one. */
    static void arriveAt(ServerLevel level, BlockPos pos) {
        if (!follows(level)) {
            return;
        }
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                int x = (pos.getX() >> 4) + dx;
                int z = (pos.getZ() >> 4) + dz;
                if (history(level).isStale(key(x, z))) {
                    level.getChunk(x, z);
                    settle(level, key(x, z), shown);
                }
            }
        }
    }

    /**
     * Queues a chunk that still shows another hour.
     *
     * <p>Doing the work inside the load event is a trap: the chunk is still
     * being built, and reading a block from it can hang the server.</p>
     */
    public static void onChunkLoaded(ServerLevel level, ChunkPos pos) {
        long key = key(pos.getMinBlockX() >> 4, pos.getMinBlockZ() >> 4);
        if (follows(level) && history(level).isStale(key)) {
            PENDING.computeIfAbsent(level.dimension(), dimension -> new HashSet<>()).add(key);
        }
    }

    /** Rebuilds the chunks that finished loading since the last tick. */
    public static void drainPendingChunks(ServerLevel level) {
        Set<Long> ready = PENDING.remove(level.dimension());
        if (ready == null || applying) {
            return;
        }
        for (long key : ready) {
            if (history(level).isStale(key) && loaded(level, key) != null) {
                settle(level, key, hour(level));
            }
        }
    }

    // ------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------

    /** The per-dimension history, created on first use. */
    public static TimelineHistory history(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(TimelineHistory.TYPE, TimelineHistory.STORAGE_KEY);
    }

    /** Test hook: forgets the copies, so one test cannot leak into another. */
    public static void clearPending() {
        COPIES.clear();
    }
}
