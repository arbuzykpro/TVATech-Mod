package com.tvatech.util;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.TagParser;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.WeakHashMap;

/**
 * Small NBT helpers.
 *
 * <p>Two storage areas are used:</p>
 * <ul>
 *   <li><b>Item stacks</b> - via the stack's plain NBT tag, so charge / pinned
 *       coordinates survive crafting, dropping and re-picking up.</li>
 *   <li><b>Entities</b> - a bag of NBT serialised into one of the entity's
 *       persistent tag strings (the same list {@code /team ...} style tags live
 *       in), which is written to the entity's save file automatically. The bag
 *       is kept parsed in a cache while the entity is loaded and flushed back
 *       into its tag string once per server tick, so every reader below keeps
 *       the same shape as the other ports.</li>
 * </ul>
 */
public final class TvaData {

    private TvaData() {}

    public static final String VARIANT_KEY = "tva_variant";
    public static final String FROZEN_UNTIL = "tva_frozen_until";
    public static final String FROZEN_BY = "tva_frozen_by";
    public static final String TIMELINE = "tva_timeline";
    public static final String ANCHOR = "tva_anchor";

    /** The entity tag string that carries the bag: prefix + SNBT. */
    private static final String BAG_PREFIX = "tvatech_bag:";

    /** Parsed bags for loaded entities, flushed once per server tick. */
    private static final WeakHashMap<Entity, CompoundTag> BAGS = new WeakHashMap<>();

    // ---------------- item stacks ----------------

    public static CompoundTag read(ItemStack stack) {
        return stack.hasTag() ? stack.getTag() : new CompoundTag();
    }

    public static void write(ItemStack stack, CompoundTag tag) {
        stack.setTag(tag);
    }

    public static int getInt(ItemStack stack, String key, int fallback) {
        return read(stack).getInt(key);
    }

    public static long getLong(ItemStack stack, String key, long fallback) {
        return read(stack).getLong(key);
    }

    public static void setInt(ItemStack stack, String key, int value) {
        CompoundTag tag = stack.getOrCreateTag();
        tag.putInt(key, value);
    }

    public static void setLong(ItemStack stack, String key, long value) {
        CompoundTag tag = stack.getOrCreateTag();
        tag.putLong(key, value);
    }

    public static boolean getBoolean(ItemStack stack, String key) {
        return read(stack).getBoolean(key);
    }

    public static void setBoolean(ItemStack stack, String key, boolean value) {
        CompoundTag tag = stack.getOrCreateTag();
        tag.putBoolean(key, value);
    }

    public static String getString(ItemStack stack, String key) {
        return read(stack).getString(key);
    }

    public static void setString(ItemStack stack, String key, String value) {
        CompoundTag tag = stack.getOrCreateTag();
        tag.putString(key, value);
    }

    public static int[] getIntArray(ItemStack stack, String key) {
        return read(stack).getIntArray(key);
    }

    public static void setIntArray(ItemStack stack, String key, int[] value) {
        CompoundTag tag = stack.getOrCreateTag();
        tag.putIntArray(key, value);
    }

    public static void remove(ItemStack stack, String key) {
        CompoundTag tag = stack.getOrCreateTag();
        tag.remove(key);
    }

    // ---------------- entities ----------------

    /**
     * The mutable, saved data bag for an entity.
     *
     * <p>Parsed out of the entity's persistent tag set the first time it is
     * asked for on this server run; mutated copies get flushed back into the
     * tag set by {@link #flushAll()} once per server tick, so the bag survives
     * world saves exactly like the rest of the entity's data.</p>
     */
    public static CompoundTag data(Entity entity) {
        CompoundTag bag = BAGS.get(entity);
        if (bag != null) {
            return bag;
        }
        for (String stored : entity.getTags()) {
            if (stored.startsWith(BAG_PREFIX)) {
                try {
                    bag = TagParser.parseTag(stored.substring(BAG_PREFIX.length()));
                    break;
                } catch (Exception ignored) {
                    // A corrupted bag is not worth crashing the server over.
                }
            }
        }
        if (bag == null) {
            bag = new CompoundTag();
        }
        BAGS.put(entity, bag);
        return bag;
    }

    /** Writes every cached bag back into its entity's persistent tag set. */
    public static void flushAll() {
        if (BAGS.isEmpty()) {
            return;
        }
        for (Entity entity : new ArrayList<>(BAGS.keySet())) {
            flush(entity);
        }
    }

    private static void flush(Entity entity) {
        CompoundTag bag = BAGS.get(entity);
        if (bag == null) {
            return;
        }
        String snbt = bag.getAsString();
        String want = BAG_PREFIX + snbt;
        // Replace the old bag string (if any) with the current one.
        List<String> drops = new ArrayList<>();
        for (String stored : entity.getTags()) {
            if (stored.startsWith(BAG_PREFIX) && !stored.equals(want)) {
                drops.add(stored);
            }
        }
        for (String drop : drops) {
            entity.removeTag(drop);
        }
        if (!entity.getTags().contains(want)) {
            entity.addTag(want);
        }
    }

    public static int variantOf(Entity entity) {
        return data(entity).getInt(VARIANT_KEY);
    }

    public static void setVariant(Entity entity, int variant) {
        data(entity).putInt(VARIANT_KEY, variant);
    }

    /** Frozen entities remember until when (in level game time) they stay locked. */
    public static int frozenUntil(Entity entity) {
        return data(entity).getInt(FROZEN_UNTIL);
    }

    public static void setFrozenUntil(Entity entity, int tick) {
        data(entity).putInt(FROZEN_UNTIL, tick);
    }

    public static long frozenBy(Entity entity) {
        return data(entity).getLong(FROZEN_BY);
    }

    public static void setFrozenBy(Entity entity, long uuid) {
        data(entity).putLong(FROZEN_BY, uuid);
    }

    // ---------------- player records ----------------

    /** Timeline log: newest first. */
    public static List<String> timeline(Entity entity) {
        List<String> out = new ArrayList<>();
        ListTag list = data(entity).getList(TIMELINE, 10);
        for (var tag : list) {
            if (tag instanceof CompoundTag entry) {
                out.add(entry.getString("t"));
            }
        }
        return out;
    }

    public static void pushTimeline(Entity entity, String line, int maxEntries) {
        CompoundTag entry = new CompoundTag();
        entry.putString("t", line);

        CompoundTag tag = data(entity);
        ListTag list = tag.getList(TIMELINE, 10);
        list.add(entry);
        while (list.size() > Math.max(1, maxEntries)) {
            list.remove(list.size() - 1);
        }
        tag.put(TIMELINE, list);
    }

    /** Records the world position a pruned player should return to. */
    public static void setAnchor(Entity player, String dimension, int x, int y, int z) {
        CompoundTag tag = new CompoundTag();
        tag.putString("dim", dimension);
        tag.putInt("x", x);
        tag.putInt("y", y);
        tag.putInt("z", z);
        data(player).put(ANCHOR, tag);
    }

    public static CompoundTag anchor(Entity player) {
        CompoundTag tag = data(player).getCompound(ANCHOR);
        return tag.isEmpty() ? null : tag;
    }

    public static void clearAnchor(Entity player) {
        data(player).remove(ANCHOR);
    }

    // ---------------- one-shot feature flags ----------------

    /** Did this entity already receive a one-time feature (like Miss Minutes)? */
    public static boolean flag(Entity entity, String key) {
        return data(entity).getBoolean(key);
    }

    public static void setFlag(Entity entity, String key) {
        data(entity).putBoolean(key, true);
    }

    // ---------------- time collar ----------------

    public static final String COLLAR_HI = "tva_collar_hi";
    public static final String COLLAR_LO = "tva_collar_lo";

    /**
     * The UUID (as two halves) of whoever clamped a collar on this creature,
     * or {@code null} when it wears none.
     */
    public static java.util.UUID collarPlacer(Entity entity) {
        CompoundTag tag = data(entity);
        if (!tag.contains(COLLAR_HI)) {
            return null;
        }
        return new java.util.UUID(tag.getLong(COLLAR_HI), tag.getLong(COLLAR_LO));
    }

    /** Cues a collar onto this creature, remembering who put it there. */
    public static void setCollar(Entity entity, java.util.UUID placer) {
        CompoundTag tag = data(entity);
        tag.putLong(COLLAR_HI, placer.getMostSignificantBits());
        tag.putLong(COLLAR_LO, placer.getLeastSignificantBits());
    }

    /** Takes a collar back off - the creature forgets who held it. */
    public static void clearCollar(Entity entity) {
        data(entity).remove(COLLAR_HI);
        data(entity).remove(COLLAR_LO);
    }
}
