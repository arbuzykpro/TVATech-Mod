package com.tvatech.block;

import com.tvatech.system.ResetCharges;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * The reset charge: a placeable block that owes the timeline its own patch of
 * the world back.
 *
 * <p>Physically it is not a full cube - more of a pedestal with a glowing
 * core on top, torch/anvil style. {@link #SHAPE} mirrors the model one to
 * one, so the hitbox hugs the model instead of filling the cell.</p>
 *
 * <p>Placing it (the block item) opens the dial menu; right-clicking the
 * placed block arms the countdown. All of that runs through the interaction
 * wiring in {@link com.tvatech.event.TvaEvents}, so the block itself stays
 * dumb: it is a small monument with a ticking opinion inside
 * ({@link ResetChargeBlockEntity}).</p>
 *
 * <p>Breaking it is always allowed - no correct-tool gate - and breaking an
 * <em>armed</em> charge cancels the countdown through
 * {@link ResetCharges#disarm}; the past never detonates from a block that
 * no longer exists.</p>
 */
public class ResetChargeBlock extends Block implements EntityBlock {

    /** Pedestal footprint, matching the model's base plate. */
    private static final VoxelShape BASE =
            Block.box(1.0, 0.0, 1.0, 15.0, 1.0, 15.0);

    /** The pedestal body the core sits on, built up from the base plate. */
    private static final VoxelShape SHAPE = Shapes.or(
            BASE,
            Block.box(3.0, 1.0, 3.0, 13.0, 4.0, 13.0),
            Block.box(5.0, 4.0, 5.0, 11.0, 6.0, 11.0),
            Block.box(6.0, 6.0, 6.0, 10.0, 10.0, 10.0));

    public ResetChargeBlock(Properties properties) {
        super(properties);
    }

    @Override
    public VoxelShape getShape(BlockState state, net.minecraft.world.level.BlockGetter level,
                               BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    // 26.3: this replaces the older onRemove notification - it runs whenever
    // this block's state is removed/replaced, counted break included.
    @Override
    public void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean movedByPiston) {
        ResetCharges.disarm(level, pos);
        super.affectNeighborsAfterRemoval(state, level, pos, movedByPiston);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new ResetChargeBlockEntity(pos, state);
    }
}
