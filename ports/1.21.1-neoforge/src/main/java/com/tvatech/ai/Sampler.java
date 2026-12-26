package com.tvatech.ai;

import java.util.List;
import java.util.Random;

/** Chooses the next token: mostly the likeliest, with a little room for character. */
final class Sampler {

    private static final int TOP = 40;
    private static final float NUCLEUS = 0.9F;
    private static final float REPEAT = 1.12F;

    private Sampler() {}

    static int pick(float[] logits, List<Integer> said, float temperature, Random random) {
        for (int token : new java.util.HashSet<>(said)) {
            logits[token] = logits[token] > 0.0F ? logits[token] / REPEAT : logits[token] * REPEAT;
        }
        int[] best = new int[TOP];
        int found = 0;
        for (int i = 0; i < logits.length; i++) {
            if (found == TOP && logits[i] <= logits[best[TOP - 1]]) {
                continue;
            }
            int at = found < TOP ? found++ : TOP - 1;
            while (at > 0 && logits[best[at - 1]] < logits[i]) {
                best[at] = best[at - 1];
                at--;
            }
            best[at] = i;
        }
        if (temperature <= 0.0F) {
            return best[0];
        }
        double[] chance = new double[found];
        double sum = 0.0;
        for (int i = 0; i < found; i++) {
            sum += chance[i] = Math.exp((logits[best[i]] - logits[best[0]]) / temperature);
        }
        double kept = 0.0;
        int last = 0;
        while (last < found && kept < NUCLEUS * sum) {
            kept += chance[last++];
        }
        double roll = random.nextDouble() * kept;
        for (int i = 0; i < last; i++) {
            roll -= chance[i];
            if (roll <= 0.0) {
                return best[i];
            }
        }
        return best[0];
    }
}
