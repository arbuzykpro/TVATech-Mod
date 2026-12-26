package com.tvatech.item;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;

import java.util.function.Consumer;

/**
 * The time stick: one grip, two verdicts.
 *
 * <p>Right-clicking a creature applies the dial's sentence - prune a variant
 * out of the timeline, or slow its time for twenty seconds. Sneak and click at
 * open air to flip the dial; the dial is carried on the item stack itself, so
 * two sticks can be set differently and stay that way.</p>
 */
public class TimeStickItem extends Item {

    public TimeStickItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        return com.tvatech.system.TimeStick.use(player, hand);
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display,
            Consumer<Component> lines, TooltipFlag flag) {
        int mode = com.tvatech.system.TimeStick.mode(stack);
        lines.accept(Component.empty());
        lines.accept(TvaGadgetItem.grey("tvatech.tooltip.stick_mode",
                Component.translatable(mode == com.tvatech.system.TimeStick.MODE_STUN
                        ? "tvatech.stick.mode.stun"
                        : "tvatech.stick.mode.prune")
                        .withStyle(mode == com.tvatech.system.TimeStick.MODE_STUN
                                ? ChatFormatting.AQUA : ChatFormatting.GOLD)));
        lines.accept(TvaGadgetItem.grey("tvatech.tip.stick.1"));
        lines.accept(TvaGadgetItem.grey("tvatech.tip.stick.2"));
    }
}
