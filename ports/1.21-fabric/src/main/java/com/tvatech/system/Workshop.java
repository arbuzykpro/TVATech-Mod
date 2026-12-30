package com.tvatech.system;

import com.tvatech.ModContent;
import com.tvatech.TvaMessages;
import com.tvatech.util.TvaData;
import com.tvatech.util.TvaFeedback;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.ChatFormatting;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * O.B.'s counter: he makes your TemPad better for merits, and pays merits for
 * spare parts, once a day.
 *
 * <p>Upgrades belong to the player, so a lost TemPad is not a lost upgrade.</p>
 */
public final class Workshop {

    private Workshop() {}

    public static final int DOOR = 0;
    public static final int SAVER = 1;
    public static final int MARKS = 2;
    public static final int UPGRADES = 3;
    public static final int TOP = 3;
    private static final int[] PRICES = {3, 6, 10};
    private static final String KEY = "tva_up_";
    private static final String KEY_JOB = "tva_job_day";
    public static final int PAY = 2;
    private static final double[] PLACE = {-34.5, 11.0};

    /** What he is short of. */
    public record Part(Supplier<Item> item, int count) {}

    public static final List<Part> PARTS = List.of(
            new Part(() -> Items.REDSTONE, 24),
            new Part(() -> Items.COPPER_INGOT, 16),
            new Part(() -> Items.CLOCK, 1),
            new Part(() -> ModContent.CHRONOVIUM_INGOT.get(), 2),
            new Part(() -> Items.IRON_INGOT, 12));

    public static int level(ServerPlayer player, int upgrade) {
        return Math.max(0, Math.min(TOP, TvaData.entityInt(player, KEY + upgrade, 0)));
    }

    public static int price(int level) {
        return level >= TOP ? 0 : PRICES[level];
    }

    static void copy(ServerPlayer from, ServerPlayer to) {
        for (int i = 0; i < UPGRADES; i++) {
            TvaData.setEntityInt(to, KEY + i, level(from, i));
        }
        TvaData.setEntityInt(to, KEY_JOB, TvaData.entityInt(from, KEY_JOB, 0));
    }

    /** How long this player's doors stay up, in ticks: five more seconds a level. */
    static int doorTime(ServerPlayer player) {
        return TimedoorPortal.LIFETIME + 100 * level(player, DOOR);
    }

    /** Every level saves a fifth of all batteries. */
    static boolean freeRide(ServerPlayer player) {
        int level = level(player, SAVER);
        return level > 0 && player.getRandom().nextInt(5) < level;
    }

    static int marks(ServerPlayer player) {
        return TvaMarks.MAX_MARKS + 4 * level(player, MARKS);
    }

    private static int part(ServerPlayer player) {
        return Math.floorMod(player.getUUID().hashCode() + Career.today() * 7, PARTS.size());
    }

    static void open(ServerPlayer player) {
        boolean done = TvaData.entityInt(player, KEY_JOB, 0) == Career.today() + 1;
        VariantHunts.send(player, 6, level(player, DOOR), level(player, SAVER), level(player, MARKS),
                done ? 1 : 0, part(player));
    }

    /** @return true when this was for him */
    static boolean act(ServerPlayer player, String what, int number) {
        if (!"upgrade".equals(what) && !"repair".equals(what)) {
            return false;
        }
        if (!TemPadMenu.TVA.equals(player.level().dimension())
                || player.distanceToSqr(PLACE[0], TvaBuilding.BASEMENT + 1, PLACE[1]) > 10.0 * 10.0) {
            TvaFeedback.actionBar(player, TvaMessages.tell("ob.not_here"));
            return true;
        }
        if ("upgrade".equals(what)) {
            if (number < 0 || number >= UPGRADES) {
                return true;
            }
            int level = level(player, number);
            if (level >= TOP || !VariantHunts.charge(player, price(level))) {
                return true;
            }
            TvaData.setEntityInt(player, KEY + number, level + 1);
            player.level().playSound(null, player.blockPosition(), SoundEvents.ANVIL_USE, SoundSource.PLAYERS, 0.6F, 1.3F);
            TvaStaff.say(player, TvaMessages.plain("staff.name.ob"), "ob.done." + number);
            Career.grant(player, "ob");
        } else {
            repair(player);
        }
        open(player);
        return true;
    }

    private static void repair(ServerPlayer player) {
        if (TvaData.entityInt(player, KEY_JOB, 0) == Career.today() + 1) {
            return;
        }
        Part part = PARTS.get(part(player));
        Item item = part.item().get();
        int have = 0;
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            ItemStack stack = player.getInventory().getItem(i);
            have += stack.is(item) ? stack.getCount() : 0;
        }
        if (have < part.count()) {
            TvaFeedback.chat(player, TvaMessages.tell("ob.need", String.valueOf(part.count()),
                    new ItemStack(item).getHoverName()).withStyle(ChatFormatting.GOLD));
            return;
        }
        int left = part.count();
        for (int i = 0; i < player.getInventory().getContainerSize() && left > 0; i++) {
            ItemStack stack = player.getInventory().getItem(i);
            if (stack.is(item)) {
                int take = Math.min(left, stack.getCount());
                stack.shrink(take);
                left -= take;
            }
        }
        TvaData.setEntityInt(player, KEY_JOB, Career.today() + 1);
        VariantHunts.pay(player, PAY);
        TvaStaff.say(player, TvaMessages.plain("staff.name.ob"), "ob.thanks");
    }
}
