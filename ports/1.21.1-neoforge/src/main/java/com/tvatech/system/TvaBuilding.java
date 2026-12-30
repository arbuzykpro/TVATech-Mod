package com.tvatech.system;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;

/**
 * The drawing of the Time Variance Authority. Identical in every version.
 *
 * <p>The whole place is drawn into memory first and written to the world in one
 * pass, so a block is only ever placed once however many shapes cross it.</p>
 *
 * <p>South (+z) is the way you face when you arrive: a vaulted hall, the three
 * Time-Keepers, and behind them the window over the city. Four storeys of rooms
 * hang off galleries on both sides, joined by a stair core in the middle of each
 * side. The reset room is underneath, down the east core.</p>
 */
final class TvaBuilding {

    /** Half-width of the building. */
    static final int R = 40;
    /** The hall is open from here to the same distance on the other side. */
    static final int HALL = 13;
    static final int FLOOR = 12;
    static final int STOREY = 6;
    static final int TOP = FLOOR + STOREY * 3;
    static final int ROOF = TOP + STOREY;
    static final int BASEMENT = 2;

    private static final int MIN_X = -88;
    private static final int MAX_X = 88;
    private static final int MIN_Z = -44;
    private static final int MAX_Z = 124;
    private static final int MIN_Y = 1;
    private static final int MAX_Y = 100;
    private static final int SIZE_X = MAX_X - MIN_X + 1;
    private static final int SIZE_Z = MAX_Z - MIN_Z + 1;

    // The palette: cream, brown, burnt orange, copper, and warm light.
    private static final String CREAM = "smooth_sandstone";
    private static final String PANEL = "white_terracotta";
    private static final String BROWN = "brown_terracotta";
    private static final String DARK = "brown_concrete";
    private static final String ORANGE = "orange_terracotta";
    private static final String CLAY = "terracotta";
    private static final String COPPER = "waxed_cut_copper";
    private static final String GOLD = "honeycomb_block";
    private static final String WOOD = "stripped_spruce_wood";
    private static final String PLANKS = "spruce_planks";
    private static final String LIGHT = "ochre_froglight";
    private static final String GLOW = "shroomlight";
    private static final String SMOKED = "brown_stained_glass";
    private static final String AMBER = "orange_stained_glass";
    private static final String RAIL = "waxed_cut_copper_slab";
    private static final String COMPUTER = "tvatech:computer";
    private static final String TERMINAL = "tvatech:terminal";

    private final ServerLevel level;
    private final BlockState[] cells = new BlockState[SIZE_X * SIZE_Z * (MAX_Y - MIN_Y + 1)];
    private final Map<String, BlockState> states = new HashMap<>();
    private final List<BlockPos> evidence = new ArrayList<>();

    TvaBuilding(ServerLevel level) {
        this.level = level;
        slabs();
        shell();
        hall();
        vault();
        galleries();
        cores();
        window();
        clockWall();
        keepers();
        bridge();
        rooms();
        resetRoom();
        city();
    }

    /** The barrels in the evidence room, where rescued belongings go. */
    List<BlockPos> evidence() {
        return evidence;
    }

    // ------------------------------------------------------------------
    // Structure
    // ------------------------------------------------------------------

    /** Floors, each with a ceiling layer under the next one so lamps never show upstairs. */
    private void slabs() {
        box(-R, FLOOR - 1, -R, R, FLOOR - 1, R, BROWN);
        for (int y = FLOOR; y <= TOP; y += STOREY) {
            for (int side = -1; side <= 1; side += 2) {
                for (int ax = HALL + 1; ax < R; ax++) {
                    for (int z = -R + 1; z < R; z++) {
                        boolean gallery = ax < 20;
                        String floor = gallery
                                ? ax == HALL + 1 || ax == 18 ? BROWN : (z % 5 == 0 ? CLAY : CREAM)
                                : PLANKS;
                        put(side * ax, y, z, floor);
                        put(side * ax, y + STOREY - 1, z, ceiling(ax, z));
                    }
                }
            }
        }
        box(-R, ROOF, -R, R, ROOF, R, BROWN);
        air(-HALL, ROOF - 1, -R + 1, HALL, ROOF, R - 1);
    }

    /** Pale coffers with a round-ish lamp in every other one. */
    private static String ceiling(int ax, int z) {
        if (ax < 20) {
            int s = Math.floorMod(z, 6);
            return (ax == 16 || ax == 17) && (s == 2 || s == 3) ? LIGHT : PANEL;
        }
        int a = Math.floorMod(ax - 20, 5);
        int b = Math.floorMod(z, 6);
        if (a == 0 || b == 0) {
            return BROWN;
        }
        return (a == 2 || a == 3) && (b == 3) ? LIGHT : PANEL;
    }

    private void shell() {
        for (int y = 1; y <= ROOF; y++) {
            for (int i = -R; i <= R; i++) {
                boolean rib = Math.floorMod(i, 5) == 0;
                String wall = rib ? BROWN : y > FLOOR && (y - FLOOR) % STOREY == 1 ? DARK : PANEL;
                put(-R, y, i, wall);
                put(R, y, i, wall);
                put(i, y, -R, wall);
                put(i, y, R, wall);
            }
        }
        // Nobody walks out through a broken window.
        for (int y = 1; y <= ROOF + 16; y++) {
            for (int i = -R - 1; i <= R + 1; i++) {
                put(-R - 1, y, i, "barrier");
                put(R + 1, y, i, "barrier");
                put(i, y, -R - 1, "barrier");
                put(i, y, R + 1, "barrier");
            }
        }
    }

    private void hall() {
        for (int x = -HALL; x <= HALL; x++) {
            for (int z = -R + 1; z < R; z++) {
                int ax = Math.abs(x);
                String tile = ax <= 3 ? ORANGE : ax == 4 ? BROWN : ax == 11 ? CLAY
                        : z % 6 == 0 ? CLAY : CREAM;
                put(x, FLOOR, z, tile);
            }
        }
        // The clock in the floor, right under the bridge.
        disc(0, FLOOR, 0, 11.4, CREAM);
        ring(0, FLOOR, 0, 11.4, 10.2, COPPER);
        ring(0, FLOOR, 0, 10.2, 9.2, DARK);
        for (int h = 0; h < 12; h++) {
            double a = Math.PI * h / 6;
            line(0, 0, Math.sin(a) * 6.8, -Math.cos(a) * 6.8, Math.sin(a) * 8.6, -Math.cos(a) * 8.6,
                    h % 3 == 0 ? LIGHT : DARK);
        }
        ring(0, FLOOR, 0, 3.2, 2.2, COPPER);
        line(0, 0, 0, 0, 0, 7, DARK);
        line(0, 0, 0, 0, -4.5, 2.6, DARK);
        put(0, FLOOR, 0, LIGHT);

        // Light columns, the full height of the hall.
        for (int side = -1; side <= 1; side += 2) {
            for (int z : COLUMNS) {
                box(side * HALL, FLOOR + 1, z - 1, side * (HALL + 1), ROOF + 4, z + 1, CREAM);
                box(side * HALL, FLOOR + 1, z - 1, side * (HALL + 1), FLOOR + 1, z + 1, DARK);
                for (int y = FLOOR + 3; y <= ROOF + 3; y++) {
                    put(side * HALL, y, z, (y - FLOOR) % STOREY == 0 ? COPPER : AMBER);
                    put(side * (HALL + 1), y, z, (y - FLOOR) % 3 == 1 ? LIGHT : GLOW);
                }
            }
        }
        // Reception, just off the landing, and something green to look at.
        for (int side = -1; side <= 1; side += 2) {
            box(side * 7, FLOOR + 1, -36, side * 10, FLOOR + 1, -33, "air");
            box(side * 6, FLOOR + 1, -34, side * 6, FLOOR + 1, -28, WOOD);
            box(side * 6, FLOOR + 1, -34, side * 10, FLOOR + 1, -34, WOOD);
            box(side * 6, FLOOR + 2, -34, side * 6, FLOOR + 2, -28, "dark_oak_slab");
            put(side * 6, FLOOR + 2, -31, COMPUTER);
            put(side * 8, FLOOR + 1, -31, stairs("spruce", side > 0 ? "west" : "east", true));
            for (int z : new int[]{-23, -14, 14, 23}) {
                box(side * 10, FLOOR + 1, z - 1, side * 11, FLOOR + 1, z + 1, COPPER);
                box(side * 10, FLOOR + 2, z - 1, side * 11, FLOOR + 2, z + 1,
                        "azalea_leaves[persistent=true]");
                box(side * 9, FLOOR + 1, z - 1, side * 9, FLOOR + 1, z + 1,
                        stairs("spruce", side > 0 ? "east" : "west", false));
            }
        }
    }

    private static final int[] COLUMNS = {-36, -27, -18, -9, 9, 18, 27, 36};

    private static int vaultY(int ax) {
        return ROOF + 4 + (int) Math.round(6 * Math.sqrt(1 - ax * ax / 225.0));
    }

    /** The barrel vault: coffers, copper ribs over the columns, a line of light along the top. */
    private void vault() {
        for (int z = -R; z <= R; z++) {
            boolean rib = false;
            for (int c : COLUMNS) {
                rib |= Math.abs(z - c) <= 1;
            }
            rib |= Math.abs(z) <= 1;
            for (int ax = 0; ax <= HALL + 1; ax++) {
                int low = vaultY(ax);
                int high = vaultY(Math.max(0, ax - 1)) + 1;
                for (int side = -1; side <= 1; side += 2) {
                    int x = side * ax;
                    for (int y = low; y <= high; y++) {
                        put(x, y, z, rib ? COPPER : ax % 4 == 0 || z % 3 == 0 ? CLAY : PANEL);
                    }
                    if (rib && ax > 1) {
                        put(x, low - 1, z, COPPER);
                    } else if (!rib && ax % 4 == 2 && z % 3 != 0) {
                        put(x, low, z, LIGHT);
                    }
                    if (Math.abs(z) == R) {
                        for (int y = ROOF; y < low; y++) {
                            put(x, y, z, PANEL);
                        }
                    }
                }
            }
        }
        // The wall between the top gallery and the spring of the vault.
        for (int side = -1; side <= 1; side += 2) {
            for (int z = -R; z <= R; z++) {
                for (int y = ROOF - 1; y <= ROOF + 4; y++) {
                    if (cell(side * (HALL + 1), y, z) == null || y <= ROOF) {
                        put(side * (HALL + 1), y, z, y == ROOF + 1 ? ORANGE : y == ROOF - 1 ? BROWN : PANEL);
                    }
                }
            }
            for (int z : COLUMNS) {
                put(side * (HALL + 1), ROOF - 1, z, LIGHT);
                put(side * (HALL + 1), ROOF, z, GLOW);
            }
        }
    }

    /** Balcony fronts, and the wall the rooms open off. */
    private void galleries() {
        for (int side = -1; side <= 1; side += 2) {
            for (int y = FLOOR; y <= TOP; y += STOREY) {
                for (int z = -R + 1; z < R; z++) {
                    int edge = side * (HALL + 1);
                    boolean column = isColumn(z);
                    if (!column) {
                        put(edge, y + STOREY - 1, z, ORANGE);
                        if (y > FLOOR) {
                            put(edge, y, z, ORANGE);
                            put(edge, y + 1, z, CREAM);
                            put(edge, y + 2, z, RAIL);
                        }
                    }
                    if (Math.abs(z) > 3) {
                        int s = Math.floorMod(z, 7);
                        for (int dy = 1; dy <= 4; dy++) {
                            put(side * 19, y + dy, z,
                                    s == 0 ? WOOD : dy == 1 ? DARK : dy == 4 ? ORANGE : PANEL);
                        }
                    }
                }
                for (int end = -1; end <= 1; end += 2) {
                    // The door to each room, framed in copper.
                    box(side * 19, y + 1, end * 19, side * 19, y + 4, end * 23, COPPER);
                    air(side * 19, y + 1, end * 20, side * 19, y + 3, end * 22);
                    put(side * 19, y + 4, end * 21, LIGHT);
                    // A framed diagram either side of it.
                    int art = Math.floorMod((y - FLOOR) / STOREY * 2 + (side + 1) + (end + 1) / 2, 6);
                    for (int i = 0; i < 2; i++) {
                        int z = end * (i == 0 ? 11 : 31);
                        box(side * 19, y + 2, z - 1, side * 19, y + 3, z + 1, WOOD);
                        put(side * 19, y + 2, z, "tvatech:tva_picture[art=" + (art + i * 3) % 6 + "]");
                    }
                }
                // End walls of the gallery.
                for (int ax = HALL + 2; ax <= 18; ax++) {
                    for (int dy = 1; dy <= 4; dy++) {
                        put(side * ax, y + dy, -R, dy == 2 || dy == 3 ? GLOW : BROWN);
                    }
                }
            }
        }
    }

    private static boolean isColumn(int z) {
        for (int c : COLUMNS) {
            if (Math.abs(z - c) <= 1) {
                return true;
            }
        }
        return false;
    }

    /**
     * The stair core on each side. Every flight is six treads in the same lane,
     * right above the one below it; the other lane is the way back to the gallery.
     */
    private void cores() {
        for (int side = -1; side <= 1; side += 2) {
            String up = side > 0 ? "east" : "west";
            for (int y = FLOOR; y <= TOP; y += STOREY) {
                for (int ax = 19; ax < R; ax++) {
                    for (int dy = 1; dy <= 4; dy++) {
                        String wall = dy == 1 ? DARK : ax % 5 == 0 ? WOOD : dy == 4 ? ORANGE : PANEL;
                        put(side * ax, y + dy, -4, wall);
                        put(side * ax, y + dy, 4, wall);
                    }
                }
                for (int ax = 20; ax < R; ax++) {
                    for (int z = -3; z <= 3; z++) {
                        put(side * ax, y, z, CREAM);
                        put(side * ax, y + STOREY - 1, z, z == 0 && ax % 4 == 0 ? LIGHT : PANEL);
                    }
                }
                // A copper arch where the core meets the gallery.
                for (int z = -3; z <= 3; z++) {
                    put(side * 19, y + 4, z, z % 2 == 0 ? LIGHT : COPPER);
                }
                box(side * 39, y + 1, -2, side * 39, y + 4, 2, ORANGE);
                box(side * 39, y + 2, -1, side * 39, y + 3, 1, GLOW);
                box(side * 36, y + 1, -3, side * 38, y + 1, -3, stairs("spruce", "north", false));
            }
            for (int y = FLOOR; y < TOP; y += STOREY) {
                air(side * 23, y + STOREY - 1, -3, side * 28, y + STOREY, -1);
            }
            for (int y = FLOOR; y < TOP; y += STOREY) {
                for (int k = 1; k <= 6; k++) {
                    int x = side * (22 + k);
                    box(x, y + k, -3, x, y + k, -1, stairs("quartz", up, false));
                    if (k > 1) {
                        box(x, y + k - 1, -3, x, y + k - 1, -1, BROWN);
                    }
                }
                parapet(side * 23, y + STOREY + 1, 0, side * 27, 0);
            }
            box(side * 22, TOP + 1, -3, side * 22, TOP + 1, -1, CREAM);
            box(side * 22, TOP + 2, -3, side * 22, TOP + 2, -1, RAIL);
        }

        // Down to the reset room: the other lane of the east core.
        box(20, 1, -5, R - 1, FLOOR - 1, 5, "gray_concrete");
        air(20, BASEMENT + 1, -3, R - 2, FLOOR - 2, 3);
        box(20, BASEMENT, -3, R - 2, BASEMENT, 3, "polished_deepslate");
        air(23, FLOOR - 1, 1, 32, FLOOR, 3);
        for (int j = 1; j <= 10; j++) {
            int x = 22 + j;
            int y = FLOOR + 1 - j;
            box(x, y, 1, x, y, 3, stairs("quartz", "west", false));
            if (y > BASEMENT + 1) {
                box(x, BASEMENT + 1, 1, x, y - 1, 3, "gray_concrete");
            }
        }
        parapet(23, FLOOR + 1, 0, 32, 0);
        box(33, FLOOR + 1, 0, 33, FLOOR + 1, 3, CREAM);
        box(33, FLOOR + 2, 0, 33, FLOOR + 2, 3, RAIL);
        for (int x = 22; x < R - 2; x += 4) {
            put(x, FLOOR - 3, -4, LIGHT);
            put(x, BASEMENT + 2, -4, GLOW);
        }
    }

    private void parapet(int x0, int y, int z0, int x1, int z1) {
        box(x0, y, z0, x1, y, z1, CREAM);
        box(x0, y + 1, z0, x1, y + 1, z1, RAIL);
    }

    /** The window over the city, the whole height of the hall. */
    private void window() {
        for (int x = -HALL; x <= HALL; x++) {
            int top = vaultY(Math.abs(x));
            for (int y = FLOOR + 1; y < top; y++) {
                boolean frame = y == FLOOR + 1 || Math.abs(x) == HALL || Math.abs(x) == 5
                        || (y - FLOOR) % 9 == 0 || y == top - 1;
                put(x, y, R, frame ? DARK : SMOKED);
            }
        }
        // Every room and gallery on this side gets a view as well.
        for (int side = -1; side <= 1; side += 2) {
            for (int y = FLOOR; y <= TOP; y += STOREY) {
                for (int ax = HALL + 2; ax < R - 1; ax++) {
                    if (ax == 19) {
                        continue;
                    }
                    for (int dy = 2; dy <= 4; dy++) {
                        put(side * ax, y + dy, R, ax % 5 == 0 ? DARK : SMOKED);
                    }
                }
            }
        }
    }

    /** Behind you as you arrive: the big clock, and the three letters. */
    private void clockWall() {
        int z = -R + 1;
        int cy = 33;
        for (int x = -HALL; x <= HALL; x++) {
            for (int y = FLOOR + 1; y < vaultY(Math.abs(x)); y++) {
                put(x, y, z, Math.abs(x) % 4 == 0 ? BROWN : y < FLOOR + 3 ? DARK : ORANGE);
            }
        }
        for (int x = -10; x <= 10; x++) {
            for (int dy = -10; dy <= 10; dy++) {
                double d = Math.sqrt(x * x + dy * dy);
                if (d <= 10.3) {
                    put(x, cy + dy, z, d > 9.2 ? COPPER : d > 8.3 ? DARK : CREAM);
                }
            }
        }
        for (int h = 0; h < 12; h++) {
            double a = Math.PI * h / 6;
            for (double r = 6.2; r <= 7.6; r += 0.5) {
                put((int) Math.round(Math.sin(a) * r), cy + (int) Math.round(Math.cos(a) * r), z,
                        h % 3 == 0 ? GLOW : DARK);
            }
        }
        for (double r = 0; r <= 5.6; r += 0.4) {
            put(0, cy + (int) Math.round(r), z, DARK);
            put((int) Math.round(r * 0.75), cy - (int) Math.round(r * 0.45), z, DARK);
        }
        put(0, cy, z, LIGHT);

        String[][] letters = {
                {"#####", "..#..", "..#..", "..#..", "..#.."},
                {"#...#", "#...#", "#...#", ".#.#.", "..#.."},
                {".###.", "#...#", "#####", "#...#", "#...#"}};
        box(-10, 15, z, 10, 21, z, DARK);
        for (int l = 0; l < 3; l++) {
            for (int row = 0; row < 5; row++) {
                for (int col = 0; col < 5; col++) {
                    if (letters[l][row].charAt(col) == '#') {
                        // Read from inside, looking north, east is on the right.
                        put(-9 + l * 7 + col, 20 - row, z, LIGHT);
                    }
                }
            }
        }
    }

    // ------------------------------------------------------------------
    // The Time-Keepers
    // ------------------------------------------------------------------

    private void keepers() {
        keeper(-8, 31, 13, 0);
        keeper(0, 32, 17, 1);
        keeper(8, 31, 13, 2);
    }

    /** A robed figure facing the hall, hands folded, on a lit plinth. */
    private void keeper(int cx, int cz, int height, int which) {
        int y = FLOOR + 1;
        box(cx - 3, y, cz - 3, cx + 3, y, cz + 3, DARK);
        box(cx - 3, y + 1, cz - 3, cx + 3, y + 1, cz + 3, COPPER);
        for (int x = cx - 2; x <= cx + 2; x += 2) {
            put(x, y, cz - 3, LIGHT);
        }
        int base = y + 2;
        int shoulders = height - 5;
        for (int h = 0; h < height - 4; h++) {
            double t = h / (double) shoulders;
            double w = h >= shoulders - 1 ? 3.2 : 2.9 - 0.9 * t;
            double d = 2.2 - 0.7 * t;
            for (int x = -3; x <= 3; x++) {
                for (int z = -2; z <= 2; z++) {
                    if ((x * x) / (w * w) + (z * z) / (d * d) <= 1.05) {
                        boolean fold = Math.floorMod(x, 2) == 1 && z < 0 && h < shoulders - 2;
                        put(cx + x, base + h, cz + z, fold ? "yellow_terracotta" : GOLD);
                    }
                }
            }
        }
        // Folded arms.
        int hands = base + shoulders - 3;
        box(cx - 2, hands, cz - 2, cx + 2, hands, cz - 2, GOLD);
        put(cx - 3, hands + 1, cz - 1, GOLD);
        put(cx + 3, hands + 1, cz - 1, GOLD);
        put(cx, hands, cz - 3, GOLD);
        // Neck, head, and a different crown each.
        int head = base + height - 4;
        put(cx, head, cz, "yellow_terracotta");
        box(cx - 1, head + 1, cz - 1, cx + 1, head + 3, cz + 1, GOLD);
        put(cx - 1, head + 2, cz - 1, LIGHT);
        put(cx + 1, head + 2, cz - 1, LIGHT);
        put(cx, head + 1, cz - 1, "yellow_terracotta");
        if (which == 0) {
            box(cx - 2, head + 3, cz, cx + 2, head + 4, cz, COPPER);
        } else if (which == 1) {
            box(cx - 2, head + 4, cz, cx + 2, head + 4, cz, COPPER);
            box(cx - 1, head + 5, cz, cx + 1, head + 5, cz, COPPER);
            put(cx, head + 6, cz, COPPER);
        } else {
            for (int side = -1; side <= 1; side += 2) {
                box(cx + side * 2, head + 2, cz, cx + side * 2, head + 5, cz, COPPER);
            }
        }
    }

    /** One bridge across the hall, over the clock. */
    private void bridge() {
        int y = FLOOR + STOREY * 2;
        for (int x = -HALL - 1; x <= HALL + 1; x++) {
            for (int z = -3; z <= 3; z++) {
                boolean edge = Math.abs(z) == 3;
                put(x, y, z, edge ? ORANGE : Math.abs(z) == 2 ? BROWN : CREAM);
                put(x, y - 1, z, edge ? ORANGE : Math.abs(x) % 5 == 0 && z == 0 ? LIGHT : BROWN);
                boolean ends = Math.abs(x) == HALL + 1;
                put(x, y + 1, z, edge ? CREAM : "air");
                put(x, y + 2, z, edge ? RAIL : "air");
                if (!edge && !ends && Math.abs(x) >= HALL - 1) {
                    put(x, y - 2, z, BROWN);
                }
            }
        }
    }

    // ------------------------------------------------------------------
    // The rooms
    // ------------------------------------------------------------------

    /**
     * One room's own coordinates: u runs from the gallery to the outer wall
     * (0-19), v from the stair core to the end of the building (0-34).
     */
    private final class Room {
        final int side;
        final int end;
        final int y;

        Room(int side, int end, int storey) {
            this.side = side;
            this.end = end;
            this.y = FLOOR + storey * STOREY;
        }

        void at(int u, int dy, int v, String state) {
            put(side * (20 + u), y + dy, end * (5 + v), state);
        }

        void fill(int u0, int dy0, int v0, int u1, int dy1, int v1, String state) {
            box(side * (20 + u0), y + dy0, end * (5 + v0), side * (20 + u1), y + dy1, end * (5 + v1), state);
        }

        String out() {
            return side > 0 ? "east" : "west";
        }

        String in() {
            return side > 0 ? "west" : "east";
        }

        String away() {
            return end > 0 ? "south" : "north";
        }

        String back() {
            return end > 0 ? "north" : "south";
        }

        void carpet(String color) {
            fill(1, 1, 1, 18, 1, 33, color + "_carpet");
        }

        /** Takes out the floor above, and gives the gallery upstairs a window in. */
        void twoStoreys() {
            fill(0, STOREY - 1, 0, 19, STOREY, 34, "air");
            fill(-1, STOREY + 1, 14, -1, STOREY + 4, 18, PANEL);
            for (int v = 3; v <= 31; v++) {
                boolean post = v % 4 == 3;
                fill(-1, STOREY + 2, v, -1, STOREY + 3, v, post ? DARK : AMBER);
                at(-1, STOREY + 1, v, DARK);
                at(-1, STOREY + 4, v, ORANGE);
            }
        }
    }

    private void rooms() {
        courtroom(new Room(-1, -1, 0));
        theater(new Room(-1, -1, 2));
        processing(new Room(-1, 1, 0));
        offices(new Room(-1, 1, 1), "orange");
        offices(new Room(-1, 1, 2), "brown");
        lounge(new Room(-1, 1, 3));
        cafeteria(new Room(1, -1, 0));
        offices(new Room(1, -1, 1), "brown");
        armory(new Room(1, -1, 2));
        evidenceRoom(new Room(1, -1, 3));
        archive(new Room(1, 1, 0));
        offices(new Room(1, 1, 2), "orange");
        monitors(new Room(1, 1, 3));
    }

    private void courtroom(Room r) {
        r.twoStoreys();
        r.fill(0, 0, 0, 19, 0, 34, CLAY);
        r.fill(8, 0, 0, 11, 0, 27, ORANGE);
        // Tall timber panels and slots of light all the way round.
        for (int v = 0; v <= 34; v++) {
            r.fill(19, 1, v, 19, 10, v, v % 5 == 2 ? AMBER : v % 5 == 0 ? DARK : WOOD);
            if (v % 5 == 2) {
                r.fill(20, 3, v, 20, 9, v, GLOW);
            }
        }
        for (int u = 0; u <= 19; u++) {
            r.fill(u, 1, 34, u, 10, 34, u % 4 == 1 ? DARK : WOOD);
        }
        // The bench, three steps up, with the mark behind it.
        r.fill(3, 1, 29, 16, 1, 33, DARK);
        r.fill(4, 2, 30, 15, 2, 33, DARK);
        r.fill(4, 2, 29, 15, 3, 29, WOOD);
        r.fill(4, 4, 29, 15, 4, 29, "dark_oak_slab");
        r.fill(8, 2, 28, 11, 3, 28, WOOD);
        r.fill(8, 4, 28, 11, 4, 28, "dark_oak_slab");
        r.at(9, 3, 31, stairs("dark_oak", r.away(), false));
        r.at(10, 3, 31, stairs("dark_oak", r.away(), false));
        for (int u = -4; u <= 5; u++) {
            for (int dy = -4; dy <= 4; dy++) {
                double d = Math.hypot(u - 0.5, dy);
                if (d < 3.9) {
                    r.at(9 + u, 7 + dy, 34, d > 2.8 ? COPPER : d > 1.8 ? DARK : LIGHT);
                }
            }
        }
        // The variant stands here.
        r.fill(8, 0, 21, 11, 0, 24, COPPER);
        r.fill(9, 0, 22, 10, 0, 23, LIGHT);
        for (int u = 7; u <= 12; u += 5) {
            r.fill(u, 1, 21, u, 1, 24, "waxed_cut_copper_slab");
        }
        // Benches for the audience.
        for (int v = 3; v <= 18; v += 3) {
            if (v == 15) {
                continue;
            }
            r.fill(2, 1, v, 7, 1, v, stairs("spruce", r.back(), false));
            r.fill(12, 1, v, 17, 1, v, stairs("spruce", r.back(), false));
        }
        hangingLamps(r, 10, 5, 29);
    }

    private void hangingLamps(Room r, int height, int from, int to) {
        for (int v = from; v <= to; v += 8) {
            for (int u = 5; u <= 14; u += 9) {
                r.fill(u, height - 2, v, u, height, v, "end_rod[facing=down]");
                r.at(u, height - 3, v, LIGHT);
            }
        }
    }

    private void theater(Room r) {
        r.twoStoreys();
        r.fill(0, 0, 0, 19, 0, 34, DARK);
        for (int v = 0; v <= 34; v++) {
            r.fill(19, 1, v, 19, 10, v, v % 6 == 3 ? GLOW : v % 2 == 0 ? BROWN : ORANGE);
        }
        // The screen, with the Sacred Timeline running across it.
        r.fill(1, 1, 34, 18, 10, 34, DARK);
        r.fill(2, 3, 34, 17, 9, 34, "white_concrete");
        for (int u = 2; u <= 17; u++) {
            int wave = (int) Math.round(Math.sin(u * 0.8));
            r.at(u, 6 + wave, 34, LIGHT);
            if (u > 11) {
                r.at(u, Math.min(9, 6 + (u - 10) / 2), 34, GLOW);
            }
        }
        r.fill(1, 1, 31, 18, 1, 33, WOOD);
        // The seats climb away from it.
        for (int row = 0; row < 5; row++) {
            int v = 25 - row * 3 - (row > 1 ? 4 : 0);
            r.fill(3, 1, v, 8, 1, v, stairs("crimson", r.back(), false));
            r.fill(11, 1, v, 16, 1, v, stairs("crimson", r.back(), false));
        }
        r.fill(9, 0, 0, 10, 0, 30, ORANGE);
        // The chair in the middle, under the lamp, and the table it answers to.
        r.fill(8, 0, 27, 11, 0, 29, COPPER);
        r.at(9, 1, 28, stairs("dark_oak", r.back(), false));
        r.at(13, 1, 28, "dark_oak_slab[type=top]");
        r.at(13, 2, 28, COMPUTER);
        hangingLamps(r, 10, 5, 13);
    }

    private void processing(Room r) {
        r.fill(0, 0, 0, 19, 0, 34, CREAM);
        // Take a ticket. A long way round, for no reason at all.
        for (int row = 0; row < 3; row++) {
            int u = 5 + row * 3;
            r.fill(u, 1, row % 2 == 0 ? 3 : 5, u, 1, row % 2 == 0 ? 11 : 13, "dark_oak_fence");
        }
        r.fill(14, 1, 2, 14, 1, 13, WOOD);
        r.fill(14, 2, 2, 14, 2, 13, "dark_oak_slab");
        for (int v = 3; v <= 12; v += 3) {
            r.at(14, 2, v, COMPUTER);
            r.at(16, 1, v, stairs("spruce", r.out(), false));
            r.fill(19, 2, v, 19, 3, v, "tvatech:tva_picture[art=" + v / 3 % 6 + "]");
        }
        // The arch that checks you are not a robot.
        for (int u = 6; u <= 12; u += 6) {
            r.fill(u, 1, 20, u, 4, 21, COPPER);
            r.fill(u, 2, 20, u, 3, 20, GLOW);
        }
        r.fill(6, 4, 20, 12, 4, 21, COPPER);
        r.fill(8, 4, 20, 10, 4, 20, LIGHT);
        r.fill(8, 0, 18, 10, 0, 30, ORANGE);
        // Waiting, facing the window.
        for (int v = 25; v <= 31; v += 3) {
            r.fill(1, 1, v, 6, 1, v, stairs("spruce", r.back(), false));
            r.fill(13, 1, v, 18, 1, v, stairs("spruce", r.back(), false));
        }
        plant(r, 1, 1);
        plant(r, 18, 33);
    }

    private void plant(Room r, int u, int v) {
        r.at(u, 1, v, "brown_glazed_terracotta");
        r.at(u, 2, v, "azalea_leaves[persistent=true]");
    }

    /** Rows of desks, each with its own terminal and a partition nobody asked for. */
    private void offices(Room r, String color) {
        r.carpet(color);
        r.fill(0, 1, 15, 18, 1, 17, "air");
        r.fill(0, 0, 15, 18, 0, 17, CLAY);
        for (int v = 2; v <= 30; v += 5) {
            if (v == 12) {
                continue;
            }
            int row = v > 12 ? v + 1 : v;
            for (int u = 2; u <= 14; u += 6) {
                r.fill(u, 1, row, u + 3, 1, row, "dark_oak_slab[type=top]");
                r.at(u + 1, 2, row, COMPUTER);
                r.at(u + 3, 2, row, u % 4 == 0 ? "candle[candles=2,lit=true]" : "flower_pot");
                r.at(u + 1, 1, row + 1, stairs("spruce", r.away(), false));
                String screen = "orange".equals(color) ? BROWN : ORANGE;
                r.fill(u - 1, 1, row, u - 1, 1, row + 1, screen);
                r.fill(u - 1, 1, row - 1, u + 4, 1, row - 1, screen);
                r.fill(u - 1, 2, row, u - 1, 2, row + 1, "dark_oak_slab");
                r.fill(u - 1, 2, row - 1, u + 4, 2, row - 1, "dark_oak_slab");
            }
        }
        r.fill(19, 1, 3, 19, 3, 13, "bookshelf");
        r.fill(19, 1, 20, 19, 3, 31, "bookshelf");
        for (int v = 5; v <= 29; v += 4) {
            r.fill(19, 1, v, 19, 3, v, WOOD);
        }
        r.fill(19, 1, 15, 19, 2, 17, TERMINAL);
        plant(r, 1, 33);
        plant(r, 18, 33);
    }

    private void cafeteria(Room r) {
        for (int u = 0; u <= 19; u++) {
            for (int v = 0; v <= 34; v++) {
                r.at(u, 0, v, (u / 2 + v / 2) % 2 == 0 ? CREAM : CLAY);
            }
        }
        for (int v = 3; v <= 27; v += 6) {
            if (v == 15) {
                continue;
            }
            for (int u = 2; u <= 11; u += 8) {
                r.fill(u, 1, v, u + 4, 1, v + 1, "dark_oak_slab[type=top]");
                r.fill(u, 1, v - 1, u + 4, 1, v - 1, stairs("spruce", r.back(), false));
                r.fill(u, 1, v + 2, u + 4, 1, v + 2, stairs("spruce", r.away(), false));
                r.at(u + 2, 2, v, "candle[candles=3,lit=true]");
            }
        }
        // The servery, and the automat with the good pie.
        r.fill(16, 1, 2, 16, 1, 13, WOOD);
        r.fill(16, 2, 2, 16, 2, 13, "smooth_quartz_slab");
        for (int v = 3; v <= 12; v += 3) {
            r.at(16, 2, v, "cake");
        }
        for (int v = 1; v <= 14; v++) {
            r.fill(19, 1, v, 19, 1, v, "smoker[facing=" + r.in() + ",lit=false]");
            r.at(19, 3, v, v % 3 == 0 ? LIGHT : COPPER);
        }
        for (int u = 2; u <= 17; u++) {
            r.at(u, 1, 34, COPPER);
            r.at(u, 2, 34, u % 3 == 2 ? COPPER : "barrel[facing=" + r.back() + "]");
            r.at(u, 3, 34, u % 3 == 2 ? COPPER : GLOW);
            r.at(u, 4, 34, ORANGE);
        }
        plant(r, 18, 32);
        plant(r, 1, 32);
    }

    /** Two storeys of everything that ever happened. */
    private void archive(Room r) {
        r.twoStoreys();
        r.fill(0, 0, 0, 19, 0, 34, BROWN);
        r.fill(8, 0, 0, 11, 0, 34, ORANGE);
        for (int v = 2; v <= 31; v += 4) {
            if (v == 14) {
                continue;
            }
            for (int half = 0; half < 2; half++) {
                int u0 = half == 0 ? 2 : 12;
                r.fill(u0, 1, v, u0 + 5, 8, v, "bookshelf");
                r.fill(u0, 9, v, u0 + 5, 9, v, DARK);
                for (int dy = 1; dy <= 9; dy++) {
                    r.at(half == 0 ? 7 : 12, dy, v, dy == 5 ? LIGHT : WOOD);
                    r.at(half == 0 ? 2 : 17, dy, v, WOOD);
                }
                r.fill(u0 + 2, 1, v + 1, u0 + 2, 8, v + 1, "ladder[facing=" + r.away() + "]");
            }
        }
        for (int v = 4; v <= 30; v += 8) {
            r.at(9, 1, v, "dark_oak_slab[type=top]");
            r.at(9, 2, v, "lantern");
            r.at(10, 1, v, "dark_oak_slab[type=top]");
        }
        // The window runs up both storeys here.
        for (int u = 1; u <= 18; u++) {
            r.fill(u, 2, 35, u, 10, 35, u % 5 == 0 ? DARK : SMOKED);
        }
        hangingLamps(r, 10, 8, 30);
    }

    /** Racks of whatever the Minutemen are carrying this week. */
    private void armory(Room r) {
        r.fill(0, 0, 0, 19, 0, 34, "polished_deepslate");
        r.fill(8, 0, 0, 10, 0, 34, ORANGE);
        for (int v = 1; v <= 33; v++) {
            boolean post = v % 4 == 1;
            r.at(19, 1, v, DARK);
            r.at(19, 2, v, post ? COPPER : "tvatech:arc_reactor");
            r.at(19, 3, v, post ? COPPER : AMBER);
            r.at(19, 4, v, post ? COPPER : GLOW);
        }
        for (int v = 3; v <= 31; v += 7) {
            if (v == 17) {
                continue;
            }
            r.fill(3, 1, v, 6, 1, v + 1, COPPER);
            r.fill(3, 2, v, 6, 2, v + 1, "glass");
            r.at(4, 1, v, LIGHT);
            r.fill(12, 1, v, 16, 3, v, "iron_bars");
            r.fill(12, 1, v, 12, 4, v, DARK);
            r.fill(16, 1, v, 16, 4, v, DARK);
            r.fill(13, 4, v, 15, 4, v, LIGHT);
            r.fill(13, 1, v + 1, 15, 1, v + 1, "smithing_table");
        }
        r.fill(1, 1, 34, 18, 4, 34, COPPER);
        for (int u = 3; u <= 15; u += 4) {
            r.fill(u, 1, 34, u + 1, 2, 34, "tvatech:time_door[open=false]");
            r.fill(u, 3, 34, u + 1, 3, 34, GLOW);
        }
    }

    /** Shelves of barrels. Anything rescued from the old building is in here. */
    private void evidenceRoom(Room r) {
        r.fill(0, 0, 0, 19, 0, 34, "smooth_stone");
        for (int v = 3; v <= 31; v += 4) {
            if (v == 15) {
                continue;
            }
            for (int u = 3; u <= 16; u++) {
                if (u == 9 || u == 10) {
                    continue;
                }
                boolean post = u == 3 || u == 8 || u == 11 || u == 16;
                for (int dy = 1; dy <= 3; dy++) {
                    r.at(u, dy, v, post ? DARK : "barrel[facing=" + r.back() + "]");
                    if (!post) {
                        evidence.add(new BlockPos(r.side * (20 + u), r.y + dy, r.end * (5 + v)));
                    }
                }
                r.at(u, 4, v, post ? DARK : "dark_oak_slab");
            }
        }
        r.fill(13, 1, 16, 17, 1, 16, "dark_oak_slab[type=top]");
        r.at(15, 2, 16, COMPUTER);
        r.at(15, 1, 17, stairs("spruce", r.away(), false));
    }

    private void lounge(Room r) {
        r.carpet("orange");
        for (int v = 4; v <= 28; v += 8) {
            r.fill(3, 1, v, 7, 1, v, stairs("spruce", r.back(), false));
            r.fill(3, 1, v + 4, 7, 1, v + 4, stairs("spruce", r.away(), false));
            r.fill(4, 1, v + 2, 6, 1, v + 2, "dark_oak_slab");
            r.fill(12, 1, v, 16, 1, v + 1, "dark_oak_slab[type=top]");
            r.at(14, 2, v, "lantern");
            r.at(12, 1, v + 3, "jukebox");
        }
        r.fill(0, 1, 15, 2, 1, 17, "air");
        r.fill(19, 1, 2, 19, 3, 32, WOOD);
        for (int v = 5; v <= 29; v += 6) {
            r.at(19, 2, v, "tvatech:tva_picture[art=" + v % 6 + "]");
            r.at(19, 3, v, "tvatech:tva_picture[art=" + (v + 3) % 6 + "]");
        }
        plant(r, 1, 1);
        plant(r, 18, 33);
        plant(r, 1, 33);
    }

    /** Where they watch the timeline, hoping it stays one line. */
    private void monitors(Room r) {
        r.fill(0, 0, 0, 19, 0, 34, DARK);
        r.fill(19, 1, 0, 19, 4, 34, "black_concrete");
        for (int v = 0; v <= 34; v++) {
            int main = 2 + (int) Math.round(0.6 + 0.6 * Math.sin(v * 0.45));
            r.at(19, main, v, LIGHT);
            if (v > 20 && v < 31) {
                r.at(19, Math.min(4, main + (v - 20) / 4), v, "redstone_block");
            }
        }
        for (int row = 0; row < 3; row++) {
            int u = 13 - row * 4;
            for (int v = 2; v <= 32; v++) {
                if (v >= 14 && v <= 18) {
                    continue;
                }
                r.at(u, 1, v, v % 4 == 0 ? "tvatech:console" : "dark_oak_slab[type=top]");
                if (v % 4 == 2) {
                    r.at(u, 2, v, COMPUTER);
                    r.at(u - 1, 1, v, stairs("spruce", r.in(), false));
                }
            }
        }
        r.fill(0, 0, 14, 15, 0, 18, ORANGE);
    }

    // ------------------------------------------------------------------
    // The reset room
    // ------------------------------------------------------------------

    /** A round, dark room, one light, and the button. */
    private void resetRoom() {
        int y = BASEMENT;
        for (int x = -20; x <= 20; x++) {
            for (int z = -20; z <= 20; z++) {
                double d = Math.sqrt(x * x + z * z);
                if (d > 20) {
                    continue;
                }
                boolean wall = d > 18.3;
                int slice = (int) Math.floor((Math.atan2(z, x) + Math.PI) / Math.PI * 16);
                for (int dy = 0; dy <= 8; dy++) {
                    String s;
                    if (dy == 0) {
                        s = d < 4.6 ? COPPER : (int) d % 4 == 0 ? COPPER : "polished_deepslate";
                        if ((int) d == 14 && slice % 4 == 0) {
                            s = GLOW;
                        }
                    } else if (dy == 8) {
                        s = d > 10 && d < 12 ? LIGHT : (int) d % 4 == 0 ? COPPER : "gray_concrete";
                    } else if (wall) {
                        s = slice % 4 == 0 && dy > 1 && dy < 7 ? GLOW
                                : slice % 2 == 0 ? "polished_deepslate" : "gray_concrete";
                    } else {
                        s = "air";
                    }
                    put(x, y + dy, z, s);
                }
            }
        }
        box(14, y, -2, 20, y, 2, ORANGE);
        air(17, y + 1, -2, 20, y + 4, 2);

        for (int x = -3; x <= 3; x++) {
            for (int z = -3; z <= 3; z++) {
                if (Math.abs(x) + Math.abs(z) <= 4) {
                    put(x, y + 1, z, DARK);
                }
                if (Math.abs(x) + Math.abs(z) <= 2) {
                    put(x, y + 2, z, COPPER);
                }
            }
        }
        put(0, y + 3, 0, "tvatech:chronovium_block");
        put(0, y + 4, 0, "redstone_block");
        put(0, y + 5, 0, "redstone_torch");
        // Eight desks face it, all of them empty.
        for (int i = 0; i < 8; i++) {
            double a = Math.PI * (i + 0.5) / 4;
            int x = (int) Math.round(Math.cos(a) * 11);
            int z = (int) Math.round(Math.sin(a) * 11);
            put(x, y + 1, z, "tvatech:console");
        }
        put(-8, y + 1, 0, "dark_oak_slab");
    }

    // ------------------------------------------------------------------
    // The city
    // ------------------------------------------------------------------

    /** What you see from the window. It goes on for ever, or at least it looks like it. */
    private void city() {
        Random random = new Random(1893);
        String[] stone = {CLAY, BROWN, "packed_mud", "mud_bricks", ORANGE, "brown_concrete"};
        // The one in the middle, with the crown everybody knows.
        tower(0, 106, 12, 78, CREAM, COPPER, 3, random);
        for (int row = 0; row < 4; row++) {
            int z = 62 + row * 16;
            int low = 14 + row * 11;
            for (int x = -76 + (row % 2) * 9; x <= 76; x += 18) {
                if (Math.abs(x) < 9 + row * 4) {
                    continue;
                }
                int px = x + random.nextInt(5) - 2;
                int pz = z + random.nextInt(7) - 3;
                int radius = 4 + random.nextInt(3);
                int height = low + random.nextInt(18) + Math.abs(x) / 8;
                tower(px, pz, radius, Math.min(height, 84), stone[random.nextInt(stone.length)],
                        stone[random.nextInt(stone.length)], random.nextInt(3), random);
            }
        }
        // Walkways strung between them.
        for (int i = 0; i < 5; i++) {
            int y = 16 + i * 7;
            int z = 66 + i * 11;
            for (int x = -80; x <= 80; x++) {
                if (cell(x, y, z) == null) {
                    put(x, y, z, x % 9 == 0 ? LIGHT : BROWN);
                    put(x, y - 1, z, x % 9 == 4 ? BROWN : null);
                }
            }
        }
    }

    /** A hollow tower. Kinds: 0 round, 1 square with setbacks, 2 round with a saucer, 3 the crown. */
    private void tower(int cx, int cz, int radius, int top, String body, String trim, int kind, Random random) {
        for (int y = MIN_Y; y <= top; y++) {
            double r = radius;
            if (kind == 1 && y > top * 2 / 3) {
                r = radius - 2;
            }
            if (kind >= 2) {
                int from = top - radius;
                if (y > from) {
                    r = radius + 3 - Math.abs(y - from - radius / 2.0) * 0.6;
                } else if (y > from - 4) {
                    r = radius - 1;
                }
            }
            boolean cap = y == top || kind == 1 && y == top * 2 / 3;
            int reach = (int) Math.ceil(r) + 1;
            boolean lit = y % 4 == 1 || y % 4 == 2;
            for (int x = -reach; x <= reach; x++) {
                for (int z = -reach; z <= reach; z++) {
                    double d = kind == 1 ? Math.max(Math.abs(x), Math.abs(z)) : Math.sqrt(x * x + z * z);
                    if (d > r + 0.3 || !cap && d < r - 1.6) {
                        continue;
                    }
                    int face = Math.floorMod(x * 2 + z, 3);
                    String s = y % 12 == 0 ? trim : body;
                    if (!cap && lit && face == 1 && z <= 0) {
                        s = random.nextInt(5) < 2 ? random.nextBoolean() ? LIGHT : GLOW : "black_concrete";
                    }
                    put(cx + x, y, cz + z, s);
                }
            }
        }
        int mast = kind == 3 ? 14 : 5;
        for (int y = top + 1; y <= Math.min(MAX_Y, top + mast); y++) {
            put(cx, y, cz, COPPER);
        }
        put(cx, Math.min(MAX_Y, top + mast), cz, LIGHT);
        if (kind == 3) {
            for (int h = 0; h < 12; h++) {
                double a = Math.PI * h / 6;
                for (int y = top + 1; y <= top + 5; y++) {
                    put(cx + (int) Math.round(Math.sin(a) * 9), y, cz + (int) Math.round(Math.cos(a) * 9),
                            y == top + 5 ? LIGHT : COPPER);
                }
            }
        }
    }

    // ------------------------------------------------------------------
    // Drawing
    // ------------------------------------------------------------------

    private static String stairs(String wood, String facing, boolean flip) {
        String f = flip ? "east".equals(facing) ? "west" : "west".equals(facing) ? "east" : facing : facing;
        return wood + "_stairs[facing=" + f + "]";
    }

    private static int index(int x, int y, int z) {
        return x < MIN_X || x > MAX_X || y < MIN_Y || y > MAX_Y || z < MIN_Z || z > MAX_Z
                ? -1 : ((y - MIN_Y) * SIZE_Z + z - MIN_Z) * SIZE_X + x - MIN_X;
    }

    private BlockState cell(int x, int y, int z) {
        int i = index(x, y, z);
        return i < 0 ? null : cells[i];
    }

    private void put(int x, int y, int z, String state) {
        int i = index(x, y, z);
        if (i >= 0) {
            cells[i] = state == null ? null : state(state);
        }
    }

    private void box(int x0, int y0, int z0, int x1, int y1, int z1, String state) {
        for (int x = Math.min(x0, x1); x <= Math.max(x0, x1); x++) {
            for (int y = Math.min(y0, y1); y <= Math.max(y0, y1); y++) {
                for (int z = Math.min(z0, z1); z <= Math.max(z0, z1); z++) {
                    put(x, y, z, state);
                }
            }
        }
    }

    private void air(int x0, int y0, int z0, int x1, int y1, int z1) {
        box(x0, y0, z0, x1, y1, z1, "air");
    }

    private void disc(int cx, int y, int cz, double r, String state) {
        ring(cx, y, cz, r, -1, state);
    }

    private void ring(int cx, int y, int cz, double outer, double inner, String state) {
        int reach = (int) Math.ceil(outer);
        for (int x = -reach; x <= reach; x++) {
            for (int z = -reach; z <= reach; z++) {
                double d = Math.sqrt(x * x + z * z);
                if (d <= outer && d > inner) {
                    put(cx + x, y, cz + z, state);
                }
            }
        }
    }

    /** A line on the hall floor. */
    private void line(int cx, int cz, double x0, double z0, double x1, double z1, String state) {
        for (int i = 0; i <= 40; i++) {
            double t = i / 40.0;
            put(cx + (int) Math.round(x0 + (x1 - x0) * t), FLOOR,
                    cz + (int) Math.round(z0 + (z1 - z0) * t), state);
        }
    }

    private BlockState state(String name) {
        return states.computeIfAbsent(name, key -> parse(level, key));
    }

    static BlockState parse(ServerLevel level, String key) {
        try {
            return BlockStateParser.parseForBlock(
                    level.holderLookup(Registries.BLOCK), key, false).blockState();
        } catch (CommandSyntaxException e) {
            com.tvatech.TVATech.LOG.error("TVA: no such block here: {}", key);
            return Blocks.STONE.defaultBlockState();
        }
    }

    // ------------------------------------------------------------------
    // Writing
    // ------------------------------------------------------------------

    /** Writes the drawing, clearing whatever stood in the way. */
    int write() {
        BlockState air = Blocks.AIR.defaultBlockState();
        // Clients only: no neighbour updates, and nothing drops as an item.
        int flags = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;
        // The first building stood in the middle of a landscape. Digging that out
        // block by block takes ages, so it goes straight into the chunk.
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        List<BlockPos> joints = new ArrayList<>();
        int written = 0;
        for (int chunkX = MIN_X >> 4; chunkX <= MAX_X >> 4; chunkX++) {
            for (int chunkZ = MIN_Z >> 4; chunkZ <= MAX_Z >> 4; chunkZ++) {
                LevelChunk chunk = level.getChunk(chunkX, chunkZ);
                boolean touched = false;
                boolean cleared = false;
                for (int y = MIN_Y; y <= MAX_Y; y++) {
                    for (int z = Math.max(MIN_Z, chunkZ << 4); z <= Math.min(MAX_Z, (chunkZ << 4) + 15); z++) {
                        for (int x = Math.max(MIN_X, chunkX << 4); x <= Math.min(MAX_X, (chunkX << 4) + 15); x++) {
                            BlockState want = cells[index(x, y, z)];
                            if (want == null) {
                                want = air;
                            }
                            pos.set(x, y, z);
                            BlockState here = chunk.getBlockState(pos);
                            if (here != want) {
                                if (touched && want == air && !here.hasBlockEntity()) {
                                    chunk.getSection(chunk.getSectionIndex(y))
                                            .setBlockState(x & 15, y & 15, z & 15, air, false);
                                    cleared = true;
                                } else {
                                    level.setBlock(pos, want, flags);
                                    touched = true;
                                }
                                written++;
                            }
                            if (want.getBlock() instanceof net.minecraft.world.level.block.CrossCollisionBlock) {
                                joints.add(pos.immutable());
                            }
                        }
                    }
                }
                if (cleared) {
                    Heightmap.primeHeightmaps(chunk, ChunkStatus.FULL.heightmapsAfter());
                    for (ServerPlayer player : level.players()) {
                        player.connection.send(new ClientboundLevelChunkWithLightPacket(
                                chunk, level.getLightEngine(), null, null));
                    }
                }
            }
        }
        // Fences and bars have to look at their neighbours before they connect.
        for (BlockPos joint : joints) {
            BlockState now = level.getBlockState(joint);
            BlockState joined = Block.updateFromNeighbourShapes(now, level, joint);
            if (joined != now) {
                level.setBlock(joint, joined, flags);
            }
        }
        return written;
    }

    // ------------------------------------------------------------------
    // Moving out of the old building
    // ------------------------------------------------------------------

    /** What the first building was made of. Anything else in there was put there by a player. */
    private static final String[] OLD_BLOCKS = {
            "smooth_quartz", "quartz_bricks", "smooth_quartz_slab", "polished_andesite", "quartz_stairs",
            "orange_stained_glass", "sea_lantern", "light_gray_concrete", "gray_concrete", "black_concrete",
            "iron_bars", "redstone_block", "redstone_torch", "gray_stained_glass_pane", "dark_oak_slab",
            "spruce_planks", "candle", "spruce_stairs", "iron_trapdoor", "bookshelf", "polished_blackstone",
            "tvatech:chronovium_block", COMPUTER, "tvatech:console", "tvatech:tva_picture",
            "tvatech:timedoor_field"};

    /** Takes everything players kept or built in the old building. Call before {@link #write()}. */
    List<ItemStack> rescue() {
        List<ItemStack> found = new ArrayList<>();
        Map<Item, Integer> placed = new HashMap<>();
        Set<Block> known = new HashSet<>();
        for (String name : OLD_BLOCKS) {
            known.add(state(name).getBlock());
        }
        int reach = R + 6;
        for (BlockPos pos : BlockPos.betweenClosed(-reach, MIN_Y, -reach, reach, MAX_Y, reach)) {
            BlockState here = level.getBlockState(pos);
            if (here.isAir()) {
                continue;
            }
            if (here.hasBlockEntity() && level.getBlockEntity(pos) instanceof Container box) {
                for (int slot = 0; slot < box.getContainerSize(); slot++) {
                    if (!box.getItem(slot).isEmpty()) {
                        found.add(box.getItem(slot).copy());
                    }
                }
                box.clearContent();
            }
            boolean inside = Math.abs(pos.getX()) < R && Math.abs(pos.getZ()) < R
                    && pos.getY() > MIN_Y && pos.getY() < ROOF;
            Item item = here.getBlock().asItem();
            if (inside && item != Items.AIR && !known.contains(here.getBlock())) {
                placed.merge(item, 1, Integer::sum);
            }
        }
        placed.forEach((item, count) -> {
            int most = new ItemStack(item).getMaxStackSize();
            for (int left = count; left > 0; left -= most) {
                found.add(new ItemStack(item, Math.min(left, most)));
            }
        });
        return found;
    }

    /** Puts rescued things in the evidence room, and brings anybody caught in a wall to the landing. */
    void moveIn(List<ItemStack> things, BlockPos landing) {
        int next = 0;
        for (BlockPos pos : evidence) {
            if (level.getBlockEntity(pos) instanceof Container box) {
                for (int slot = 0; slot < box.getContainerSize() && next < things.size(); slot++) {
                    box.setItem(slot, things.get(next++));
                }
                box.setChanged();
            }
        }
        for (; next < things.size(); next++) {
            Block.popResource(level, landing, things.get(next));
        }
        AABB old = new AABB(-R - 6, MIN_Y - 80, -R - 6, R + 6, MAX_Y, R + 6);
        for (LivingEntity one : level.getEntitiesOfClass(LivingEntity.class, old)) {
            one.teleportTo(landing.getX() + 0.5, landing.getY(), landing.getZ() + 0.5);
        }
    }
}
