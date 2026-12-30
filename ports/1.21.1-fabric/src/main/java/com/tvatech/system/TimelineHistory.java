package com.tvatech.system;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.nbt.CompoundTag;
import com.tvatech.TvaConfig;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Remembers how the world looked at every hour of the timeline.
 *
 * <p>Time travel is only fun if the past is actually there. Every block the
 * player changes is filed as one change record - {@code (hour, before, after)} -
 * and the world is rebuilt for an hour by replaying those records:</p>
 *
 * <ul>
 *   <li>The newest change on or before the hour you arrive on wins.</li>
 *   <li>If the moment predates every record for that spot, the block goes back to
 *       what it was <i>before</i> the first recorded change - which is how a
 *       build you knock down at 2 pm comes back when you drop to 10 am.</li>
 * </ul>
 *
 * <p>Only positions somebody actually changed are stored, so the cost is
 * proportional to what you built, not to the size of the world. Block states
 * are kept as their registry id (a single int), which makes the save file tiny.</p>
 */
public final class TimelineHistory extends SavedData {

    public TimelineHistory() {
    }

    public static final SavedData.Factory<TimelineHistory> TYPE = new SavedData.Factory<>(
            TimelineHistory::new,
            (tag, registries) -> TimelineHistory.fromJson(com.tvatech.util.SavedText.get(tag, "data")),
            DataFixTypes.LEVEL);

    public static final String STORAGE_KEY = "tvatech_timeline_hourly";

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        com.tvatech.util.SavedText.put(tag, "data", toJson());
        return tag;
    }

    // ------------------------------------------------------------------
    // Storage
    // ------------------------------------------------------------------

    /**
     * One position's history: parallel arrays of hour, state-before and
     * state-after, kept sorted by hour and with at most one entry per hour.
     */
    private static final class Changes {
        long[] hours = new long[2];
        int[] before = new int[2];
        int[] after = new int[2];
        int size;

        void add(long hour, int from, int to) {
            // Same hour as the newest entry: that hour's final state replaces it.
            if (size > 0 && hours[size - 1] == hour) {
                after[size - 1] = to;
                return;
            }
            if (size == hours.length) {
                grow();
            }
            // Keep sorted: recordings normally arrive in order, but a jump can
            // interleave them.
            int at = size;
            while (at > 0 && hours[at - 1] > hour) {
                at--;
            }
            for (int i = size; i > at; i--) {
                hours[i] = hours[i - 1];
                before[i] = before[i - 1];
                after[i] = after[i - 1];
            }
            hours[at] = hour;
            before[at] = from;
            after[at] = to;
            size++;
            if (size > 72) {
                thin();
            }
        }

        /** Keeps every hour of the last days, and only the last one of each older day. */
        private void thin() {
            long lastDay = Math.floorDiv(hours[size - 1], 24L);
            int kept = 1;
            for (int i = 1; i < size; i++) {
                long day = Math.floorDiv(hours[i], 24L);
                if (lastDay - day >= 2 && i + 1 < size && Math.floorDiv(hours[i + 1], 24L) == day) {
                    continue;
                }
                hours[kept] = hours[i];
                before[kept] = before[i];
                after[kept++] = after[i];
            }
            size = kept;
        }

        private void grow() {
            int bigger = hours.length * 2;
            hours = java.util.Arrays.copyOf(hours, bigger);
            before = java.util.Arrays.copyOf(before, bigger);
            after = java.util.Arrays.copyOf(after, bigger);
        }

        /** The state to show at {@code hour}, or -1 when nothing is known. */
        int resolve(long hour) {
            if (size == 0) {
                return -1;
            }
            int newest = -1;
            for (int i = 0; i < size; i++) {
                if (hours[i] <= hour) {
                    newest = i;
                } else {
                    break;
                }
            }
            // Before anything was recorded by then, the spot held whatever
            // it held before the very first change.
            return newest < 0 ? before[0] : after[newest];
        }
    }

    private final Map<Long, Changes> changes = new HashMap<>();
    /** Positions grouped by chunk, so loading a chunk only walks its own blocks. */
    private final Map<Long, List<Long>> byChunk = new HashMap<>();
    /** Chunks whose saved blocks belong to another hour. */
    private final java.util.Set<Long> stale = new java.util.HashSet<>();
    private long newest = Long.MIN_VALUE;
    /** Guards against a runaway world eating all memory. */
    private boolean full;

    public int size() {
        return changes.size();
    }

    private void index(BlockPos pos) {
        byChunk.computeIfAbsent(Timeline.key(pos), key -> new ArrayList<>()).add(pos.asLong());
    }

    public boolean isFull() {
        return full;
    }

    /** Files one change. A no-op when the hour already shows that state. */
    public void record(long posKey, long hour, int fromState, int toState) {
        if (fromState == toState) {
            return;
        }
        Changes entry = changes.get(posKey);
        if (entry == null) {
            if (TvaConfig.timelineMaxEntries > 0 && changes.size() >= TvaConfig.timelineMaxEntries) {
                full = true;
                return;
            }
            entry = new Changes();
            changes.put(posKey, entry);
            index(BlockPos.of(posKey));
        }
        entry.add(hour, fromState, toState);
        newest = Math.max(newest, hour);
        setDirty();
    }

    /** The state this position shows on {@code hour}, or -1 if never touched. */
    public int resolve(long posKey, long hour) {
        Changes entry = changes.get(posKey);
        return entry == null ? -1 : entry.resolve(hour);
    }

    public boolean isTracked(long posKey) {
        return changes.containsKey(posKey);
    }

    // ------------------------------------------------------------------
    // Applying the timeline to the world
    // ------------------------------------------------------------------

    void clear() {
        changes.clear();
        byChunk.clear();
        stale.clear();
        newest = Long.MIN_VALUE;
        full = false;
        setDirty();
    }

    /** The newest hour anything is filed under. */
    long newest() {
        return newest;
    }

    /** Moves every record, for when the clock was set back without time travel. */
    void shift(long hours) {
        for (Changes entry : changes.values()) {
            for (int i = 0; i < entry.size; i++) {
                entry.hours[i] += hours;
            }
        }
        newest = newest == Long.MIN_VALUE ? newest : newest + hours;
        setDirty();
    }

    void markStale(java.util.Collection<Long> more) {
        stale.addAll(byChunk.keySet());
        stale.addAll(more);
        setDirty();
    }

    List<Long> stale() {
        return new ArrayList<>(stale);
    }

    boolean isStale(long chunk) {
        return stale.contains(chunk);
    }

    void settled(long chunk) {
        stale.remove(chunk);
        setDirty();
    }

    /** Files the known blocks of a chunk that changed while nobody watched. */
    void adopt(ServerLevel level, long chunk, long hour) {
        for (Long key : byChunk.getOrDefault(chunk, List.of())) {
            BlockState live = level.getBlockState(BlockPos.of(key));
            int known = changes.get(key).resolve(hour);
            if (known >= 0 && known != Block.getId(live) && !Timeline.isDoor(live)) {
                record(key, hour, known, Block.getId(live));
            }
        }
    }

    /** Rebuilds one loaded chunk as it was at {@code hour}. */
    int applyChunk(ServerLevel level, long chunk, long hour) {
        int changed = 0;
        for (Long key : byChunk.getOrDefault(chunk, List.of())) {
            if (applyOne(level, BlockPos.of(key), changes.get(key).resolve(hour))) {
                changed++;
            }
        }
        return changed;
    }

    private static boolean applyOne(ServerLevel level, BlockPos pos, int stateId) {
        if (stateId < 0) {
            return false;
        }
        BlockState wanted = Block.stateById(stateId);
        BlockState live = level.getBlockState(pos);
        if (live == wanted || Timeline.isDoor(live)) {
            return false;
        }
        if (live.getBlock() != wanted.getBlock()) {
            // Gone before the block is, so it cannot spill what it holds.
            level.removeBlockEntity(pos);
        }
        // Every changed neighbour has its own record, so nothing may react or
        // drop while the world is only half rebuilt.
        level.setBlock(pos, wanted, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS, 0);
        return true;
    }


    /** Test helper: how many positions are tracked inside a radius of a point. */
    public int trackedNear(BlockPos centre, int radius) {
        long r2 = (long) radius * radius;
        int count = 0;
        for (Long key : changes.keySet()) {
            BlockPos pos = BlockPos.of(key);
            long dx = pos.getX() - centre.getX();
            long dy = pos.getY() - centre.getY();
            long dz = pos.getZ() - centre.getZ();
            if (dx * dx + dy * dy + dz * dz <= r2) {
                count++;
            }
        }
        return count;
    }

    // ------------------------------------------------------------------
    // Saving
    // ------------------------------------------------------------------

    /**
     * Compact JSON. {@code p} names the block states, because their numbers
     * change whenever a mod is added. {@code c} has one line per block: x, y, z
     * and the records, as hour, state before, state after.
     */
    public String toJson() {
        com.google.gson.JsonObject root = new com.google.gson.JsonObject();
        JsonArray names = new JsonArray();
        Map<Integer, Integer> known = new HashMap<>();
        java.util.function.IntUnaryOperator name = id -> known.computeIfAbsent(id, key -> {
            names.add(net.minecraft.commands.arguments.blocks.BlockStateParser.serialize(Block.stateById(key)));
            return names.size() - 1;
        });
        JsonArray list = new JsonArray();
        List<Map.Entry<Long, Changes>> entries = new ArrayList<>(changes.entrySet());
        for (Map.Entry<Long, Changes> entry : entries) {
            BlockPos pos = BlockPos.of(entry.getKey());
            Changes value = entry.getValue();
            JsonArray line = new JsonArray();
            line.add(pos.getX());
            line.add(pos.getY());
            line.add(pos.getZ());
            JsonArray records = new JsonArray();
            for (int i = 0; i < value.size; i++) {
                JsonArray record = new JsonArray();
                record.add(value.hours[i]);
                record.add(name.applyAsInt(value.before[i]));
                record.add(name.applyAsInt(value.after[i]));
                records.add(record);
            }
            line.add(records);
            list.add(line);
        }
        root.add("p", names);
        root.add("c", list);
        JsonArray waiting = new JsonArray();
        stale.forEach(waiting::add);
        root.add("s", waiting);
        return root.toString();
    }

    public static TimelineHistory fromJson(String json) {
        TimelineHistory history = new TimelineHistory();
        if (json == null || json.isBlank()) {
            return history;
        }
        try {
            JsonElement root = JsonParser.parseString(json);
            // Before 6.0.3 this was a bare list with state numbers in it.
            List<Integer> names = new ArrayList<>();
            JsonArray lines;
            if (root.isJsonArray()) {
                lines = root.getAsJsonArray();
            } else {
                for (JsonElement element : root.getAsJsonObject().getAsJsonArray("p")) {
                    names.add(stateId(element.getAsString()));
                }
                lines = root.getAsJsonObject().getAsJsonArray("c");
                for (JsonElement element : root.getAsJsonObject().getAsJsonArray("s")) {
                    history.stale.add(element.getAsLong());
                }
            }
            for (JsonElement lineElement : lines) {
                JsonArray line = lineElement.getAsJsonArray();
                if (line.size() < 4) {
                    continue;
                }
                BlockPos pos = new BlockPos(line.get(0).getAsInt(), line.get(1).getAsInt(),
                        line.get(2).getAsInt());
                Changes entry = new Changes();
                for (JsonElement recordElement : line.get(3).getAsJsonArray()) {
                    JsonArray record = recordElement.getAsJsonArray();
                    if (record.size() < 3) {
                        continue;
                    }
                    int from = record.get(1).getAsInt();
                    int to = record.get(2).getAsInt();
                    entry.add(record.get(0).getAsLong(), root.isJsonArray() ? from : names.get(from),
                            root.isJsonArray() ? to : names.get(to));
                    history.newest = Math.max(history.newest, record.get(0).getAsLong());
                }
                if (entry.size > 0) {
                    history.changes.put(pos.asLong(), entry);
                    history.index(pos);
                }
            }
        } catch (RuntimeException e) {
            // A corrupt save must not stop the world from loading.
            com.tvatech.TVATech.LOG.warn("TVA: could not read the block timeline, starting empty", e);
        }
        return history;
    }

    /** The number of a named block state, or -1 when its mod is gone. */
    private static int stateId(String name) {
        try {
            return Block.getId(net.minecraft.commands.arguments.blocks.BlockStateParser.parseForBlock(
                    net.minecraft.core.registries.BuiltInRegistries.BLOCK.asLookup(), name, false).blockState());
        } catch (com.mojang.brigadier.exceptions.CommandSyntaxException unknown) {
            return -1;
        }
    }

    /** Heightmap helper kept for callers that want the surface of a column. */
    public static BlockPos surface(ServerLevel level, int x, int z) {
        return new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z), z);
    }
}
