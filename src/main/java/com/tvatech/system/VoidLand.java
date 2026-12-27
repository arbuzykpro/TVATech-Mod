package com.tvatech.system;

import com.tvatech.ModContent;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

import java.util.Random;

/**
 * The land in the Void: rolling dead grass, littered with what the Authority
 * pruned.
 *
 * <p>The dimension itself is flat. Each chunk gets its hills and its wreck the
 * first time somebody comes near, and always the same ones, because everything
 * is worked out from where the chunk is. A block at the very bottom marks the
 * chunks that are done.</p>
 */
final class VoidLand {

    private VoidLand() {}

    /** The first empty layer of the flat world below the hills. */
    static final int BASE = 40;
    private static final int MARK_Y = 1;
    private static final int FLAGS = 2 | 16;

    private static final int WRECKS = 8;

    // ------------------------------------------------------------------
    // Hills
    // ------------------------------------------------------------------

    private static double hash(int x, int z, int seed) {
        long h = x * 341873128712L + z * 132897987541L + seed * 1610612741L;
        h = (h ^ (h >>> 31)) * 0x9E3779B97F4A7C15L;
        h = (h ^ (h >>> 29)) * 0xBF58476D1CE4E5B9L;
        return ((h ^ (h >>> 32)) >>> 11) * 0x1.0p-53;
    }

    private static double noise(double x, double z, int seed) {
        int ix = (int) Math.floor(x);
        int iz = (int) Math.floor(z);
        double fx = x - ix;
        double fz = z - iz;
        fx = fx * fx * (3 - 2 * fx);
        fz = fz * fz * (3 - 2 * fz);
        double a = hash(ix, iz, seed) * (1 - fx) + hash(ix + 1, iz, seed) * fx;
        double b = hash(ix, iz + 1, seed) * (1 - fx) + hash(ix + 1, iz + 1, seed) * fx;
        return a * (1 - fz) + b * fz;
    }

    /** Where the ground ends: the y of the first block above it. */
    static int surface(int x, int z) {
        double h = noise(x / 46.0, z / 46.0, 1) * 9.0 + noise(x / 17.0, z / 17.0, 2) * 3.5
                + noise(x / 6.0, z / 6.0, 3) * 0.9;
        return BASE + (int) h;
    }

    // ------------------------------------------------------------------
    // Shaping
    // ------------------------------------------------------------------

    /** Shapes at most {@code most} untouched chunks around a spot, nearest first. */
    static int shapeAround(ServerLevel level, BlockPos centre, int radius, int most) {
        int cx = centre.getX() >> 4;
        int cz = centre.getZ() >> 4;
        int done = 0;
        for (int r = 0; r <= radius; r++) {
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != r) {
                        continue;
                    }
                    if (shape(level, cx + dx, cz + dz) && ++done >= most) {
                        return done;
                    }
                }
            }
        }
        return done;
    }

    static boolean shape(ServerLevel level, int cx, int cz) {
        BlockPos mark = new BlockPos(cx << 4, MARK_Y, cz << 4);
        if (level.getBlockState(mark).is(Blocks.OBSIDIAN)) {
            return false;
        }
        level.setBlock(mark, Blocks.OBSIDIAN.defaultBlockState(), FLAGS);
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int x = cx << 4; x < (cx << 4) + 16; x++) {
            for (int z = cz << 4; z < (cz << 4) + 16; z++) {
                int top = surface(x, z);
                double patch = noise(x / 11.0, z / 11.0, 4) + hash(x, z, 5) * 0.25;
                Block skin = patch < 0.38 ? Blocks.COARSE_DIRT : patch > 0.95 ? Blocks.GRAVEL : Blocks.GRASS_BLOCK;
                for (int y = BASE - 1; y < top; y++) {
                    level.setBlock(at.set(x, y, z), (y == top - 1 ? skin : Blocks.DIRT).defaultBlockState(), FLAGS);
                }
                if (skin == Blocks.COARSE_DIRT && hash(x, z, 6) < 0.05) {
                    level.setBlock(at.set(x, top, z), Blocks.DEAD_BUSH.defaultBlockState(), FLAGS);
                }
            }
        }
        if (hash(cx, cz, 7) < 0.36) {
            wreck(level, cx, cz, (int) (hash(cx, cz, 8) * WRECKS));
        }
        return true;
    }

    /** A level clearing with nothing in the way, for the exit and for landing. */
    static void clear(ServerLevel level, BlockPos centre, int radius) {
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                if (dx * dx + dz * dz > radius * radius + 1) {
                    continue;
                }
                int x = centre.getX() + dx;
                int z = centre.getZ() + dz;
                for (int y = centre.getY() + 14; y >= centre.getY(); y--) {
                    level.setBlock(at.set(x, y, z), Blocks.AIR.defaultBlockState(), FLAGS);
                }
                for (int y = centre.getY() - 1; y >= BASE - 1; y--) {
                    level.setBlock(at.set(x, y, z), (y < centre.getY() - 1 ? Blocks.DIRT
                            : hash(x, z, 9) < 0.5 ? Blocks.COARSE_DIRT : Blocks.GRAVEL).defaultBlockState(), FLAGS);
                }
            }
        }
    }

    /** The way out: a broken TVA doorway with lamps, on a clearing. The door itself is an entity. */
    static void exit(ServerLevel level, BlockPos at) {
        clear(level, at, 10);
        for (int side : new int[]{-3, 3}) {
            for (int y = 0; y < 5; y++) {
                put(level, at.offset(side, y, 0), Blocks.CUT_COPPER.weathering().unaffected());
            }
            put(level, at.offset(side, 5, 0), side < 0 ? Blocks.SHROOMLIGHT : Blocks.CUT_COPPER.weathering().unaffected());
            put(level, at.offset(side, 0, 1), Blocks.CUT_COPPER.weathering().unaffected());
            put(level, at.offset(side, 0, -1), Blocks.CUT_COPPER.weathering().unaffected());
            put(level, at.offset(side, -1, 0), Blocks.SHROOMLIGHT);
        }
        for (int dx = -3; dx <= 1; dx++) {
            put(level, at.offset(dx, 5, 0), Blocks.CUT_COPPER.weathering().unaffected());
        }
        put(level, at.offset(2, 0, 2), Blocks.CUT_COPPER.weathering().unaffected());
    }

    // ------------------------------------------------------------------
    // Wrecks. Each stays inside its own chunk, so no neighbour is ever needed.
    // ------------------------------------------------------------------

    /** Draws in a chunk's own coordinates: x and z from 0 to 15, y from the ground up. */
    private static final class Site {
        final ServerLevel level;
        final int x0;
        final int y0;
        final int z0;
        final Random random;

        Site(ServerLevel level, int cx, int cz) {
            this.level = level;
            this.x0 = cx << 4;
            this.z0 = cz << 4;
            this.y0 = surface(x0 + 8, z0 + 8);
            this.random = new Random((long) (hash(cx, cz, 10) * Long.MAX_VALUE));
        }

        void set(int x, int y, int z, Block block) {
            if (x >= 0 && x < 16 && z >= 0 && z < 16 && y0 + y > 2) {
                put(level, new BlockPos(x0 + x, y0 + y, z0 + z), block);
            }
        }

        void box(int x1, int y1, int z1, int x2, int y2, int z2, Block block) {
            for (int x = x1; x <= x2; x++) {
                for (int y = y1; y <= y2; y++) {
                    for (int z = z1; z <= z2; z++) {
                        set(x, y, z, block);
                    }
                }
            }
        }

        boolean chance(double p) {
            return random.nextDouble() < p;
        }

        void loot(int x, int y, int z) {
            set(x, y, z, Blocks.BARREL);
            if (level.getBlockEntity(new BlockPos(x0 + x, y0 + y, z0 + z)) instanceof Container barrel) {
                fill(barrel, random);
            }
        }
    }

    private static void put(ServerLevel level, BlockPos pos, Block block) {
        level.setBlock(pos, block.defaultBlockState(), FLAGS);
    }

    private static void fill(Container barrel, Random random) {
        Item[] common = {Items.IRON_INGOT, Items.GOLD_INGOT, Items.BREAD, Items.COOKED_BEEF, Items.ARROW, Items.REDSTONE,
                Items.AMETHYST_SHARD, Items.STRING, ModContent.CHRONOVIUM_INGOT.get(), ModContent.CHRONO_BATTERY.get()};
        Item[] rare = {Items.DIAMOND, Items.EMERALD, Items.GOLDEN_APPLE, Items.ENDER_PEARL, Items.CLOCK, Items.SPYGLASS,
                Items.TOTEM_OF_UNDYING, ModContent.VARIANT_JACKET.get(), ModContent.MINUTEMAN_HELMET.get(),
                ModContent.MINUTEMAN_CHESTPLATE.get(), ModContent.MINUTEMAN_LEGGINGS.get(), ModContent.MINUTEMAN_BOOTS.get()};
        int stacks = 4 + random.nextInt(4);
        for (int i = 0; i < stacks; i++) {
            barrel.setItem(random.nextInt(barrel.getContainerSize()),
                    new ItemStack(common[random.nextInt(common.length)], 1 + random.nextInt(5)));
        }
        if (random.nextInt(3) > 0) {
            barrel.setItem(random.nextInt(barrel.getContainerSize()), new ItemStack(rare[random.nextInt(rare.length)]));
        }
    }

    static void wreck(ServerLevel level, int cx, int cz, int kind) {
        Site s = new Site(level, cx, cz);
        switch (kind) {
            case 0 -> ship(s);
            case 1 -> tower(s);
            case 2 -> head(s);
            case 3 -> house(s);
            case 4 -> copter(s);
            case 5 -> bus(s);
            case 6 -> gate(s);
            default -> scrap(s);
        }
    }

    /** A sailing ship, run aground in a place without a sea. */
    private static void ship(Site s) {
        for (int x = 0; x < 16; x++) {
            double t = x / 15.0;
            int half = (int) Math.round(3.4 * Math.sqrt(Math.sin(Math.PI * (0.12 + t * 0.8))));
            int lift = x / 4 - 1;
            for (int y = 0; y < 5; y++) {
                int w = Math.max(0, half - (y == 0 ? 2 : y == 1 ? 1 : 0));
                for (int dz = -w; dz <= w; dz++) {
                    boolean shell = Math.abs(dz) == w || y == 0;
                    boolean deck = y == 3 && !s.chance(0.2);
                    if (shell && !s.chance(0.12)) {
                        s.set(x, y + lift, 8 + dz, y == 4 ? Blocks.STRIPPED_DARK_OAK_LOG : Blocks.DARK_OAK_PLANKS);
                    } else if (deck) {
                        s.set(x, y + lift, 8 + dz, Blocks.SPRUCE_PLANKS);
                    } else {
                        s.set(x, y + lift, 8 + dz, Blocks.AIR);
                    }
                }
            }
        }
        for (int y = 0; y < 12; y++) {
            s.set(7 + y / 6, y + 1, 8, Blocks.SPRUCE_LOG);
        }
        for (int dz = -4; dz <= 4; dz++) {
            s.set(8, 11, 8 + dz, Blocks.SPRUCE_LOG);
            for (int y = 6; y < 11; y++) {
                if (Math.abs(dz) < 4 && !s.chance(0.12 + (11 - y) * 0.09)) {
                    s.set(9, y, 8 + dz, Blocks.WOOL.white());
                }
            }
        }
        s.loot(11, 3, 8);
        s.loot(5, 1, 8);
    }

    /** The top of a skyscraper from a city that never happened. */
    private static void tower(Site s) {
        for (int y = -2; y < 20; y++) {
            int lean = (y + 2) / 5;
            for (int x = 0; x < 9; x++) {
                for (int z = 0; z < 9; z++) {
                    boolean wall = x == 0 || x == 8 || z == 0 || z == 8;
                    boolean column = x % 4 == 0 && z % 4 == 0;
                    boolean floor = Math.floorMod(y, 5) == 0;
                    if (y > 12 && hash(x / 2 + s.x0, z / 2 + s.z0, 20) < (y - 12) / 8.0) {
                        continue;
                    }
                    if (column && wall) {
                        s.set(x + 1 + lean, y, z + 3, Blocks.CONCRETE.lightGray());
                    } else if (floor && !s.chance(0.25)) {
                        s.set(x + 1 + lean, y, z + 3, wall ? Blocks.CONCRETE.lightGray() : Blocks.SMOOTH_STONE);
                    } else if (wall && !s.chance(0.35)) {
                        s.set(x + 1 + lean, y, z + 3, Blocks.STAINED_GLASS.cyan());
                    }
                }
            }
        }
        s.box(2, 0, 7, 2, 2, 8, Blocks.AIR);
        s.loot(5, 1, 6);
        s.loot(7, 6, 9);
    }

    /** The head of some fallen statue, up to its chin in the ground. */
    private static void head(Site s) {
        for (int x = -6; x <= 6; x++) {
            for (int y = -7; y <= 8; y++) {
                for (int z = -5; z <= 5; z++) {
                    double d = x * x / 30.0 + y * y / 56.0 + z * z / 26.0;
                    if (d < 1.0 && d > 0.52) {
                        s.set(8 + x, y + 3, 8 + z, s.chance(0.2) ? Blocks.ANDESITE
                                : s.chance(0.12) ? Blocks.MOSSY_COBBLESTONE : Blocks.STONE);
                    }
                }
            }
        }
        // brow, nose, eyes and mouth look towards -z
        s.box(4, 7, 3, 12, 7, 3, Blocks.SMOOTH_STONE);
        s.box(8, 3, 2, 8, 6, 3, Blocks.SMOOTH_STONE);
        for (int side : new int[]{5, 10}) {
            s.box(side, 5, 3, side + 1, 6, 5, Blocks.AIR);
            s.box(side, 5, 5, side + 1, 6, 5, Blocks.CONCRETE.black());
        }
        s.box(6, 1, 3, 10, 1, 4, Blocks.CONCRETE.black());
        // a way in at the back, for whoever looks behind the face
        s.box(7, 0, 11, 8, 2, 14, Blocks.AIR);
        s.box(6, 0, 7, 10, 2, 9, Blocks.AIR);
        s.loot(8, 0, 7);
    }

    /** Somebody's home, pruned with the kettle on. */
    private static void house(Site s) {
        for (int x = 0; x < 11; x++) {
            for (int z = 0; z < 9; z++) {
                s.set(x + 2, -1, z + 3, Blocks.OAK_PLANKS);
                boolean wall = x == 0 || x == 10 || z == 0 || z == 8;
                boolean corner = (x == 0 || x == 10) && (z == 0 || z == 8);
                for (int y = 0; y < 5; y++) {
                    if (corner) {
                        s.set(x + 2, y, z + 3, Blocks.OAK_LOG);
                    } else if (wall && !s.chance(y * 0.16) && !(z == 0 && x == 5 && y < 2)) {
                        s.set(x + 2, y, z + 3, y == 0 ? Blocks.COBBLESTONE
                                : y == 2 && (x + z) % 3 == 0 ? Blocks.GLASS : Blocks.DYED_TERRACOTTA.white());
                    } else {
                        s.set(x + 2, y, z + 3, Blocks.AIR);
                    }
                }
            }
        }
        for (int i = 0; i < 5; i++) {
            for (int x = 0; x < 11; x++) {
                if (!s.chance(0.45)) {
                    s.set(x + 2, 5 + i, 3 + i, Blocks.BRICKS);
                }
                if (!s.chance(0.7)) {
                    s.set(x + 2, 5 + i, 11 - i, Blocks.BRICKS);
                }
            }
        }
        s.box(11, 0, 10, 11, 9, 10, Blocks.BRICKS);
        s.set(4, 0, 10, Blocks.CRAFTING_TABLE);
        s.set(5, 0, 10, Blocks.CAULDRON);
        s.box(6, 0, 6, 8, 0, 8, Blocks.WOOL.red());
        s.loot(10, 0, 5);
        s.loot(3, 0, 5);
    }

    /** A small yellow helicopter. Its owner is known for his big chin and his glove. */
    private static void copter(Site s) {
        for (int x = -4; x <= 4; x++) {
            for (int y = -3; y <= 3; y++) {
                for (int z = -3; z <= 3; z++) {
                    double d = x * x / 17.0 + y * y / 9.5 + z * z / 9.5;
                    if (d < 1.0) {
                        boolean shell = d > 0.5;
                        boolean glass = shell && x < -1 && y > -2;
                        s.set(5 + x, 3 + y, 8 + z, !shell ? Blocks.AIR : glass ? Blocks.STAINED_GLASS.lightBlue()
                                : y == -1 ? Blocks.CONCRETE.blue() : Blocks.CONCRETE.yellow());
                    }
                }
            }
        }
        s.box(9, 4, 8, 14, 4, 8, Blocks.CONCRETE.yellow());
        s.box(14, 3, 8, 14, 6, 8, Blocks.CONCRETE.blue());
        s.box(5, 6, 8, 5, 7, 8, Blocks.IRON_BLOCK);
        for (int i = -5; i <= 6; i++) {
            s.set(5 + i, 8, 8 + (i > 3 ? 1 : 0), Blocks.SMOOTH_STONE_SLAB);
            s.set(5 + (i < -2 ? 1 : 0), 8, 8 + i, Blocks.SMOOTH_STONE_SLAB);
        }
        s.box(2, -1, 5, 9, -1, 5, Blocks.IRON_BLOCK);
        s.box(2, -1, 11, 9, -1, 11, Blocks.IRON_BLOCK);
        s.box(5, 2, 5, 6, 3, 5, Blocks.AIR);
        s.loot(6, 1, 8);
    }

    /** The 14:05 to nowhere. */
    private static void bus(Site s) {
        for (int x = 1; x < 15; x++) {
            int sink = x > 10 ? 1 : 0;
            for (int z = 5; z < 10; z++) {
                for (int y = 0; y < 5; y++) {
                    boolean side = z == 5 || z == 9 || x == 1 || x == 14;
                    boolean window = side && y >= 2 && y < 4 && (x % 3 != 0 || x == 1 || x == 14);
                    Block block = y == 0 ? Blocks.CONCRETE.gray() : y == 4 ? Blocks.CONCRETE.red()
                            : !side ? Blocks.AIR : window ? s.chance(0.4) ? Blocks.AIR : Blocks.GLASS : Blocks.CONCRETE.red();
                    s.set(x, y + 1 - sink, z, block);
                }
            }
        }
        for (int x : new int[]{3, 4, 11, 12}) {
            for (int z : new int[]{4, 10}) {
                s.box(x, x > 10 ? -1 : 0, z, x, x > 10 ? 0 : 1, z, Blocks.CONCRETE.black());
            }
        }
        s.box(6, 2, 9, 7, 4, 9, Blocks.AIR);
        s.box(8, 2, 6, 9, 2, 6, Blocks.WOOL.blue());
        s.loot(12, 1, 7);
        s.loot(3, 2, 7);
    }

    /** One of the Authority's own doorways, broken in half. */
    private static void gate(Site s) {
        for (int y = 0; y < 11; y++) {
            s.box(3, y, 7, 4, y, 8, y % 4 == 3 ? Blocks.GOLD_BLOCK : Blocks.CUT_COPPER.weathering().unaffected());
            if (y < 6) {
                s.box(11, y, 7, 12, y, 8, y % 4 == 3 ? Blocks.GOLD_BLOCK : Blocks.CUT_COPPER.weathering().unaffected());
            }
        }
        s.box(3, 11, 7, 8, 12, 8, Blocks.CUT_COPPER.weathering().unaffected());
        s.box(9, 0, 11, 13, 1, 12, Blocks.CUT_COPPER.weathering().unaffected());
        s.box(6, 0, 4, 6, 0, 5, Blocks.CUT_COPPER.weathering().unaffected());
        for (int x = 2; x < 14; x++) {
            for (int z = 5; z < 11; z++) {
                s.set(x, -1, z, (x + z) % 2 == 0 ? Blocks.DYED_TERRACOTTA.orange() : Blocks.DYED_TERRACOTTA.brown());
            }
        }
        s.set(7, -1, 7, Blocks.SHROOMLIGHT);
        s.loot(5, 0, 7);
    }

    /** Whatever was left over. */
    private static void scrap(Site s) {
        Block[] junk = {Blocks.IRON_BLOCK, Blocks.BRICKS, Blocks.HAY_BLOCK, Blocks.BOOKSHELF, Blocks.OAK_PLANKS, Blocks.COBBLESTONE,
                Blocks.PURPUR_BLOCK, Blocks.PRISMARINE, Blocks.MELON, Blocks.NOTE_BLOCK, Blocks.TNT, Blocks.CONCRETE.gray(),
                Blocks.QUARTZ_BLOCK, Blocks.CAULDRON, Blocks.TARGET, Blocks.HONEYCOMB_BLOCK};
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                double d = Math.hypot(x - 7.5, z - 7.5);
                int tall = (int) (6.5 - d + s.random.nextDouble() * 2.2);
                for (int y = -1; y < tall; y++) {
                    s.set(x, y, z, junk[s.random.nextInt(junk.length)]);
                }
            }
        }
        s.loot(8, 1, 8);
        s.box(7, 1, 1, 8, 2, 7, Blocks.AIR);
        s.loot(7, 5, 7);
    }
}
