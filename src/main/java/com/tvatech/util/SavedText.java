package com.tvatech.util;

import com.mojang.datafixers.util.Either;
import com.mojang.serialization.Codec;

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

    public static final Codec<String> CODEC = Codec.either(Codec.STRING, Codec.STRING.listOf()).xmap(
            saved -> saved.map(text -> text, pieces -> String.join("", pieces)),
            text -> text.length() <= PIECE ? Either.left(text) : Either.right(split(text)));

    private static List<String> split(String text) {
        List<String> pieces = new ArrayList<>();
        for (int at = 0; at < text.length(); at += PIECE) {
            pieces.add(text.substring(at, Math.min(text.length(), at + PIECE)));
        }
        return pieces;
    }
}
