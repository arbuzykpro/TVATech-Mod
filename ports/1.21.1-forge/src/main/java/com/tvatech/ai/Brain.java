package com.tvatech.ai;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.MappedByteBuffer;
import java.nio.ShortBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import java.util.function.IntConsumer;

/**
 * A small language model running on the processor, in plain Java.
 *
 * <p>Not thread safe: one conversation, one caller. What has already been read
 * stays in memory, so each new line only costs its own words.</p>
 */
public final class Brain implements AutoCloseable {

    /** Longest conversation it can hold, in tokens (about three quarters of a word each). */
    public static final int CONTEXT = 768;
    private static final int BATCH = 16;
    private static final int RECENT_LINES = 7;

    /** A 4-bit matrix inside the mapped file. */
    private record Matrix(int start, int cols, int rows, boolean shifted) {}

    private static final class Layer {
        float[] attnNorm;
        float[] ffnNorm;
        Matrix q;
        Matrix k;
        Matrix v;
        float[] qBias;
        float[] kBias;
        float[] vBias;
        Matrix out;
        Matrix gate;
        Matrix up;
        Matrix down;
        /** [kv head * head size + i][position], so scoring runs along positions. */
        float[][] keys;
        /** [kv head][position][i]. */
        float[][][] values;
    }

    /** Scratch space, one per worker. */
    private static final class Scratch {
        final short[][] cols = new short[BrainFile.BLOCK][BrainFile.TILE / 4];
        final short[][] acc = new short[4][BrainFile.TILE / 4];
        final float[] accF = new float[BrainFile.TILE / 4];
        final float[][] scales = new float[4][BrainFile.TILE / 4];
        final float[][][] sums = new float[BATCH][4][BrainFile.TILE / 4];
    }

    private final ByteBuffer file;
    private final Tokenizer tokenizer;
    private final boolean qwen;
    private final int heads;
    private final int kvHeads;
    private final int dim;
    private final int hidden;
    private final int headSize;
    private final int vocab;
    private final float eps;
    private final float[] ropeFreq;
    private final Matrix embedding;
    private final float[] outNorm;
    private final Layer[] layers;
    private final int threads;
    private final ExecutorService pool;
    private final ThreadLocal<Scratch> scratch = ThreadLocal.withInitial(Scratch::new);
    private final int endOfTurn;
    private final int endOfText;

    /** The tokens whose keys and values are currently stored. */
    private final List<Integer> seen = new ArrayList<>();

    private Brain(ByteBuffer b, int threads) throws IOException {
        this.threads = threads;
        this.file = b;
        if (b.getInt() != BrainFile.MAGIC) {
            throw new IOException("not a brain file");
        }
        qwen = b.get() != 0;
        layers = new Layer[b.getInt()];
        heads = b.getInt();
        kvHeads = b.getInt();
        dim = b.getInt();
        hidden = b.getInt();
        float ropeBase = b.getFloat();
        eps = b.getFloat();
        String[] tokens = strings(b);
        tokenizer = new Tokenizer(tokens, strings(b));
        vocab = tokens.length;
        headSize = dim / heads;
        b.position((b.position() + 63) / 64 * 64);
        b.order(ByteOrder.LITTLE_ENDIAN);

        embedding = matrix(b, dim, vocab);
        outNorm = floats(b, dim);
        int kvDim = headSize * kvHeads;
        for (int l = 0; l < layers.length; l++) {
            Layer layer = layers[l] = new Layer();
            layer.attnNorm = floats(b, dim);
            layer.ffnNorm = floats(b, dim);
            layer.q = matrix(b, dim, dim);
            layer.qBias = qwen ? floats(b, dim) : null;
            layer.k = matrix(b, dim, kvDim);
            layer.kBias = qwen ? floats(b, kvDim) : null;
            layer.v = matrix(b, dim, kvDim);
            layer.vBias = qwen ? floats(b, kvDim) : null;
            layer.out = matrix(b, dim, dim);
            layer.gate = matrix(b, dim, hidden);
            layer.up = matrix(b, dim, hidden);
            layer.down = matrix(b, hidden, dim);
            layer.keys = new float[kvDim][CONTEXT];
            layer.values = new float[kvHeads][CONTEXT][headSize];
        }
        ropeFreq = new float[headSize / 2];
        for (int i = 0; i < ropeFreq.length; i++) {
            ropeFreq[i] = (float) Math.pow(ropeBase, -2.0 * i / headSize);
        }
        endOfTurn = tokenizer.id("<|im_end|>");
        endOfText = tokenizer.id("<|endoftext|>");
        AtomicInteger n = new AtomicInteger();
        pool = threads < 2 ? null : Executors.newFixedThreadPool(threads - 1, r -> {
            Thread t = new Thread(r, "Miss Minutes thinking " + n.incrementAndGet());
            t.setDaemon(true);
            t.setPriority(Thread.MIN_PRIORITY);
            return t;
        });
    }

    /** Prepares a downloaded model once; {@link #open} then starts in moments. */
    public static void convert(Path gguf, Path brain) throws IOException {
        BrainFile.convert(gguf, brain);
    }

    public static Brain open(Path brain, int threads) throws IOException {
        try (FileChannel in = FileChannel.open(brain, StandardOpenOption.READ)) {
            MappedByteBuffer b = in.map(FileChannel.MapMode.READ_ONLY, 0, in.size());
            return new Brain(b, Math.max(1, threads));
        }
    }

    @Override
    public void close() {
        if (pool != null) {
            pool.shutdownNow();
        }
    }

    private static String[] strings(ByteBuffer b) {
        String[] out = new String[b.getInt()];
        for (int i = 0; i < out.length; i++) {
            byte[] bytes = new byte[b.getShort() & 0xFFFF];
            b.get(bytes);
            out[i] = new String(bytes, StandardCharsets.UTF_8);
        }
        return out;
    }

    private static float[] floats(ByteBuffer b, int n) {
        float[] out = new float[n];
        for (int i = 0; i < n; i++) {
            out[i] = b.getFloat();
        }
        return out;
    }

    private static Matrix matrix(ByteBuffer b, int cols, int rows) {
        boolean shifted = Integer.reverseBytes(b.getInt()) != 0;
        Matrix m = new Matrix(b.position(), cols, rows, shifted);
        b.position(b.position() + cols / BrainFile.BLOCK * BrainFile.blockBytes(rows, shifted));
        return m;
    }

    // ------------------------------------------------------------------
    // Talking
    // ------------------------------------------------------------------

    /** One line of a conversation: role is system, user or assistant. */
    public record Line(String role, String text) {}

    public int count(String text) {
        List<Integer> out = new ArrayList<>();
        tokenizer.encode(text, out);
        return out.size();
    }

    private List<Integer> render(List<Line> chat, boolean reply) {
        List<Integer> out = new ArrayList<>();
        int start = tokenizer.id("<|im_start|>");
        for (Line line : chat) {
            out.add(start);
            tokenizer.encode(line.role() + "\n" + line.text(), out);
            out.add(endOfTurn);
            tokenizer.encode("\n", out);
        }
        if (reply) {
            out.add(start);
            tokenizer.encode("assistant\n", out);
        }
        return out;
    }

    /** Reads lines ahead of time, so the first reply does not have to. */
    public void warmUp(List<Line> chat, BooleanSupplier stop) {
        read(render(chat, false), stop);
    }

    /** Keeps what it has read so far, so that next time {@link #restore} replaces the reading. */
    public void save(Path to) throws IOException {
        Path part = to.resolveSibling(to.getFileName() + ".part");
        try (DataOutputStream o = new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(part)))) {
            o.writeInt(seen.size());
            for (int token : seen) {
                o.writeInt(token);
            }
            for (Layer layer : layers) {
                for (float[] key : layer.keys) {
                    for (int t = 0; t < seen.size(); t++) {
                        o.writeFloat(key[t]);
                    }
                }
                for (float[][] head : layer.values) {
                    for (int t = 0; t < seen.size(); t++) {
                        for (float v : head[t]) {
                            o.writeFloat(v);
                        }
                    }
                }
            }
        }
        Files.move(part, to, StandardCopyOption.REPLACE_EXISTING);
    }

    /** @return false when the file belongs to some other opening */
    public boolean restore(Path from, List<Line> chat) throws IOException {
        List<Integer> expected = render(chat, false);
        seen.clear();
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(Files.newInputStream(from)))) {
            if (in.readInt() != expected.size()) {
                return false;
            }
            for (int token : expected) {
                if (in.readInt() != token) {
                    return false;
                }
            }
            for (Layer layer : layers) {
                for (float[] key : layer.keys) {
                    for (int t = 0; t < expected.size(); t++) {
                        key[t] = in.readFloat();
                    }
                }
                for (float[][] head : layer.values) {
                    for (int t = 0; t < expected.size(); t++) {
                        for (int i = 0; i < headSize; i++) {
                            head[t][i] = in.readFloat();
                        }
                    }
                }
            }
        }
        seen.addAll(expected);
        return true;
    }

    /**
     * Continues the conversation. Out of tokens or time, it ends on the last whole sentence.
     *
     * @param deadline {@link System#nanoTime()} after which it wraps up
     * @return the reply, or null when stopped, when too slow to say anything or when the chat does not fit
     */
    public String reply(List<Line> chat, int maxTokens, float temperature, Random random, long deadline,
                        BooleanSupplier stop) {
        List<Integer> prompt = render(chat, true);
        if (prompt.size() + maxTokens >= CONTEXT) {
            return null;
        }
        float[] logits = read(prompt, () -> stop.getAsBoolean() || System.nanoTime() > deadline);
        ByteArrayOutputStream text = new ByteArrayOutputStream();
        List<Integer> said = new ArrayList<>();
        // Her last few answers count as said too, or she falls in love with a phrase.
        for (Line line : chat.subList(Math.max(0, chat.size() - RECENT_LINES), chat.size())) {
            if (line.role().equals("assistant")) {
                tokenizer.encode(line.text(), said);
            }
        }
        int spoken = said.size();
        boolean finished = false;
        while (logits != null && !finished && said.size() - spoken < maxTokens && System.nanoTime() < deadline) {
            int token = Sampler.pick(logits, said, temperature, random);
            finished = token == endOfTurn || token == endOfText;
            if (!finished) {
                said.add(token);
                tokenizer.decode(token, text);
                logits = stop.getAsBoolean() ? null : run(List.of(token), true);
            }
        }
        if (logits == null) {
            return null;
        }
        String reply = text.toString(StandardCharsets.UTF_8).strip();
        return finished ? reply : wholeSentences(reply);
    }

    private static String wholeSentences(String text) {
        for (int i = text.length() - 1; i > 0; i--) {
            if (".!?".indexOf(text.charAt(i)) >= 0) {
                return text.substring(0, i + 1);
            }
        }
        return text.isEmpty() ? null : text + "...";
    }

    /** Reads whatever part of the prompt is new; returns the scores for the next token. */
    private float[] read(List<Integer> prompt, BooleanSupplier stop) {
        int same = 0;
        while (same < seen.size() && same < prompt.size() - 1 && seen.get(same).equals(prompt.get(same))) {
            same++;
        }
        seen.subList(same, seen.size()).clear();
        float[] logits = null;
        for (int i = same; i < prompt.size(); i += BATCH) {
            if (stop.getAsBoolean()) {
                return null;
            }
            int end = Math.min(prompt.size(), i + BATCH);
            logits = run(prompt.subList(i, end), end == prompt.size());
        }
        return logits;
    }

    // ------------------------------------------------------------------
    // The network
    // ------------------------------------------------------------------

    private float[] run(List<Integer> tokens, boolean wantLogits) {
        int n = tokens.size();
        int pos = seen.size();
        float[][] x = new float[n][dim];
        for (int i = 0; i < n; i++) {
            embed(tokens.get(i), x[i]);
        }
        int kvDim = headSize * kvHeads;
        float[][] norm = new float[n][dim];
        float[][] q = new float[n][dim];
        float[][] k = new float[n][kvDim];
        float[][] v = new float[n][kvDim];
        float[][] mixed = new float[n][dim];
        float[][] gate = new float[n][hidden];
        float[][] up = new float[n][hidden];
        for (Layer layer : layers) {
            for (int i = 0; i < n; i++) {
                rmsNorm(x[i], layer.attnNorm, norm[i]);
            }
            multiply(layer.q, norm, q, n, layer.qBias);
            multiply(layer.k, norm, k, n, layer.kBias);
            multiply(layer.v, norm, v, n, layer.vBias);
            for (int i = 0; i < n; i++) {
                rope(q[i], heads, pos + i);
                rope(k[i], kvHeads, pos + i);
                for (int d = 0; d < kvDim; d++) {
                    layer.keys[d][pos + i] = k[i][d];
                }
                for (int h = 0; h < kvHeads; h++) {
                    System.arraycopy(v[i], h * headSize, layer.values[h][pos + i], 0, headSize);
                }
            }
            parallel(heads, h -> {
                float[] scores = new float[pos + n];
                float[] out = new float[headSize];
                for (int i = 0; i < n; i++) {
                    attend(layer, q[i], h, pos + i + 1, scores, out);
                    System.arraycopy(out, 0, mixed[i], h * headSize, headSize);
                }
            });
            multiply(layer.out, mixed, norm, n, null);
            for (int i = 0; i < n; i++) {
                Kernels.axpy(norm[i], 1.0F, x[i], dim);
                rmsNorm(x[i], layer.ffnNorm, norm[i]);
            }
            multiply(layer.gate, norm, gate, n, null);
            multiply(layer.up, norm, up, n, null);
            for (int i = 0; i < n; i++) {
                float[] g = gate[i];
                float[] u = up[i];
                for (int j = 0; j < hidden; j++) {
                    g[j] = u[j] * g[j] / (1.0F + (float) Math.exp(-g[j]));
                }
            }
            multiply(layer.down, gate, norm, n, null);
            for (int i = 0; i < n; i++) {
                Kernels.axpy(norm[i], 1.0F, x[i], dim);
            }
        }
        seen.addAll(tokens);
        if (!wantLogits) {
            return null;
        }
        float[][] last = {new float[dim]};
        rmsNorm(x[n - 1], outNorm, last[0]);
        float[][] logits = new float[1][vocab];
        multiply(embedding, last, logits, 1, null);
        return logits[0];
    }

    private void attend(Layer layer, float[] q, int head, int length, float[] scores, float[] out) {
        int kv = head * kvHeads / heads;
        int from = head * headSize;
        Arrays.fill(scores, 0, length, 0.0F);
        for (int d = 0; d < headSize; d += 4) {
            int at = kv * headSize + d;
            Kernels.axpy4(layer.keys[at], layer.keys[at + 1], layer.keys[at + 2], layer.keys[at + 3],
                    q[from + d], q[from + d + 1], q[from + d + 2], q[from + d + 3], scores, length);
        }
        float scale = (float) (1.0 / Math.sqrt(headSize));
        float max = Float.NEGATIVE_INFINITY;
        for (int t = 0; t < length; t++) {
            max = Math.max(max, scores[t]);
        }
        float sum = 0.0F;
        for (int t = 0; t < length; t++) {
            float gap = (scores[t] - max) * scale;
            sum += scores[t] = gap < -16.0F ? 0.0F : (float) Math.exp(gap);
        }
        Arrays.fill(out, 0.0F);
        for (int t = 0; t < length; t++) {
            if (scores[t] != 0.0F) {
                Kernels.axpy(layer.values[kv][t], scores[t] / sum, out, headSize);
            }
        }
    }

    private void rmsNorm(float[] in, float[] weight, float[] out) {
        double sum = 0.0;
        for (int i = 0; i < dim; i++) {
            sum += in[i] * in[i];
        }
        float scale = (float) (1.0 / Math.sqrt(sum / dim + eps));
        for (int i = 0; i < dim; i++) {
            out[i] = in[i] * scale * weight[i];
        }
    }

    /** Turns pairs of values by an angle that depends on the position; the families pair them differently. */
    private void rope(float[] v, int count, int pos) {
        int half = headSize / 2;
        for (int i = 0; i < half; i++) {
            float cos = (float) Math.cos(pos * ropeFreq[i]);
            float sin = (float) Math.sin(pos * ropeFreq[i]);
            for (int h = 0; h < count; h++) {
                int a = h * headSize + (qwen ? i : 2 * i);
                int b = qwen ? a + half : a + 1;
                float va = v[a];
                float vb = v[b];
                v[a] = va * cos - vb * sin;
                v[b] = va * sin + vb * cos;
            }
        }
    }

    // ------------------------------------------------------------------
    // 4-bit matrices
    // ------------------------------------------------------------------

    private void embed(int token, float[] out) {
        int tile = token / BrainFile.TILE;
        int rows = Math.min(BrainFile.TILE, vocab - tile * BrainFile.TILE);
        int blocks = dim / BrainFile.BLOCK;
        int start = embedding.start() + tile * blocks * BrainFile.blockBytes(BrainFile.TILE, embedding.shifted());
        int row = token - tile * BrainFile.TILE;
        int quarter = rows / 4;
        int part = row / quarter;
        for (int k = 0; k < blocks; k++) {
            int at = start + k * BrainFile.blockBytes(rows, embedding.shifted());
            float scale = file.getFloat(at + BrainFile.BLOCK * quarter * 2 + row * 4);
            float low = embedding.shifted()
                    ? file.getFloat(at + BrainFile.BLOCK * quarter * 2 + (rows + row) * 4) : 0.0F;
            for (int c = 0; c < BrainFile.BLOCK; c++) {
                int packed = file.getShort(at + (c * quarter + row % quarter) * 2);
                int value = part == 3 ? packed >> 12 : (packed >> 4 * part & 15) - 8;
                out[k * BrainFile.BLOCK + c] = value * scale + low;
            }
        }
    }

    private void multiply(Matrix m, float[][] x, float[][] y, int n, float[] bias) {
        int blocks = m.cols() / BrainFile.BLOCK;
        // The inputs drop to 8 bits, each run of 32 with its own scale.
        byte[][] small = new byte[n][m.cols()];
        float[][] steps = new float[n][blocks];
        int[][] sums = new int[n][blocks];
        for (int i = 0; i < n; i++) {
            for (int k = 0; k < blocks; k++) {
                int from = k * BrainFile.BLOCK;
                float peak = 0.0F;
                for (int c = from; c < from + BrainFile.BLOCK; c++) {
                    peak = Math.max(peak, Math.abs(x[i][c]));
                }
                float inverse = peak == 0.0F ? 0.0F : 127.0F / peak;
                int sum = 0;
                for (int c = from; c < from + BrainFile.BLOCK; c++) {
                    float v = x[i][c] * inverse;
                    sum += small[i][c] = (byte) (v < 0.0F ? v - 0.5F : v + 0.5F);
                }
                steps[i][k] = peak / 127.0F;
                sums[i][k] = sum;
            }
        }
        int tiles = (m.rows() + BrainFile.TILE - 1) / BrainFile.TILE;
        if (tiles >= threads) {
            parallel(tiles, tile -> multiplyTile(m, tile, 0, blocks, small, steps, sums, y, n, null));
        } else {
            // Too few rows to share out, so share the columns and add the parts up.
            int parts = Math.max(1, threads / tiles);
            for (int i = 0; i < n; i++) {
                Arrays.fill(y[i], 0, m.rows(), 0.0F);
            }
            parallel(tiles * parts, job -> {
                int part = job % parts;
                multiplyTile(m, job / parts, blocks * part / parts, blocks * (part + 1) / parts,
                        small, steps, sums, y, n, y);
            });
        }
        if (bias != null) {
            for (int i = 0; i < n; i++) {
                Kernels.axpy(bias, 1.0F, y[i], m.rows());
            }
        }
    }

    private void multiplyTile(Matrix m, int tile, int first, int end, byte[][] x, float[][] steps,
                              int[][] xSums, float[][] y, int n, Object addUnder) {
        Scratch s = scratch.get();
        int top = tile * BrainFile.TILE;
        int rows = Math.min(BrainFile.TILE, m.rows() - top);
        int quarter = rows / 4;
        int blocks = m.cols() / BrainFile.BLOCK;
        int start = m.start() + tile * blocks * BrainFile.blockBytes(BrainFile.TILE, m.shifted());
        ByteBuffer mine = file.duplicate().order(ByteOrder.LITTLE_ENDIAN);
        mine.position(start).limit(start + blocks * BrainFile.blockBytes(rows, m.shifted()));
        ByteBuffer view = mine.slice().order(ByteOrder.LITTLE_ENDIAN);
        ShortBuffer shorts = view.asShortBuffer();
        FloatBuffer floats = view.asFloatBuffer();
        for (int i = 0; i < n; i++) {
            for (float[] sum : s.sums[i]) {
                Arrays.fill(sum, 0, quarter, 0.0F);
            }
        }
        for (int k = first; k < end; k++) {
            int at = k * BrainFile.blockBytes(rows, m.shifted());
            for (int c = 0; c < BrainFile.BLOCK; c++) {
                shorts.get(at / 2 + c * quarter, s.cols[c], 0, quarter);
            }
            int scaleAt = (at + BrainFile.BLOCK * quarter * 2) / 4;
            for (int p = 0; p < 4; p++) {
                floats.get(scaleAt + p * quarter, s.scales[p], 0, quarter);
            }
            if (m.shifted()) {
                for (int p = 0; p < 4; p++) {
                    floats.get(scaleAt + rows + p * quarter, s.accF, 0, quarter);
                    for (int i = 0; i < n; i++) {
                        Kernels.axpy(s.accF, steps[i][k] * xSums[i][k], s.sums[i][p], quarter);
                    }
                }
            }
            for (int i = 0; i < n; i++) {
                if (steps[i][k] != 0.0F) {
                    block(s, x[i], k * BrainFile.BLOCK, steps[i][k], xSums[i][k] * 8, s.sums[i], quarter);
                }
            }
        }
        if (addUnder == null) {
            for (int i = 0; i < n; i++) {
                for (int p = 0; p < 4; p++) {
                    System.arraycopy(s.sums[i][p], 0, y[i], top + p * quarter, quarter);
                }
            }
            return;
        }
        synchronized (addUnder) {
            for (int i = 0; i < n; i++) {
                for (int p = 0; p < 4; p++) {
                    int to = top + p * quarter;
                    for (int r = 0; r < quarter; r++) {
                        y[i][to + r] += s.sums[i][p][r];
                    }
                }
            }
        }
    }

    /** 32 columns of weights times 32 inputs. The totals always fit a short, whatever wraps on the way. */
    private static void block(Scratch s, byte[] x, int from, float step, int extra, float[][] sums, int n) {
        for (short[] acc : s.acc) {
            Arrays.fill(acc, 0, n, (short) 0);
        }
        for (int c = 0; c < BrainFile.BLOCK; c += 4) {
            int a = x[from + c];
            int b = x[from + c + 1];
            int d = x[from + c + 2];
            int e = x[from + c + 3];
            Kernels.nibble0(s.cols[c], s.cols[c + 1], s.cols[c + 2], s.cols[c + 3], a, b, d, e, s.acc[0], n);
            Kernels.nibble1(s.cols[c], s.cols[c + 1], s.cols[c + 2], s.cols[c + 3], a, b, d, e, s.acc[1], n);
            Kernels.nibble2(s.cols[c], s.cols[c + 1], s.cols[c + 2], s.cols[c + 3], a, b, d, e, s.acc[2], n);
            Kernels.nibble3(s.cols[c], s.cols[c + 1], s.cols[c + 2], s.cols[c + 3], a, b, d, e, s.acc[3], n);
        }
        for (int p = 0; p < 4; p++) {
            if (p < 3) {
                Kernels.offset(s.acc[p], extra, n);
            }
            Kernels.toFloat(s.acc[p], s.accF, n);
            Kernels.addScaled(s.accF, s.scales[p], step, sums[p], n);
        }
    }

    private void parallel(int count, IntConsumer work) {
        if (pool == null || count == 1) {
            for (int i = 0; i < count; i++) {
                work.accept(i);
            }
            return;
        }
        AtomicInteger next = new AtomicInteger();
        Runnable drain = () -> {
            for (int i = next.getAndIncrement(); i < count; i = next.getAndIncrement()) {
                work.accept(i);
            }
        };
        List<Future<?>> helpers = new ArrayList<>();
        for (int i = 1; i < Math.min(threads, count); i++) {
            helpers.add(pool.submit(drain));
        }
        drain.run();
        for (Future<?> helper : helpers) {
            try {
                helper.get();
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        }
    }
}
