package com.tvatech.block;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import com.tvatech.ModContent;

/**
 * The block entity of the reset charge: it only remembers the dial.
 *
 * <p>The countdown itself lives in {@link com.tvatech.system.ResetCharges} -
 * this one just has to survive being saved and reloaded while nobody has
 * pressed the button yet.</p>
 */
public class ResetChargeBlockEntity extends BlockEntity {

    /** Chunks owed back to the past. 0 means "the menu was never confirmed". */
    private int dial;

    public ResetChargeBlockEntity(BlockPos pos, BlockState state) {
        super(ModContent.RESET_CHARGE_BE_TYPE.get(), pos, state);
    }

    /** The dialled reset radius, or 0 when the charge is not configured yet. */
    public int dial() {
        return dial;
    }

    /** Stores a dial value from the slider menu (already clamped by the caller). */
    public void setDial(int value) {
        dial = value;
        setChanged();
    }

    @Override
    protected void saveAdditional(net.minecraft.nbt.CompoundTag tag,
            net.minecraft.core.HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putInt("dial", dial);
    }

    @Override
    protected void loadAdditional(net.minecraft.nbt.CompoundTag tag,
            net.minecraft.core.HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        dial = tag.getInt("dial");
    }
}
