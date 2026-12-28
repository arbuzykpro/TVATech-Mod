package com.tvatech.system;

import com.tvatech.ModContent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;

/**
 * Private offices, hanging in the void north of the main building.
 *
 * <p>Each belongs to one person, who may furnish it. They are built when
 * somebody first gets one and never touched again, not even when the building
 * itself is rebuilt.</p>
 */
final class TvaOffices {

    private TvaOffices() {}

    private static final int COLUMNS = 7;
    private static final int ROWS = 4;
    private static final int LEVELS = 6;
    static final int SLOTS = COLUMNS * ROWS * LEVELS;

    /** Half the size of an office, walls included. */
    private static final int W = 8;
    private static final int D = 6;
    private static final int H = 6;
    static final int LOWEST = 14;
    private static final int FLAGS = 2 | 16;

    /** The middle of an office's floor. */
    static BlockPos centre(int slot) {
        int column = slot % COLUMNS;
        int row = slot / COLUMNS / LEVELS;
        int level = slot / COLUMNS % LEVELS;
        // Middle first, then left and right of it.
        int x = (column % 2 == 0 ? column / 2 : -(column + 1) / 2) * 22;
        return new BlockPos(x, LOWEST + level * 12, -72 - row * 18);
    }

    static BlockPos entrance(int slot) {
        return centre(slot).offset(0, 1, -D + 3);
    }

    /** Is this up here with the offices, and not in the main building? */
    static boolean holds(BlockPos pos) {
        return pos.getZ() < -60 && pos.getZ() > -72 - ROWS * 18 && Math.abs(pos.getX()) < 80;
    }

    static boolean isBuilt(ServerLevel level, int slot) {
        BlockPos under = centre(slot).below();
        level.getChunk(under);
        // Worlds from before the rebuilt Authority still have rock around here.
        return level.getBlockState(under).is(Blocks.CUT_COPPER.weathering().unaffected());
    }

    static boolean isExit(ServerLevel level, BlockPos feet) {
        return level.getBlockState(feet.below()).is(Blocks.GOLD_BLOCK);
    }

    /** Builds the first office nobody has yet. */
    static int build(ServerLevel level) {
        for (int slot = 0; slot < SLOTS; slot++) {
            if (!isBuilt(level, slot)) {
                build(level, centre(slot));
                return slot;
            }
        }
        return -1;
    }

    private static void put(ServerLevel level, BlockPos at, Block block) {
        level.setBlock(at, block.defaultBlockState(), FLAGS);
    }

    private static void build(ServerLevel level, BlockPos c) {
        // Room to stand in, and a view from the window, even where there is rock.
        for (BlockPos at : BlockPos.betweenClosed(c.offset(1 - W, 1, 1 - D), c.offset(W - 1, H - 1, D + 5))) {
            if (!level.getBlockState(at).isAir()) {
                put(level, at, Blocks.AIR);
            }
        }
        for (int x = -W; x <= W; x++) {
            for (int z = -D; z <= D; z++) {
                put(level, c.offset(x, -1, z), Blocks.CUT_COPPER.weathering().unaffected());
                boolean rug = Math.abs(x) < 4 && Math.abs(z) < 3;
                boolean rim = rug && (Math.abs(x) == 3 || Math.abs(z) == 2);
                put(level, c.offset(x, 0, z), rim ? Blocks.WOOL.orange() : rug ? Blocks.WOOL.brown()
                        : (x + z) % 2 == 0 ? Blocks.STRIPPED_DARK_OAK_WOOD : Blocks.DARK_OAK_PLANKS);
                boolean lamp = Math.abs(x) == 4 && Math.abs(z) == 3;
                put(level, c.offset(x, H, z), lamp ? Blocks.SHROOMLIGHT : Blocks.SMOOTH_SANDSTONE);
                put(level, c.offset(x, H + 1, z), Blocks.CUT_COPPER.weathering().unaffected());
                if (Math.abs(x) != W && Math.abs(z) != D) {
                    continue;
                }
                for (int y = 1; y < H; y++) {
                    boolean pillar = Math.abs(x) == W && Math.abs(z) == D || z == D && x % 4 == 0;
                    // The south side is one big window, looking at the Authority.
                    boolean window = z == D && !pillar && y > 1;
                    put(level, c.offset(x, y, z), window ? Blocks.STAINED_GLASS.orange() : pillar ? Blocks.STRIPPED_DARK_OAK_LOG
                            : y < 3 ? Blocks.DARK_OAK_PLANKS : Blocks.TERRACOTTA);
                }
            }
        }
        // The way out: a gold plate in a copper doorway.
        for (int x = -2; x <= 2; x++) {
            for (int y = 1; y < H - 1; y++) {
                boolean frame = Math.abs(x) == 2 || y == H - 2;
                put(level, c.offset(x, y, -D), frame ? Blocks.CUT_COPPER.weathering().unaffected() : Blocks.SHROOMLIGHT);
            }
        }
        for (int x = -1; x <= 1; x++) {
            put(level, c.offset(x, 0, -D + 1), Blocks.GOLD_BLOCK);
        }
        // The desk, with somebody important behind it: you.
        for (int x = -2; x <= 2; x++) {
            put(level, c.offset(x, 1, 1), Blocks.DARK_OAK_PLANKS);
        }
        put(level, c.offset(-3, 1, 1), Blocks.STRIPPED_DARK_OAK_LOG);
        put(level, c.offset(3, 1, 1), Blocks.STRIPPED_DARK_OAK_LOG);
        put(level, c.offset(-2, 2, 1), ModContent.COMPUTER.get());
        put(level, c.offset(2, 2, 1), Blocks.LANTERN);
        level.setBlock(c.offset(0, 1, 3), Blocks.DARK_OAK_STAIRS.defaultBlockState()
                .setValue(StairBlock.FACING, Direction.SOUTH), FLAGS);
        // Files on the left, machines on the right.
        for (int z = -3; z <= 3; z++) {
            for (int y = 1; y < 4; y++) {
                put(level, c.offset(-W + 1, y, z), y == 1 && z % 3 == 0 ? Blocks.BARREL : Blocks.BOOKSHELF);
            }
            put(level, c.offset(W - 1, 1, z), z % 3 == 0 ? ModContent.TERMINAL.get() : ModContent.CONSOLE.get());
            if (z % 3 == 0) {
                put(level, c.offset(W - 1, 2, z), ModContent.TERMINAL.get());
            }
        }
        put(level, c.offset(W - 1, 1, D - 1), Blocks.CRAFTING_TABLE);
        put(level, c.offset(-W + 1, 1, D - 1), Blocks.FLOWERING_AZALEA);
        put(level, c.offset(-W + 1, 1, -D + 1), Blocks.FLOWERING_AZALEA);
        put(level, c.offset(W - 1, 1, -D + 1), Blocks.CAULDRON);
    }
}
