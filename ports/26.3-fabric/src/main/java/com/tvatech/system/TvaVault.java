package com.tvatech.system;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * Puts the Time Variance Authority into its dimension, once per world.
 *
 * <p>What it looks like is in {@link TvaBuilding}. This class remembers which
 * edition a world has: a world with an older one gets the new building on the
 * next visit, and whatever players kept in the old one ends up in the evidence
 * room.</p>
 */
public final class TvaVault {

    private TvaVault() {}

    /** The building's outer half-width. */
    public static final int R = TvaBuilding.R;
    /** The slab you arrive on. */
    public static final int FLOOR_Y = TvaBuilding.FLOOR;
    /** The highest slab you can stand on. */
    public static final int TOP_Y = TvaBuilding.TOP;
    /** You arrive at the north end of the hall, with the window in front of you. */
    public static final int ARRIVAL_Z = -29;
    /** The floor of the room with the button. */
    public static final int RESET_ROOM_Y = TvaBuilding.BASEMENT;
    /** Wide enough that you never see the border from the window. */
    public static final double BORDER = 300.0;

    /** The block you arrive in. */
    public static final BlockPos LANDING = new BlockPos(0, FLOOR_Y + 1, ARRIVAL_Z);

    /** Raise this when the building changes, and every world gets the new one. */
    private static final int EDITION = 2;

    /**
     * Builds the Authority if it is not there yet, or if it is an older edition.
     *
     * @return true when something was actually built
     */
    public static boolean ensureBuilt(ServerLevel level, BlockPos centre) {
        var data = level.getDataStorage().computeIfAbsent(TYPE);
        // Not saved with the dimension, so it is set again after every restart.
        try {
            level.getWorldBorder().setSize(BORDER);
        } catch (RuntimeException e) {
            com.tvatech.TVATech.LOG.warn("TVA: could not set the world border: {}", e.toString());
        }
        if (data.edition >= EDITION && isStanding(level)) {
            LoomRoom.ensureBuilt(level, false);
            return false;
        }
        long start = System.nanoTime();
        TvaBuilding building = new TvaBuilding(level);
        List<ItemStack> rescued = data.edition > 0 ? building.rescue() : List.of();
        int blocks = building.write();
        building.moveIn(rescued, LANDING);
        LoomRoom.ensureBuilt(level, true);
        com.tvatech.TVATech.LOG.info("TVA: built edition {} ({} blocks, {} stacks rescued) in {} ms",
                EDITION, blocks, rescued.size(), (System.nanoTime() - start) / 1_000_000);
        data.edition = EDITION;
        data.setDirty();
        level.getDataStorage().saveAndJoin();
        return true;
    }

    /** Somebody can be in there without a door: by command, or since before an update. */
    static void tick(MinecraftServer server) {
        LoomRoom.tick(server);
        ServerLevel level = server.getLevel(TemPadMenu.TVA);
        if (level != null && !level.players().isEmpty()) {
            ensureBuilt(level, new BlockPos(0, FLOOR_Y, 0));
        }
    }

    /** The nearest spot to this one that is inside the walls. */
    static BlockPos inside(BlockPos pos) {
        if (TvaOffices.holds(pos) || LoomRoom.holds(pos)) {
            return pos;
        }
        return new BlockPos(
                Math.max(1 - R, Math.min(R - 1, pos.getX())),
                Math.max(RESET_ROOM_Y + 1, Math.min(TvaBuilding.ROOF - 1, pos.getY())),
                Math.max(1 - R, Math.min(R - 1, pos.getZ())));
    }

    /** Can somebody be put here? Always, outside the TVA. In it, there has to be a floor close by. */
    static boolean allows(ServerLevel level, BlockPos pos) {
        if (!TemPadMenu.TVA.equals(level.dimension())) {
            return true;
        }
        if (!inside(pos).equals(pos)) {
            return false;
        }
        for (int down = 1; down <= 4; down++) {
            BlockPos under = pos.offset(0, -down, 0);
            if (!level.getBlockState(under).getCollisionShape(level, under).isEmpty()) {
                return true;
            }
        }
        return false;
    }

    /** One block on the arrival slab is enough. */
    private static boolean isStanding(ServerLevel level) {
        BlockPos probe = new BlockPos(0, FLOOR_Y, ARRIVAL_Z);
        level.getChunk(probe);
        return !level.getBlockState(probe).isAir();
    }

    private static final net.minecraft.world.level.saveddata.SavedDataType<Marker> TYPE =
            new net.minecraft.world.level.saveddata.SavedDataType<>(
                    net.minecraft.resources.Identifier.fromNamespaceAndPath(
                            com.tvatech.TVATech.MODID, "vault"),
                    Marker::new,
                    com.mojang.serialization.Codec.STRING.xmap(Marker::read, Marker::write),
                    net.minecraft.util.datafix.DataFixTypes.LEVEL);

    /** Which edition stands in this world. The first one was saved as "1". */
    private static final class Marker extends SavedData {
        int edition;

        static Marker read(String text) {
            Marker marker = new Marker();
            try {
                marker.edition = Integer.parseInt(text);
            } catch (NumberFormatException e) {
                marker.edition = 0;
            }
            return marker;
        }

        String write() {
            return Integer.toString(edition);
        }
    }
}
