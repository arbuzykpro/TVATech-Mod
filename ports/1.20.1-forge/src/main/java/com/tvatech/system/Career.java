package com.tvatech.system;

import com.tvatech.ModContent;
import com.tvatech.TvaConfig;
import com.tvatech.TvaMessages;
import com.tvatech.util.TvaData;
import com.tvatech.util.TvaFeedback;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

/**
 * Life at the Authority besides the cases: the badge, three missions a day, a
 * partner on hunts, and an office of your own.
 */
public final class Career {

    private Career() {}

    // What a mission can ask for.
    public static final int CASES = 0;
    public static final int JUMPS = 1;
    public static final int PRUNES = 2;
    public static final int TALKS = 3;
    public static final int ESCAPE = 4;
    private static final int KINDS = 5;

    /** One task: what, how often, and what it pays in merits. */
    public record Mission(int kind, int goal, int pay) {}

    public static final int MISSIONS = 3;
    /** The rank that comes with an office, and the one that may take a partner along. */
    public static final int OFFICE_RANK = 2;
    public static final int PARTNER_RANK = 1;

    public static final int OFFICE_LOCKED = 0;
    /** Theirs, but they are not at the Authority right now. */
    public static final int OFFICE_FAR = 1;
    public static final int OFFICE_READY = 2;
    public static final int OFFICE_INSIDE = 3;

    /** The real day the progress below belongs to. */
    private static final String KEY_DAY = "tva_mission_day";
    private static final String KEY_DONE = "tva_mission_";
    /** Which hired variant comes along on hunts, plus one. */
    private static final String KEY_PARTNER = "tva_partner";
    /** Which office is theirs, plus one. */
    private static final String KEY_OFFICE = "tva_office";

    private static int get(ServerPlayer player, String key) {
        return TvaData.entityInt(player, key, 0);
    }

    static void copy(ServerPlayer from, ServerPlayer to) {
        for (String key : new String[]{KEY_DAY, KEY_DONE + 0, KEY_DONE + 1, KEY_DONE + 2, KEY_PARTNER, KEY_OFFICE}) {
            TvaData.setEntityInt(to, key, get(from, key));
        }
    }

    // ------------------------------------------------------------------
    // Missions
    // ------------------------------------------------------------------

    /** A real day, so turning the world's clock does not bring new work. */
    private static int today() {
        return (int) (System.currentTimeMillis() / 86_400_000L);
    }

    /** Three different tasks, the same ones all day. */
    static List<Mission> missions(long who, int day) {
        Random dice = new Random(who ^ day * 6364136223846793005L);
        dice.nextInt();
        List<Integer> kinds = new ArrayList<>(List.of(CASES, JUMPS, PRUNES, TALKS, ESCAPE));
        if (!TvaConfig.voidEnabled) {
            kinds.remove(Integer.valueOf(ESCAPE));
        }
        if (!TvaConfig.allowPruning) {
            kinds.remove(Integer.valueOf(PRUNES));
        }
        List<Mission> out = new ArrayList<>();
        while (out.size() < MISSIONS) {
            int kind = kinds.remove(dice.nextInt(kinds.size()));
            out.add(switch (kind) {
                case CASES -> {
                    int goal = 1 + dice.nextInt(2);
                    yield new Mission(kind, goal, goal * 2);
                }
                case JUMPS -> new Mission(kind, 4 + dice.nextInt(3), 1);
                case PRUNES -> new Mission(kind, 5 + dice.nextInt(6), 2);
                case TALKS -> new Mission(kind, 5 + dice.nextInt(4), 1);
                default -> new Mission(kind, 1, 3);
            });
        }
        return out;
    }

    private static List<Mission> missions(ServerPlayer player) {
        int day = today();
        if (get(player, KEY_DAY) != day) {
            TvaData.setEntityInt(player, KEY_DAY, day);
            for (int i = 0; i < MISSIONS; i++) {
                TvaData.setEntityInt(player, KEY_DONE + i, 0);
            }
        }
        return missions(player.getUUID().getMostSignificantBits(), day);
    }

    /** Somebody did something that may be on today's list. Only people with a badge get paid for it. */
    static void did(ServerPlayer player, int kind) {
        if (!TvaConfig.tvaStaff || VariantHunts.closed(player) == 0) {
            return;
        }
        List<Mission> list = missions(player);
        for (int i = 0; i < list.size(); i++) {
            Mission mission = list.get(i);
            int done = get(player, KEY_DONE + i);
            if (mission.kind() != kind || done >= mission.goal()) {
                continue;
            }
            TvaData.setEntityInt(player, KEY_DONE + i, ++done);
            if (done == mission.goal()) {
                VariantHunts.pay(player, mission.pay());
                TvaFeedback.chat(player, TvaMessages.tell("mission.done", TvaMessages.plain("mission." + kind,
                        String.valueOf(mission.goal())), String.valueOf(mission.pay())).withStyle(ChatFormatting.GOLD));
                player.level().playSound(null, player.blockPosition(), SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS,
                        0.5F, 1.4F);
            }
        }
    }

    // ------------------------------------------------------------------
    // The badge
    // ------------------------------------------------------------------

    /** Right-click with the badge, or its button on Mobius' desk. */
    public static void open(ServerPlayer player) {
        if (!TvaConfig.tvaStaff) {
            return;
        }
        if (VariantHunts.closed(player) == 0) {
            TvaFeedback.actionBar(player, TvaMessages.tell("badge.rookie"));
            return;
        }
        List<Mission> list = missions(player);
        int[] page = new int[3 * MISSIONS + 3 + TvaStaff.CREW];
        for (int i = 0; i < MISSIONS; i++) {
            page[i * 3] = list.get(i).kind();
            page[i * 3 + 1] = get(player, KEY_DONE + i);
            page[i * 3 + 2] = list.get(i).goal() * 100 + list.get(i).pay();
        }
        int at = 3 * MISSIONS;
        page[at] = get(player, KEY_PARTNER);
        page[at + 1] = office(player);
        page[at + 2] = NexusEvents.strain(player);
        for (int i = 0; i < TvaStaff.CREW; i++) {
            page[at + 3 + i] = TvaStaff.packed(player, i);
        }
        VariantHunts.send(player, 3, page);
    }

    /** A button on the badge. False when it is not one of ours. */
    static boolean act(ServerPlayer player, String what, int number) {
        switch (what) {
            case "career" -> open(player);
            case "partner" -> {
                choosePartner(player, number);
                open(player);
            }
            case "office" -> visit(player);
            default -> {
                return false;
            }
        }
        return true;
    }

    static void grant(ServerPlayer player, String advancement) {
        MinecraftServer server = player.level().getServer();
        server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(),
                "advancement grant " + player.getGameProfile().getName() + " only tvatech:" + advancement);
    }

    // ------------------------------------------------------------------
    // The partner
    // ------------------------------------------------------------------

    /** The same one again sends them back to work. */
    static void choosePartner(ServerPlayer player, int slot) {
        if (VariantHunts.rankOf(player) < PARTNER_RANK || slot < 0 || slot >= TvaStaff.CREW
                || TvaStaff.packed(player, slot) == 0) {
            return;
        }
        TvaData.setEntityInt(player, KEY_PARTNER, get(player, KEY_PARTNER) == slot + 1 ? 0 : slot + 1);
    }

    /** The slot of the variant that comes along, or -1. */
    static int partner(ServerPlayer player) {
        int slot = get(player, KEY_PARTNER) - 1;
        return slot >= 0 && slot < TvaStaff.CREW && VariantHunts.rankOf(player) >= PARTNER_RANK
                && TvaStaff.packed(player, slot) != 0 ? slot : -1;
    }

    // ------------------------------------------------------------------
    // The office
    // ------------------------------------------------------------------

    private static int office(ServerPlayer player) {
        if (VariantHunts.rankOf(player) < OFFICE_RANK) {
            return OFFICE_LOCKED;
        }
        if (!TemPadMenu.TVA.equals(player.level().dimension())) {
            return OFFICE_FAR;
        }
        return TvaOffices.holds(player.blockPosition()) ? OFFICE_INSIDE : OFFICE_READY;
    }

    private static void visit(ServerPlayer player) {
        int state = office(player);
        if (NexusEvents.inCustody(player) || TemporalTravelFX.isTravelling(player)) {
            return;
        }
        ServerLevel level = (ServerLevel) player.level();
        if (state == OFFICE_FAR) {
            TvaFeedback.actionBar(player, TvaMessages.tell("office.far"));
        } else if (state == OFFICE_INSIDE) {
            leave(player);
        } else if (state == OFFICE_READY) {
            int slot = get(player, KEY_OFFICE) - 1;
            if (slot < 0 || !TvaOffices.isBuilt(level, slot)) {
                slot = TvaOffices.build(level);
                if (slot < 0) {
                    TvaFeedback.actionBar(player, TvaMessages.tell("office.full"));
                    return;
                }
                TvaData.setEntityInt(player, KEY_OFFICE, slot + 1);
                TvaFeedback.chat(player, TvaMessages.tell("office.new").withStyle(ChatFormatting.GOLD));
            }
            player.setYRot(0.0F);
            TimeTravel.travel(player, level, TvaOffices.entrance(slot));
        }
    }

    private static void leave(ServerPlayer player) {
        player.setYRot(0.0F);
        TimeTravel.travel(player, (ServerLevel) player.level(), TvaVault.LANDING);
    }

    /** The plate by the door works without a badge, so nobody is ever stuck in there. */
    public static void tick(MinecraftServer server) {
        ServerLevel level = server.getLevel(TemPadMenu.TVA);
        if (level == null || server.getTickCount() % 20 != 0) {
            return;
        }
        for (ServerPlayer player : new ArrayList<>(level.players())) {
            BlockPos at = player.blockPosition();
            if (!TvaOffices.holds(at)) {
                continue;
            }
            if (player.getY() < TvaOffices.LOWEST - 3) {
                leave(player);
            } else if (TvaOffices.isExit(level, at) && player.isShiftKeyDown()) {
                leave(player);
            } else if (TvaOffices.isExit(level, at)) {
                TvaFeedback.actionBar(player, TvaMessages.plain("office.exit").withStyle(ChatFormatting.GOLD));
            }
        }
    }
}
