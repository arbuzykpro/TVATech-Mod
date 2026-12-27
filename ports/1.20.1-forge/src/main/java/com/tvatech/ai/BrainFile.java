package com.tvatech.ai;

import java.io.BufferedOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.HashMap;
import java.util.Map;

/**
 * Turns a downloaded GGUF model into the layout {@link Kernels} wants.
 *
 * <p>The result is memory-mapped while playing, so the weights live in the
 * operating system's file cache and take nothing from the game's own heap.</p>
 */
final class BrainFile {

    static final int MAGIC = 0x54564132;
    /** Rows handled together; a quarter of this is the length of every inner loop. */
    static final int TILE = 1024;
    static final int BLOCK = 32;
    /** What bigger models use for their word list: 256 weights in 210 bytes. */
    private static final int SIX_BIT = 14;
    private static final int SIX_BIT_BYTES = 210;
    /** Comfortably more than the word list at the start of a model takes. */
    private static final int HEADER_BYTES = 24 << 20;

    private BrainFile() {}

    private record Tensor(int cols, int rows, int type, long offset) {}

    static void convert(Path gguf, Path out) throws IOException {
        Path part = out.resolveSibling(out.getFileName() + ".part");
        try (FileChannel in = FileChannel.open(gguf, StandardOpenOption.READ)) {
            // Not memory-mapped: Windows refuses to delete a file while a mapping lives.
            ByteBuffer b = read(in, 0, (int) Math.min(in.size(), HEADER_BYTES));
            if (b.getInt() != 0x46554747 || b.getInt() < 2) {
                throw new IOException("not a GGUF model");
            }
            int tensorCount = (int) b.getLong();
            int keyCount = (int) b.getLong();
            Map<String, Object> meta = new HashMap<>();
            for (int i = 0; i < keyCount; i++) {
                String key = string(b);
                meta.put(key, value(b, b.getInt()));
            }
            Map<String, Tensor> tensors = new HashMap<>();
            for (int i = 0; i < tensorCount; i++) {
                String name = string(b);
                int dims = b.getInt();
                int cols = (int) b.getLong();
                int rows = dims > 1 ? (int) b.getLong() : 1;
                tensors.put(name, new Tensor(cols, rows, b.getInt(), b.getLong()));
            }
            int align = ((Number) meta.getOrDefault("general.alignment", 32)).intValue();
            int base = (b.position() + align - 1) / align * align;

            try (DataOutputStream o = new DataOutputStream(
                    new BufferedOutputStream(Files.newOutputStream(part), 1 << 20))) {
                write(o, in, base, meta, tensors);
            }
        }
        Files.move(part, out, StandardCopyOption.REPLACE_EXISTING);
    }

    private static void write(DataOutputStream o, FileChannel in, int base, Map<String, Object> meta,
                              Map<String, Tensor> tensors) throws IOException {
        String arch = (String) meta.get("general.architecture");
        boolean qwen = arch.equals("qwen2");
        if (!qwen && !arch.equals("llama")) {
            throw new IOException("unsupported model type " + arch);
        }
        String[] tokens = (String[]) meta.get("tokenizer.ggml.tokens");
        String[] merges = (String[]) meta.get("tokenizer.ggml.merges");
        int layers = number(meta, arch + ".block_count").intValue();
        int heads = number(meta, arch + ".attention.head_count").intValue();
        o.writeInt(MAGIC);
        o.writeBoolean(qwen);
        o.writeInt(layers);
        o.writeInt(heads);
        o.writeInt(number(meta, arch + ".attention.head_count_kv").intValue());
        o.writeInt(number(meta, arch + ".embedding_length").intValue());
        o.writeInt(number(meta, arch + ".feed_forward_length").intValue());
        o.writeFloat(number(meta, arch + ".rope.freq_base").floatValue());
        o.writeFloat(number(meta, arch + ".attention.layer_norm_rms_epsilon").floatValue());
        o.writeInt(tokens.length);
        for (String token : tokens) {
            writeString(o, token);
        }
        o.writeInt(merges.length);
        for (String merge : merges) {
            writeString(o, merge);
        }
        while (o.size() % 64 != 0) {
            o.writeByte(0);
        }
        matrix(o, in, base, tensors.get("token_embd.weight"));
        vector(o, in, base, tensors.get("output_norm.weight"));
        for (int l = 0; l < layers; l++) {
            String p = "blk." + l + ".";
            vector(o, in, base, tensors.get(p + "attn_norm.weight"));
            vector(o, in, base, tensors.get(p + "ffn_norm.weight"));
            for (String name : new String[]{"attn_q", "attn_k", "attn_v"}) {
                matrix(o, in, base, tensors.get(p + name + ".weight"));
                if (qwen) {
                    vector(o, in, base, tensors.get(p + name + ".bias"));
                }
            }
            for (String name : new String[]{"attn_output", "ffn_gate", "ffn_up", "ffn_down"}) {
                matrix(o, in, base, tensors.get(p + name + ".weight"));
            }
        }
    }

    private static void vector(DataOutputStream o, FileChannel in, int base, Tensor t) throws IOException {
        if (t.type() != 0) {
            throw new IOException("expected plain floats");
        }
        ByteBuffer out = ByteBuffer.allocate(t.cols() * 4).order(ByteOrder.LITTLE_ENDIAN);
        out.put(read(in, base + t.offset(), t.cols() * 4));
        o.write(out.array());
    }

    /**
     * One tile at a time: for every 32 columns, the packed weights, then a scale
     * per row, then (if the model has them) what to add per row.
     */
    private static void matrix(DataOutputStream o, FileChannel in, int base, Tensor t) throws IOException {
        int blocks = t.cols() / BLOCK;
        int rowBytes = t.type() == SIX_BIT ? t.cols() / 256 * SIX_BIT_BYTES
                : blocks * (t.type() == 2 ? 18 : t.type() == 3 ? 20 : 34);
        byte[][] nibbles = new byte[TILE][t.cols()];
        float[][] scales = new float[TILE][blocks];
        float[][] lows = new float[TILE][blocks];
        boolean shifted = t.type() != 2;
        o.writeInt(shifted ? 1 : 0);
        for (int top = 0; top < t.rows(); top += TILE) {
            int rows = Math.min(TILE, t.rows() - top);
            if (rows % 4 != 0) {
                throw new IOException("odd matrix shape");
            }
            ByteBuffer b = read(in, base + t.offset() + (long) top * rowBytes, rows * rowBytes);
            for (int r = 0; r < rows; r++) {
                row(b, t, r, nibbles[r], scales[r], lows[r]);
            }
            int quarter = rows / 4;
            ByteBuffer out = ByteBuffer.allocate(blocks * blockBytes(rows, shifted))
                    .order(ByteOrder.LITTLE_ENDIAN);
            for (int k = 0; k < blocks; k++) {
                for (int c = k * BLOCK; c < (k + 1) * BLOCK; c++) {
                    for (int r = 0; r < quarter; r++) {
                        out.putShort((short) (nibbles[r][c] | nibbles[r + quarter][c] << 4
                                | nibbles[r + 2 * quarter][c] << 8 | (nibbles[r + 3 * quarter][c] - 8) << 12));
                    }
                }
                for (int r = 0; r < rows; r++) {
                    out.putFloat(scales[r][k]);
                }
                for (int r = 0; shifted && r < rows; r++) {
                    out.putFloat(lows[r][k]);
                }
            }
            o.write(out.array());
        }
    }

    private static ByteBuffer read(FileChannel in, long from, int length) throws IOException {
        ByteBuffer b = ByteBuffer.allocate(length).order(ByteOrder.LITTLE_ENDIAN);
        while (b.hasRemaining()) {
            if (in.read(b, from + b.position()) < 0) {
                throw new IOException("model file is cut short");
            }
        }
        return b.flip();
    }

    static int blockBytes(int rows, boolean shifted) {
        return BLOCK * (rows / 4) * 2 + rows * (shifted ? 8 : 4);
    }

    private static void row(ByteBuffer b, Tensor t, int row, byte[] nibbles, float[] scales,
                            float[] lows) throws IOException {
        int blocks = t.cols() / BLOCK;
        if (t.type() == SIX_BIT) {
            sixBitRow(b, t.cols(), row, nibbles, scales, lows);
            return;
        }
        for (int k = 0; k < blocks; k++) {
            int c = k * BLOCK;
            if (t.type() == 2) {
                int at = (row * blocks + k) * 18;
                scales[k] = half(b.getShort(at));
                for (int i = 0; i < 16; i++) {
                    int two = b.get(at + 2 + i);
                    nibbles[c + i] = (byte) (two & 15);
                    nibbles[c + i + 16] = (byte) (two >> 4 & 15);
                }
            } else if (t.type() == 3) {
                int at = (row * blocks + k) * 20;
                scales[k] = half(b.getShort(at));
                lows[k] = half(b.getShort(at + 2)) + 8.0F * scales[k];
                for (int i = 0; i < 16; i++) {
                    int two = b.get(at + 4 + i);
                    nibbles[c + i] = (byte) (two & 15);
                    nibbles[c + i + 16] = (byte) (two >> 4 & 15);
                }
            } else if (t.type() == 8) {
                int at = (row * blocks + k) * 34;
                float scale = half(b.getShort(at));
                int min = 127;
                int max = -128;
                for (int i = 0; i < BLOCK; i++) {
                    min = Math.min(min, b.get(at + 2 + i));
                    max = Math.max(max, b.get(at + 2 + i));
                }
                float step = Math.max(1, max - min) / 15.0F;
                scales[k] = step * scale;
                lows[k] = (min + 8.0F * step) * scale;
                for (int i = 0; i < BLOCK; i++) {
                    nibbles[c + i] = (byte) Math.round((b.get(at + 2 + i) - min) / step);
                }
            } else {
                throw new IOException("unsupported weight format " + t.type());
            }
        }
    }

    /** Unpacks the six-bit weights and rounds each 32 of them to four bits. */
    private static void sixBitRow(ByteBuffer b, int cols, int row, byte[] nibbles, float[] scales, float[] lows) {
        float[] w = new float[256];
        for (int s = 0; s < cols / 256; s++) {
            int at = (row * (cols / 256) + s) * SIX_BIT_BYTES;
            float scale = half(b.getShort(at + 208));
            for (int i = 0; i < 256; i++) {
                int half = i / 128;
                int part = i % 128 / 32;
                int l = i % 32;
                int low = b.get(at + half * 64 + part % 2 * 32 + l) >> (part / 2 * 4) & 15;
                int high = b.get(at + 128 + half * 32 + l) >> (part * 2) & 3;
                w[i] = scale * b.get(at + 192 + i / 16) * ((low | high << 4) - 32);
            }
            for (int k = 0; k < 256 / BLOCK; k++) {
                float min = Float.MAX_VALUE;
                float max = -Float.MAX_VALUE;
                for (int i = k * BLOCK; i < (k + 1) * BLOCK; i++) {
                    min = Math.min(min, w[i]);
                    max = Math.max(max, w[i]);
                }
                float step = max > min ? (max - min) / 15.0F : 1.0F;
                int block = s * (256 / BLOCK) + k;
                scales[block] = step;
                lows[block] = min + 8.0F * step;
                for (int i = 0; i < BLOCK; i++) {
                    nibbles[block * BLOCK + i] = (byte) Math.round((w[k * BLOCK + i] - min) / step);
                }
            }
        }
    }

    private static Number number(Map<String, Object> meta, String key) throws IOException {
        if (meta.get(key) instanceof Number n) {
            return n;
        }
        throw new IOException("model is missing " + key);
    }

    private static void writeString(DataOutputStream o, String s) throws IOException {
        byte[] bytes = s.getBytes(StandardCharsets.UTF_8);
        o.writeShort(bytes.length);
        o.write(bytes);
    }

    private static String string(ByteBuffer b) {
        byte[] bytes = new byte[(int) b.getLong()];
        b.get(bytes);
        return new String(bytes, StandardCharsets.UTF_8);
    }

    private static Object value(ByteBuffer b, int type) throws IOException {
        return switch (type) {
            case 0, 1, 7 -> (int) b.get();
            case 2, 3 -> (int) b.getShort();
            case 4, 5 -> b.getInt();
            case 6 -> b.getFloat();
            case 8 -> string(b);
            case 9 -> {
                int item = b.getInt();
                int count = (int) b.getLong();
                String[] strings = new String[item == 8 ? count : 0];
                for (int i = 0; i < count; i++) {
                    Object v = value(b, item);
                    if (item == 8) {
                        strings[i] = (String) v;
                    }
                }
                yield strings;
            }
            case 10, 11 -> b.getLong();
            case 12 -> b.getDouble();
            default -> throw new IOException("unknown GGUF value " + type);
        };
    }

    /** A 16-bit float. Java 17, which this Minecraft version runs on, cannot read them by itself. */
    private static float half(short bits) {
        int sign = (bits & 0x8000) << 16;
        int exponent = bits >> 10 & 31;
        int fraction = bits & 1023;
        if (exponent == 0) {
            float tiny = fraction / 16777216.0F;
            return sign == 0 ? tiny : -tiny;
        }
        return Float.intBitsToFloat(sign | (exponent == 31 ? 255 : exponent + 112) << 23 | fraction << 13);
    }
}
