package com.tvatech.util;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.List;

/**
 * Long texts in save files.
 *
 * <p>One string in a save file holds at most 65535 bytes. The game does not
 * refuse a longer one, it silently writes an empty string instead, and a whole
 * world's history is gone. So long texts are saved in pieces. Saves from
 * before 5.0.0, with everything in one string, still load.</p>
 */
public final class SavedText {

    private SavedText() {}

    /** Characters per piece. A character takes three bytes at most. */
    private static final int PIECE = 20000;

    public static void put(CompoundTag tag, String key, String text) {
        ListTag list = new ListTag();
        for (String piece : split(text)) {
            list.add(StringTag.valueOf(piece));
        }
        tag.put(key, list);
    }

    public static String get(CompoundTag tag, String key) {
        if (tag.contains(key, Tag.TAG_STRING)) {
            return tag.getString(key);
        }
        ListTag list = tag.getList(key, Tag.TAG_STRING);
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < list.size(); i++) {
            text.append(list.getString(i));
        }
        return text.toString();
    }

    private static List<String> split(String text) {
        List<String> pieces = new ArrayList<>();
        for (int at = 0; at < text.length(); at += PIECE) {
            pieces.add(text.substring(at, Math.min(text.length(), at + PIECE)));
        }
        return pieces;
    }
}
