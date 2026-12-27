package com.tvatech.ai;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** GPT-2 style byte-pair encoding, which both supported model families use. */
final class Tokenizer {

    private static final Pattern WORDS = Pattern.compile(
            "(?i:'s|'t|'re|'ve|'m|'ll|'d)|[^\\r\\n\\p{L}\\p{N}]?\\p{L}+|\\p{N}| ?[^\\s\\p{L}\\p{N}]+[\\r\\n]*"
                    + "|\\s*[\\r\\n]+|\\s+(?!\\S)|\\s+");

    private final String[] tokens;
    private final Map<String, Integer> ids;
    private final Map<String, Integer> ranks;
    private final char[] byteToChar = new char[256];
    private final Map<Character, Integer> charToByte = new HashMap<>();

    Tokenizer(String[] tokens, String[] merges) {
        this.tokens = tokens;
        this.ids = new HashMap<>(tokens.length * 2);
        for (int i = 0; i < tokens.length; i++) {
            ids.put(tokens[i], i);
        }
        this.ranks = new HashMap<>(merges.length * 2);
        for (int i = 0; i < merges.length; i++) {
            ranks.put(merges[i], i);
        }
        int next = 256;
        for (int i = 0; i < 256; i++) {
            boolean printable = i >= '!' && i <= '~' || i >= 0xA1 && i <= 0xAC || i >= 0xAE;
            byteToChar[i] = (char) (printable ? i : next++);
            charToByte.put(byteToChar[i], i);
        }
    }

    int id(String token) {
        return ids.getOrDefault(token, -1);
    }

    void encode(String text, List<Integer> out) {
        Matcher words = WORDS.matcher(text);
        while (words.find()) {
            List<String> parts = new ArrayList<>();
            for (byte b : words.group().getBytes(StandardCharsets.UTF_8)) {
                parts.add(String.valueOf(byteToChar[b & 255]));
            }
            while (parts.size() > 1) {
                int best = Integer.MAX_VALUE;
                int at = -1;
                for (int i = 0; i < parts.size() - 1; i++) {
                    Integer rank = ranks.get(parts.get(i) + " " + parts.get(i + 1));
                    if (rank != null && rank < best) {
                        best = rank;
                        at = i;
                    }
                }
                if (at < 0) {
                    break;
                }
                parts.set(at, parts.get(at) + parts.remove(at + 1));
            }
            for (String part : parts) {
                Integer id = ids.get(part);
                if (id != null) {
                    out.add(id);
                }
            }
        }
    }

    void decode(int id, ByteArrayOutputStream out) {
        for (char c : tokens[id].toCharArray()) {
            Integer b = charToByte.get(c);
            if (b != null) {
                out.write(b);
            }
        }
    }
}
