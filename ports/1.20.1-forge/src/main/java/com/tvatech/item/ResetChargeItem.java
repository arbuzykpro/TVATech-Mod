package com.tvatech.item;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import com.tvatech.ModContent;
import com.tvatech.network.TvaNetwork;

import java.util.List;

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
                && context.getLevel() instanceof ServerLevel level
                && context.getPlayer() instanceof ServerPlayer player) {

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
    public void appendHoverText(ItemStack stack, net.minecraft.world.level.Level level,
            List<Component> lines, TooltipFlag flag) {
        lines.add(Component.empty());
        lines.add(TvaGadgetItem.grey("tvatech.tooltip.reset_charge"));
        lines.add(TvaGadgetItem.grey("tvatech.tip.reset.1"));
        lines.add(TvaGadgetItem.grey("tvatech.tip.reset.2"));
    }
}
