package com.tvatech.item;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import com.tvatech.ModContent;
import com.tvatech.network.TvaNetwork;

import java.util.function.Consumer;

/**
 * The block item of the reset charge: placing one opens the dial menu.
 *
 * <p>The menu is opened from the server (the charge belongs to the world, not
 * to the hand that placed it), once the game has confirmed the block actually
 * landed. The screen answers with a configure payload that stores the dial on
 * the charge's block entity.</p>
 */
public class ResetChargeItem extends BlockItem {

    public ResetChargeItem(Block block, Properties properties) {
        super(block, properties);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        InteractionResult result = super.useOn(context);

        if (result.consumesAction()
                && context.getLevel() instanceof net.minecraft.server.level.ServerLevel level
                && context.getPlayer() instanceof net.minecraft.server.level.ServerPlayer player) {

            // Where the block actually landed: one block past the face that
            // was clicked, unless the click happened to be on a charge itself
            // (replaceable ground or an overlapping click).
            BlockPos placed = context.getClickedPos().relative(context.getClickedFace());
            if (level.getBlockState(context.getClickedPos()).is(ModContent.RESET_CHARGE.get())) {
                placed = context.getClickedPos();
            }

            // Read the dial back so a re-place next to an armed one keeps the
            // old value on screen.
            int dial = 0;
            if (level.getBlockEntity(placed) instanceof com.tvatech.block.ResetChargeBlockEntity charge) {
                dial = charge.dial();
            }
            TvaNetwork.sendToPlayer(player, new TvaNetwork.OpenResetChargeMenuPayload(
                    placed.getX(), placed.getY(), placed.getZ(), dial));
        }

        return result;
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display,
            Consumer<Component> lines, TooltipFlag flag) {
        lines.accept(Component.empty());
        lines.accept(TvaGadgetItem.grey("tvatech.tooltip.reset_charge"));
        lines.accept(TvaGadgetItem.grey("tvatech.tip.reset.1"));
        lines.accept(TvaGadgetItem.grey("tvatech.tip.reset.2"));
    }
}
