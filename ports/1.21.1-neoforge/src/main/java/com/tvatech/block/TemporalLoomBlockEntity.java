package com.tvatech.block;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import com.tvatech.ModContent;

/** Remembers how much time is wound up in a Temporal Loom. */
public class TemporalLoomBlockEntity extends BlockEntity {

    /** Ticks it can still run. */
    private int fuel;
    /** Ticks until an overfed loom goes off; 0 while it is calm. */
    private int fuse;
    /** The spinning rings above it. Never saved. */
    public com.tvatech.entity.LoomEntity rings;

    public TemporalLoomBlockEntity(BlockPos pos, BlockState state) {
        super(ModContent.TEMPORAL_LOOM_BE_TYPE.get(), pos, state);
    }

    public int fuel() {
        return fuel;
    }

    public int fuse() {
        return fuse;
    }

    public void set(int fuel, int fuse) {
        this.fuel = Math.max(0, fuel);
        this.fuse = Math.max(0, fuse);
        if (fuel % 20 == 0 || fuse > 0) {
            setChanged();
        }
    }

    @Override
    protected void saveAdditional(net.minecraft.nbt.CompoundTag tag,
            net.minecraft.core.HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putInt("fuel", fuel);
        tag.putInt("fuse", fuse);
    }

    @Override
    protected void loadAdditional(net.minecraft.nbt.CompoundTag tag,
            net.minecraft.core.HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        fuel = tag.getInt("fuel");
        fuse = tag.getInt("fuse");
    }
}
