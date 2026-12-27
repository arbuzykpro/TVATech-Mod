package com.tvatech.command;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import com.tvatech.system.TimedoorPortal;
import com.tvatech.system.TvaPortalStyle;
import com.tvatech.system.TvaPortalStyle.Look;

/**
 * {@code /tva portal ...} - the TemPad's PORTAL page as a command.
 *
 * <p>Run by a player it edits that player's own portals, exactly like the
 * TemPad does. Run from the server console it edits the default that everyone
 * without a look of their own gets, and writes it to the config file. Changes
 * take effect on the next doorway.</p>
 */
public final class TvaPortalCommands {

    private TvaPortalCommands() {}

    private static final String HINT = " | use /tva portal preview to watch it";

    public static void register(LiteralArgumentBuilder<CommandSourceStack> root) {
        root.then(Commands.literal("portal")
                .executes(ctx -> show(ctx.getSource()))
                .then(colorBranch("color", false))
                .then(colorBranch("cellcolor", true))
                .then(animationBranch("open", true))
                .then(animationBranch("close", false))
                .then(Commands.literal("preview")
                        .executes(ctx -> preview(ctx.getSource(), false))
                        .then(Commands.literal("cell")
                                .executes(ctx -> preview(ctx.getSource(), true))))
                .then(Commands.literal("reset")
                        .executes(ctx -> reset(ctx.getSource()))));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> colorBranch(String name, boolean cell) {
        return Commands.literal(name)
                .then(Commands.argument("hex", StringArgumentType.word())
                        .executes(ctx -> color(ctx.getSource(),
                                StringArgumentType.getString(ctx, "hex"), cell)));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> animationBranch(String name, boolean open) {
        return Commands.literal(name)
                .then(Commands.argument("animation", StringArgumentType.word())
                        .suggests((ctx, builder) ->
                                SharedSuggestionProvider.suggest(TvaPortalStyle.ANIMATIONS, builder))
                        .executes(ctx -> animation(ctx.getSource(),
                                StringArgumentType.getString(ctx, "animation"), 0, open))
                        .then(Commands.argument("ticks", IntegerArgumentType.integer(
                                        TvaPortalStyle.MIN_TICKS, TvaPortalStyle.MAX_TICKS))
                                .executes(ctx -> animation(ctx.getSource(),
                                        StringArgumentType.getString(ctx, "animation"),
                                        IntegerArgumentType.getInteger(ctx, "ticks"), open))));
    }

    private static Look look(CommandSourceStack source) {
        ServerPlayer player = source.getPlayer();
        return player != null ? TvaPortalStyle.of(player) : TvaPortalStyle.defaults();
    }

    private static void store(CommandSourceStack source, Look look) {
        ServerPlayer player = source.getPlayer();
        if (player != null) {
            TvaPortalStyle.save(player, look);
        } else {
            TvaPortalStyle.setDefaults(look);
        }
    }

    private static int show(CommandSourceStack source) {
        source.sendSuccess(() -> Component.literal("[TVA] "
                + (source.getPlayer() != null ? "Your portal: " : "Default portal: ")
                + look(source).describe()
                + " | animations: " + String.join(", ", TvaPortalStyle.ANIMATIONS)), false);
        return 1;
    }

    private static int color(CommandSourceStack source, String hex, boolean cell) {
        int rgb = TvaPortalStyle.parseColor(hex, -1);
        if (rgb < 0) {
            source.sendFailure(Component.literal("Use a 6-digit hex colour, e.g. FFA23A."));
            return 0;
        }
        store(source, look(source).withColor(cell, rgb));
        source.sendSuccess(() -> Component.literal("[TVA] " + (cell ? "Time-cell" : "Portal")
                + " colour set to " + TvaPortalStyle.hex(rgb) + HINT), false);
        return 1;
    }

    private static int animation(CommandSourceStack source, String name, int ticks, boolean open) {
        int anim = TvaPortalStyle.animId(name);
        if (anim < 0) {
            source.sendFailure(Component.literal("Unknown animation '" + name
                    + "'. Choose one of: " + String.join(", ", TvaPortalStyle.ANIMATIONS)));
            return 0;
        }
        Look was = look(source);
        int length = ticks > 0 ? ticks : open ? was.openTicks() : was.closeTicks();
        store(source, open ? was.withOpen(anim, length) : was.withClose(anim, length));
        source.sendSuccess(() -> Component.literal("[TVA] " + (open ? "Opening" : "Closing")
                + " animation set to " + TvaPortalStyle.animName(anim)
                + " (" + length + "t)" + HINT), false);
        return 1;
    }

    private static int preview(CommandSourceStack source, boolean cell) {
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            source.sendFailure(Component.literal("This command must be run by a player."));
            return 0;
        }
        if (!TimedoorPortal.preview(player, cell)) {
            source.sendFailure(Component.literal("No clear space in front of you for a preview."));
            return 0;
        }
        source.sendSuccess(() -> Component.literal("[TVA] Previewing "
                + (cell ? "time-cell" : "portal") + ": " + look(source).describe()), false);
        return 1;
    }

    private static int reset(CommandSourceStack source) {
        ServerPlayer player = source.getPlayer();
        if (player != null) {
            TvaPortalStyle.reset(player);
        } else {
            TvaPortalStyle.setDefaults(TvaPortalStyle.FACTORY);
        }
        source.sendSuccess(() -> Component.literal("[TVA] Portal style reset: "
                + look(source).describe()), false);
        return 1;
    }
}
