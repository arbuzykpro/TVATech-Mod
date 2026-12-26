package com.tvatech.system;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Finds the spot where a time door should stand.
 *
 * <p>The one rule: a door the player cannot see is a broken door. Every spot
 * tried lies within the player's field of view, straight ahead first. Only
 * things you would bump into count as obstacles, so grass, flowers, snow
 * layers and water never push a door away.</p>
 */
final class DoorPlacement {

    private DoorPlacement() {}

    /** Bottom-centre of the door, and the yaw that turns it to the player. */
    record Spot(Vec3 pos, float yaw) {}

    private static final double[] DISTANCES = {3.0, 2.5, 2.0, 3.5, 4.0, 1.6, 1.2};
    /** Degrees off the gaze. The default field of view reaches past 45 each side. */
    private static final int[] ANGLES = {0, 15, -15, 30, -30, 42, -42};
    /** Steps up or down to the floor there. */
    private static final int[] RISES = {0, 1, -1, 2, -2, -3};

    /** @return the best spot in view, or null when the player is walled in */
    static Spot find(ServerPlayer player, ServerLevel level, float width, float height) {
        // A whole door on solid ground; then one hanging in the air, for
        // fliers and ledges; then one whose edges sink into a tight corridor.
        Spot spot = search(player, level, width, height, true);
        if (spot == null) {
            spot = search(player, level, width, height, false);
        }
        if (spot == null) {
            spot = search(player, level, 0.6F, 2.0F, false);
        }
        return spot;
    }

    private static Spot search(ServerPlayer player, ServerLevel level,
                               float width, float height, boolean needsFloor) {
        for (int angle : ANGLES) {
            double gaze = Math.toRadians(player.getYRot() + angle);
            double dx = -Math.sin(gaze);
            double dz = Math.cos(gaze);
            for (double distance : DISTANCES) {
                double x = player.getX() + dx * distance;
                double z = player.getZ() + dz * distance;
                for (int rise : RISES) {
                    if (!needsFloor && rise != 0) {
                        break;
                    }
                    double y = needsFloor
                            ? floorHeight(level, x, player.getBlockY() + rise, z)
                            : player.getY();
                    if (Double.isNaN(y)) {
                        continue;
                    }
                    Vec3 pos = new Vec3(x, y, z);
                    // Rendering convention: the door's front points along (sin, cos).
                    float yaw = (float) Math.toDegrees(Math.atan2(-dx, -dz));
                    if (fits(level, pos, dx, dz, width, height)
                            && visible(player, level, pos, height)) {
                        return new Spot(pos, yaw);
                    }
                }
            }
        }
        return null;
    }

    /** Top of the floor whose surface lies within block {@code y}, or NaN. */
    private static double floorHeight(ServerLevel level, double x, int y, double z) {
        BlockPos at = BlockPos.containing(x, y, z);
        if (!level.isLoaded(at)) {
            return Double.NaN;
        }
        // Slabs, carpets and snow: stand on top of them, inside this block.
        var here = level.getBlockState(at).getCollisionShape(level, at);
        if (!here.isEmpty()) {
            double top = here.max(net.minecraft.core.Direction.Axis.Y);
            return top < 1.0 ? y + top : Double.NaN;
        }
        BlockPos under = at.below();
        var below = level.getBlockState(under).getCollisionShape(level, under);
        return !below.isEmpty() && below.max(net.minecraft.core.Direction.Axis.Y) >= 1.0
                ? y : Double.NaN;
    }

    /** Samples the door's own surface, however it is turned. */
    private static boolean fits(ServerLevel level, Vec3 pos, double dx, double dz,
                                float width, float height) {
        for (int column = -2; column <= 2; column++) {
            double across = column * width * 0.25;
            for (double up = 0.1; up < height; up += 0.45) {
                Vec3 point = new Vec3(pos.x - dz * across, pos.y + up, pos.z + dx * across);
                BlockPos at = BlockPos.containing(point);
                if (!level.isLoaded(at)) {
                    return false;
                }
                Vec3 local = point.subtract(at.getX(), at.getY(), at.getZ());
                for (var box : level.getBlockState(at).getCollisionShape(level, at).toAabbs()) {
                    if (box.contains(local)) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    private static boolean visible(ServerPlayer player, ServerLevel level, Vec3 pos, float height) {
        return level.clip(new ClipContext(player.getEyePosition(), pos.add(0.0, height * 0.55, 0.0),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player))
                .getType() == HitResult.Type.MISS;
    }
}
