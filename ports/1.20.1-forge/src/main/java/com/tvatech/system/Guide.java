package com.tvatech.system;

import net.minecraft.server.level.ServerPlayer;

/** The way from the first TemPad to the end of everything, one step at a time. */
public final class Guide {

    private Guide() {}

    /** Advancements, in the order most people would meet them. */
    public static final String[] STEPS = {
            "tempad", "mobile", "reactor", "outfit", "case_closed", "ob", "nexus", "loom", "void", "citadel",
            "heist", "multiverse", "god"};

    /** Which steps are done, one bit each. */
    static int done(ServerPlayer player) {
        int bits = 0;
        for (var advancement : player.level().getServer().getAdvancements().getAllAdvancements()) {
            String id = advancement.getId().toString();
            for (int i = 0; i < STEPS.length; i++) {
                if (id.equals("tvatech:" + STEPS[i])
                        && player.getAdvancements().getOrStartProgress(advancement).isDone()) {
                    bits |= 1 << i;
                }
            }
        }
        return bits;
    }

    static void open(ServerPlayer player) {
        VariantHunts.send(player, 7, done(player));
    }

    /** The first step not done yet, or the number of steps. */
    public static int next(int bits) {
        int i = 0;
        while (i < STEPS.length && (bits >> i & 1) != 0) {
            i++;
        }
        return i;
    }
}
