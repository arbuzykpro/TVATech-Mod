package com.tvatech.system;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.util.Base64;

/**
 * Turns inventories into short strings so they can live in the timeline's
 * JSON save file.
 *
 * <p>Item stacks carry arbitrary data - names, enchants, custom components -
 * so they are saved through vanilla's own NBT format and then Base64 encoded
 * into a JSON-safe blob. That keeps this lossless instead of trying to
 * describe an item by hand.</p>
 */
final class Nbt {

    private Nbt() {}

    /** A whole inventory (chest, barrel, shulker, ...) as one string. */
    /** Everything a block holds: items, progress, text and so on. */
    static String saveBlock(net.minecraft.server.level.ServerLevel level,
                            net.minecraft.world.level.block.entity.BlockEntity block) {
        return encode(block.saveWithFullMetadata(level.registryAccess()));
    }

    /** Puts it back. False when it was filed for another kind of block. */
    static boolean loadBlock(net.minecraft.server.level.ServerLevel level,
                             net.minecraft.world.level.block.entity.BlockEntity block, String blob) {
        CompoundTag tag = decode(blob);
        if (tag == null || !String.valueOf(net.minecraft.core.registries.BuiltInRegistries.BLOCK_ENTITY_TYPE
                .getKey(block.getType())).equals(tag.getStringOr("id", ""))) {
            return false;
        }
        block.loadWithComponents(net.minecraft.world.level.storage.TagValueInput.create(
                net.minecraft.util.ProblemReporter.DISCARDING, level.registryAccess(), tag));
        return true;
    }

    static boolean isItemList(String blob) {
        CompoundTag tag = decode(blob);
        return tag != null && !tag.contains("id");
    }

    static String saveItems(HolderLookup.Provider registries, NonNullList<ItemStack> items) {
        TagValueOutput out = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, registries);
        ContainerHelper.saveAllItems(out, items);
        return encode(out.buildResult());
    }

    /** Reads an inventory back, clearing anything not in the snapshot. */
    static void loadItems(HolderLookup.Provider registries, String blob,
                          NonNullList<ItemStack> target) {
        target.clear();
        CompoundTag tag = decode(blob);
        if (tag == null) {
            return;
        }
        ContainerHelper.loadAllItems(
                TagValueInput.create(ProblemReporter.DISCARDING, registries, tag), target);
    }

    /** A single stack as one string. */
    static String saveStack(HolderLookup.Provider registries, ItemStack stack) {
        TagValueOutput out = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, registries);
        out.store("s", ItemStack.CODEC, stack);
        return encode(out.buildResult());
    }

    static ItemStack loadStack(HolderLookup.Provider registries, String blob) {
        CompoundTag tag = decode(blob);
        if (tag == null) {
            return ItemStack.EMPTY;
        }
        return TagValueInput.create(ProblemReporter.DISCARDING, registries, tag)
                .read("s", ItemStack.CODEC)
                .orElse(ItemStack.EMPTY);
    }

    private static String encode(CompoundTag tag) {
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            try (DataOutputStream out = new DataOutputStream(bytes)) {
                NbtIo.write(tag, out);
            }
            return Base64.getEncoder().encodeToString(bytes.toByteArray());
        } catch (Exception e) {
            return "";
        }
    }

    private static CompoundTag decode(String blob) {
        if (blob == null || blob.isEmpty()) {
            return null;
        }
        try {
            byte[] raw = Base64.getDecoder().decode(blob);
            return NbtIo.read(new DataInputStream(new ByteArrayInputStream(raw)));
        } catch (Exception e) {
            return null;
        }
    }
}