package com.tvatech.system;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;

/**
 * The Citadel at the End of Time: a black castle with gold in its cracks, on a
 * rock high above the middle of the Void.
 *
 * <p>There is one per world, built the first time somebody gets past Alioth.
 * The gate looks north, towards the landing.</p>
 */
final class CitadelLand {

    private CitadelLand() {}

    /** The level of the ground you walk on. */
    static final int Y = 140;
    /** Half the hall's width, and where it starts and ends. */
    static final int HALL_X = 13;
    static final int HALL_FRONT = -12;
    static final int HALL_BACK = 32;
    private static final int HALL_H = 22;
    static final int LANDING_Z = -44;
    /** Where the desk stands, three steps up. */
    static final int DESK_Z = 22;
    static final int DAIS = 3;
    private static final int FLAGS = 2 | 16;

    static final BlockPos LANDING = new BlockPos(0, Y + 1, LANDING_Z);

    private static double hash(int x, int y, int z) {
        long h = x * 341873128712L + y * 42317861L + z * 132897987541L;
        h = (h ^ (h >>> 31)) * 0x9E3779B97F4A7C15L;
        h = (h ^ (h >>> 29)) * 0xBF58476D1CE4E5B9L;
        return ((h ^ (h >>> 32)) >>> 11) * 0x1.0p-53;
    }

    private static void put(ServerLevel level, int x, int y, int z, Block block) {
        level.setBlock(new BlockPos(x, y, z), block.defaultBlockState(), FLAGS);
    }

    private static void box(ServerLevel level, int x0, int y0, int z0, int x1, int y1, int z1, Block block) {
        for (int x = x0; x <= x1; x++) {
            for (int y = y0; y <= y1; y++) {
                for (int z = z0; z <= z1; z++) {
                    put(level, x, y, z, block);
                }
            }
        }
    }

    /** Old black stone, with veins of gold where it was broken and mended. */
    private static Block stone(int x, int y, int z) {
        double vein = Math.sin(x * 0.55 + Math.sin(y * 0.31) * 2.2 + z * 0.4) + Math.sin(y * 0.47 - z * 0.6 + x * 0.2);
        if (Math.abs(vein) < 0.05) {
            return Blocks.GOLD_BLOCK;
        }
        double n = hash(x, y, z);
        return n < 0.12 ? Blocks.CRACKED_POLISHED_BLACKSTONE_BRICKS : n < 0.2 ? Blocks.DEEPSLATE_BRICKS
                : n < 0.24 ? Blocks.GILDED_BLACKSTONE : Blocks.POLISHED_BLACKSTONE_BRICKS;
    }

    static boolean isBuilt(ServerLevel level) {
        BlockPos mark = new BlockPos(0, Y, LANDING_Z);
        level.getChunk(mark);
        return !level.getBlockState(mark).isAir();
    }

    static void ensureBuilt(ServerLevel level) {
        if (isBuilt(level)) {
            return;
        }
        long start = System.nanoTime();
        rock(level);
        hall(level);
        roof(level);
        for (int side = -1; side <= 1; side += 2) {
            tower(level, side * 15, -12, 4, 34, 13);
            tower(level, side * 16, 31, 5, 44, 17);
        }
        tower(level, 0, 40, 7, 54, 24);
        inside(level);
        road(level);
        com.tvatech.TVATech.LOG.info("TVA: built the Citadel in {} ms", (System.nanoTime() - start) / 1_000_000);
    }

    /** The rock it stands on: flat on top, ragged below, longer towards the landing. */
    private static void rock(ServerLevel level) {
        for (int x = -40; x <= 40; x++) {
            for (int z = -54; z <= 58; z++) {
                double width = z < -16 ? 11.0 + Math.max(0.0, (z + 30) * 1.4) : 33.0;
                double dz = z < -16 ? (z + 16) / 37.0 : (z - 8) / 48.0;
                double d = Math.pow(x / width, 2) + dz * dz + (hash(x / 3, 1, z / 3) - 0.5) * 0.22;
                if (d >= 1.0) {
                    continue;
                }
                int deep = 2 + (int) ((1.0 - d) * (z < -16 ? 9.0 : 30.0) + hash(x, 2, z) * 3.0
                        + hash(x / 4, 3, z / 4) * 7.0 * (1.0 - d));
                for (int y = Y - deep; y <= Y; y++) {
                    double n = hash(x, y, z);
                    Block block = y == Y ? n < 0.25 ? Blocks.COBBLED_DEEPSLATE : n < 0.4 ? Blocks.GRAVEL : Blocks.BLACKSTONE
                            : n < 0.03 ? Blocks.GILDED_BLACKSTONE : n < 0.05 ? Blocks.CRYING_OBSIDIAN
                            : n < 0.4 ? Blocks.BLACKSTONE : Blocks.DEEPSLATE;
                    put(level, x, y, z, block);
                }
            }
        }
    }

    private static void hall(ServerLevel level) {
        for (int x = -HALL_X; x <= HALL_X; x++) {
            for (int z = HALL_FRONT; z <= HALL_BACK; z++) {
                boolean carpet = Math.abs(x) <= 1;
                boolean edge = Math.abs(x) == 2;
                put(level, x, Y, z, carpet ? Blocks.WOOL.purple() : edge ? Blocks.GOLD_BLOCK
                        : (x + z) % 2 == 0 ? Blocks.POLISHED_BLACKSTONE : Blocks.POLISHED_DEEPSLATE);
                boolean side = Math.abs(x) == HALL_X;
                boolean end = z == HALL_FRONT || z == HALL_BACK;
                if (!side && !end) {
                    continue;
                }
                for (int y = 1; y <= HALL_H; y++) {
                    boolean window = side && Math.floorMod(z + 1, 6) < 3 && z > HALL_FRONT + 3 && z < HALL_BACK - 2
                            && y > 4 && y < 17 - (Math.floorMod(z + 1, 6) == 1 ? 0 : 1);
                    boolean gate = z == HALL_FRONT && Math.abs(x) <= 3 && y <= 9 - (Math.abs(x) == 3 ? 2 : Math.abs(x) == 2 ? 1 : 0);
                    put(level, x, Y + y, z, gate ? Blocks.AIR
                            : window ? hash(x, y / 2, z) < 0.3 ? Blocks.STAINED_GLASS.magenta() : Blocks.STAINED_GLASS.purple()
                            : stone(x, y, z));
                }
            }
        }
        // Buttresses between the windows.
        for (int side = -1; side <= 1; side += 2) {
            for (int z = HALL_FRONT + 7; z < HALL_BACK - 3; z += 6) {
                for (int y = -1; y <= 17; y++) {
                    int out = y < 7 ? 3 : y < 13 ? 2 : 1;
                    for (int i = 1; i <= out; i++) {
                        put(level, side * (HALL_X + i), Y + y, z, stone(side * (HALL_X + i), y, z));
                    }
                }
            }
        }
        // The big round window behind the desk: the timeline itself, burning.
        for (int x = -9; x <= 9; x++) {
            for (int y = -9; y <= 9; y++) {
                double r = Math.sqrt(x * x + y * y);
                if (r > 9.2) {
                    continue;
                }
                Block block = r > 8.2 ? Blocks.GOLD_BLOCK
                        : Math.abs(r - 5.0) < 0.6 ? Blocks.SHROOMLIGHT
                        : x == 0 || y == 0 || Math.abs(Math.abs(x) - Math.abs(y)) == 0 ? Blocks.GOLD_BLOCK
                        : r < 5.0 ? Blocks.STAINED_GLASS.orange() : Blocks.STAINED_GLASS.purple();
                put(level, x, Y + 13 + y, HALL_BACK, block);
            }
        }
        // The gate's frame.
        for (int side = -1; side <= 1; side += 2) {
            box(level, side * 5, Y + 1, HALL_FRONT - 1, side * 5, Y + 11, HALL_FRONT - 1, Blocks.POLISHED_BASALT);
            put(level, side * 5, Y + 12, HALL_FRONT - 1, Blocks.SHROOMLIGHT);
            put(level, side * 5, Y + 13, HALL_FRONT - 1, Blocks.GOLD_BLOCK);
        }
        box(level, -4, Y + 11, HALL_FRONT - 1, 4, Y + 11, HALL_FRONT - 1, Blocks.GOLD_BLOCK);
    }

    private static void roof(ServerLevel level) {
        for (int z = HALL_FRONT - 1; z <= HALL_BACK + 1; z++) {
            for (int x = -HALL_X - 1; x <= HALL_X + 1; x++) {
                int up = HALL_H + 1 + (HALL_X + 1 - Math.abs(x));
                for (int y = up - 1; y <= up; y++) {
                    put(level, x, Y + y, z, y == up && x == 0 ? Blocks.GOLD_BLOCK
                            : hash(x, y, z) < 0.15 ? Blocks.CRACKED_DEEPSLATE_TILES : Blocks.DEEPSLATE_TILES);
                }
                if (z == HALL_FRONT || z == HALL_BACK) {
                    for (int y = HALL_H + 1; y < up - 1; y++) {
                        put(level, x, Y + y, z, stone(x, y, z));
                    }
                }
            }
            if (Math.floorMod(z, 6) == 0) {
                put(level, 0, Y + HALL_H + HALL_X + 3, z, Blocks.GOLD_BLOCK);
                put(level, 0, Y + HALL_H + HALL_X + 4, z, Blocks.LIGHTNING_ROD.weathering().unaffected());
            }
        }
    }

    /** A round tower with a tall pointed hat. */
    private static void tower(ServerLevel level, int cx, int cz, int radius, int height, int hat) {
        for (int y = -3; y <= height + hat; y++) {
            double r = y <= height ? radius + (y > height - 3 ? 1.0 : 0.0) : (radius + 1.6) * (1.0 - (y - height) / (double) hat);
            int reach = (int) Math.ceil(r);
            for (int x = -reach; x <= reach; x++) {
                for (int z = -reach; z <= reach; z++) {
                    double d = Math.sqrt(x * x + z * z);
                    if (d > r + 0.35 || y <= height && d < r - 1.1 && y != height) {
                        continue;
                    }
                    int px = cx + x;
                    int pz = cz + z;
                    if (Math.abs(px) < HALL_X && pz > HALL_FRONT && pz < HALL_BACK) {
                        continue;
                    }
                    boolean slit = y > 5 && y < height - 5 && y % 9 < 4 && (x == 0 || z == 0);
                    put(level, px, Y + y, pz, y > height ? hash(px, y, pz) < 0.2 ? Blocks.CRACKED_DEEPSLATE_TILES
                            : Blocks.DEEPSLATE_TILES : y == height - 3 ? Blocks.GOLD_BLOCK
                            : slit ? Blocks.SHROOMLIGHT : stone(px, y, pz));
                }
            }
        }
        for (int i = 0; i < 4; i++) {
            put(level, cx, Y + height + hat + i, cz, i < 3 ? Blocks.GOLD_BLOCK : Blocks.LIGHTNING_ROD.weathering().unaffected());
        }
    }

    private static void inside(ServerLevel level) {
        // Pillars with fire-coloured lamps.
        for (int side = -1; side <= 1; side += 2) {
            for (int z = HALL_FRONT + 5; z <= 17; z += 6) {
                int x = side * 8;
                box(level, x - 1, Y + 1, z - 1, x + 1, Y + 1, z + 1, Blocks.POLISHED_BLACKSTONE);
                box(level, x, Y + 2, z, x, Y + HALL_H, z, Blocks.POLISHED_BASALT);
                for (int dx = -1; dx <= 1; dx++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        if (dx != 0 || dz != 0) {
                            put(level, x + dx, Y + 9, z + dz, (dx + dz) % 2 == 0 ? Blocks.GOLD_BLOCK : Blocks.SHROOMLIGHT);
                        }
                    }
                }
                keeper(level, side * 11, z + 3, side);
            }
        }
        // The dais and its steps.
        for (int step = 0; step < DAIS; step++) {
            int wide = 8 - step;
            for (int x = -wide; x <= wide; x++) {
                for (int z = 17 + step; z < HALL_BACK; z++) {
                    put(level, x, Y + 1 + step, z, z == 17 + step ? Blocks.POLISHED_BLACKSTONE_SLAB
                            : step == DAIS - 1 && Math.abs(x) <= 1 ? Blocks.WOOL.purple() : Blocks.POLISHED_DEEPSLATE);
                }
            }
        }
        // The desk, the chair and what is left of a very long life.
        int top = Y + DAIS + 1;
        for (int x = -3; x <= 3; x++) {
            put(level, x, top, DESK_Z, Math.abs(x) == 3 ? Blocks.GOLD_BLOCK : Blocks.CRIMSON_PLANKS);
        }
        put(level, -3, top + 1, DESK_Z, Blocks.LANTERN);
        put(level, 2, top + 1, DESK_Z, Blocks.POTTED_WITHER_ROSE);
        level.setBlock(new BlockPos(0, top, DESK_Z + 2), Blocks.CRIMSON_STAIRS.defaultBlockState()
                .setValue(StairBlock.FACING, Direction.SOUTH), FLAGS);
        for (int side = -1; side <= 1; side += 2) {
            for (int y = 0; y < 4; y++) {
                put(level, side * 5, top + y, HALL_BACK - 3, Blocks.BOOKSHELF);
                put(level, side * 6, top + y - 1, HALL_BACK - 3, Blocks.BOOKSHELF);
            }
        }
        // Rings of light under the roof.
        for (int z : new int[]{-2, 10}) {
            for (int i = 0; i < 32; i++) {
                double a = i * Math.PI / 16.0;
                put(level, (int) Math.round(Math.cos(a) * 5.0), Y + 18, z + (int) Math.round(Math.sin(a) * 5.0),
                        i % 4 == 0 ? Blocks.SHROOMLIGHT : Blocks.GOLD_BLOCK);
            }
        }
    }

    /** One of the Time-Keepers in stone. The second one on the left lost its head. */
    private static void keeper(ServerLevel level, int x, int z, int side) {
        box(level, x, Y + 1, z, x, Y + 1, z, Blocks.CHISELED_POLISHED_BLACKSTONE);
        box(level, x, Y + 2, z, x, Y + 4, z, Blocks.DEEPSLATE_TILES);
        put(level, x, Y + 4, z - 1, Blocks.DEEPSLATE_TILES);
        put(level, x, Y + 4, z + 1, Blocks.DEEPSLATE_TILES);
        if (side < 0 && z > 0 && z < 6) {
            put(level, x + 1, Y + 1, z + 1, Blocks.CHISELED_DEEPSLATE);
            return;
        }
        put(level, x, Y + 5, z, Blocks.CHISELED_DEEPSLATE);
        put(level, x, Y + 6, z, Blocks.GOLD_BLOCK);
    }

    /** From the landing to the gate, with lamps. */
    private static void road(ServerLevel level) {
        for (int z = LANDING_Z - 3; z < HALL_FRONT; z++) {
            int wide = z < LANDING_Z + 4 ? 5 : 3;
            for (int x = -wide; x <= wide; x++) {
                put(level, x, Y - 1, z, Blocks.DEEPSLATE);
                put(level, x, Y, z, Math.abs(x) == wide ? stone(x, 0, z) : hash(x, 0, z) < 0.18
                        ? Blocks.CRACKED_DEEPSLATE_TILES : Blocks.DEEPSLATE_TILES);
                for (int y = 1; y < 6; y++) {
                    put(level, x, Y + y, z, Blocks.AIR);
                }
            }
            if (Math.floorMod(z, 6) == 0 && z > LANDING_Z + 4) {
                for (int side = -1; side <= 1; side += 2) {
                    box(level, side * 4, Y - 1, z, side * 4, Y + 3, z, Blocks.POLISHED_BASALT);
                    put(level, side * 4, Y + 4, z, Blocks.SHROOMLIGHT);
                }
            }
        }
        // The frame of the door home.
        for (int side = -1; side <= 1; side += 2) {
            box(level, side * 3, Y + 1, LANDING_Z - 3, side * 3, Y + 5, LANDING_Z - 3, Blocks.POLISHED_BASALT);
        }
        box(level, -3, Y + 6, LANDING_Z - 3, 3, Y + 6, LANDING_Z - 3, Blocks.GOLD_BLOCK);
    }

    static boolean inHall(net.minecraft.world.entity.Entity entity) {
        return Math.abs(entity.getX() - 0.5) < HALL_X && entity.getZ() > HALL_FRONT + 1 && entity.getZ() < HALL_BACK
                && entity.getY() > Y - 1 && entity.getY() < Y + HALL_H + HALL_X;
    }
}
