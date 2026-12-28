package com.tvatech.system;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import com.tvatech.ModContent;
import com.tvatech.TvaConfig;
import com.tvatech.TvaMessages;
import com.tvatech.util.TvaData;
import com.tvatech.util.TvaEntityName;
import com.tvatech.util.TvaFeedback;
import com.tvatech.util.TvaEntityName;

import java.util.List;
import java.util.Random;

/**
 * Temporal Access Device logic: pinning destinations, jumping through time,
 * keeping track of your variant number and your personal timeline.
 */
public final class TimeTravel {

    private TimeTravel() {}

    private static final Random RANDOM = new Random();

    // NBT keys on the gadget itself
    public static final String KEY_CHARGE = "tva_charge";
    public static final String KEY_PIN_POS = "tva_pin_pos";
    public static final String KEY_PIN_DIM = "tva_pin_dimension";
    public static final String KEY_LAST_HOP = "tva_last_hop";

    // ------------------------------------------------------------------
    // Power (chrono batteries in inventory)
    // ------------------------------------------------------------------

    /** Stored charge is no longer used; gadgets draw power from chrono batteries. */
    public static int charge(ItemStack gadget) {
        return TvaConfig.tempadMaxCharge;
    }

    /** Kept for compatibility (old saves / commands). No-op for gameplay power. */
    public static void setCharge(ItemStack gadget, int value) {
        TvaData.setInt(gadget, KEY_CHARGE, Math.max(0, Math.min(value, TvaConfig.tempadMaxCharge)));
    }

    /** Kept for compatibility. Gameplay power comes from inventory batteries. */
    public static void addCharge(ItemStack gadget, int amount) {
        setCharge(gadget, charge(gadget) + amount);
    }

    /** How many chrono batteries the player is carrying. */
    public static int batteryCount(ServerPlayer player) {
        int total = 0;
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            ItemStack stack = player.getInventory().getItem(i);
            if (stack.is(ModContent.CHRONO_BATTERY.get())) {
                total += stack.getCount();
            }
        }
        return total;
    }

    /** Enough batteries for this, or a Temporal Loom close enough to do without? */
    public static boolean hasPower(ServerPlayer player, int amount) {
        return batteryCount(player) >= amount || TemporalLoom.powers(player) || hasEndless(player);
    }

    /** The battery from the end of time never runs dry. */
    private static boolean hasEndless(ServerPlayer player) {
        return player.getInventory().contains(new ItemStack(ModContent.ENDLESS_BATTERY.get()));
    }

    /** Consumes chrono batteries from inventory. Creative players and people near a running Loom are exempt. */
    public static boolean consumeBatteries(ServerPlayer player, int amount) {
        if (amount <= 0 || player.getAbilities().instabuild || TemporalLoom.powers(player)
                || hasEndless(player)) {
            return true;
        }
        if (batteryCount(player) < amount) {
            return false;
        }
        int left = amount;
        for (int i = 0; i < player.getInventory().getContainerSize() && left > 0; i++) {
            ItemStack stack = player.getInventory().getItem(i);
            if (!stack.is(ModContent.CHRONO_BATTERY.get())) {
                continue;
            }
            int take = Math.min(left, stack.getCount());
            stack.shrink(take);
            left -= take;
        }
        return true;
    }

    // ------------------------------------------------------------------
    // Pinning
    // ------------------------------------------------------------------

    public static boolean hasPin(ItemStack gadget) {
        return TvaData.getIntArray(gadget, KEY_PIN_POS).length == 3;
    }

    public static void setPin(ItemStack gadget, Level level, BlockPos pos) {
        setPin(gadget, level.dimension().location().toString(), pos);
    }

    public static void setPin(ItemStack gadget, String dimensionId, BlockPos pos) {
        TvaData.setIntArray(gadget, KEY_PIN_POS, new int[]{pos.getX(), pos.getY(), pos.getZ()});
        TvaData.setString(gadget, KEY_PIN_DIM, dimensionId);
    }

    public static void clearPin(ItemStack gadget) {
        TvaData.remove(gadget, KEY_PIN_POS);
        TvaData.remove(gadget, KEY_PIN_DIM);
    }

    public static String pinDimension(ItemStack gadget) {
        return TvaData.getString(gadget, KEY_PIN_DIM);
    }

    // ------------------------------------------------------------------
    // Variant numbers
    // ------------------------------------------------------------------

    public static int variant(Entity entity) {
        return TvaData.variantOf(entity);
    }

    public static int bumpVariant(Entity entity) {
        int next = variant(entity) + 1;
        TvaData.setVariant(entity, next);
        return next;
    }

    /** Flags a living thing with a variant number (0 = never scanned). */
    public static void setVariant(Entity entity, int variant) {
        TvaData.setVariant(entity, variant);
    }

    // ------------------------------------------------------------------
    // Timeline log
    // ------------------------------------------------------------------

    public static void log(ServerPlayer player, String entry) {
        TvaData.pushTimeline(player, entry, TvaConfig.timelineLogSize);
        if (TvaConfig.announceTimeline) {
            ServerLevel level = player.serverLevel();
            level.getServer().sendSystemMessage(
                    Component.literal("[" + TvaEntityName.of(player) + "] " + entry));
        }
    }

    public static List<String> log(ServerPlayer player) {
        return TvaData.timeline(player);
    }

    // ------------------------------------------------------------------
    // Hopping
    // ------------------------------------------------------------------

    /**
     * Starts a time jump to the pinned coordinates (or, with nothing pinned,
     * performs a small unanchored "temporal flutter" nearby).
     *
     * <p>Charge and the cooldown are spent immediately; the variant bump and
     * the timeline entry happen on arrival, once the portal has closed behind
     * the player.</p>
     */
    public static boolean hop(ServerPlayer player, ItemStack gadget) {
        return hop(player, gadget, null, null, 0.0F);
    }

    /**
     * The trip a door was dialled for. Where it goes is up to the door, so it
     * does not matter what the traveller holds by the time they walk in.
     */
    static boolean hopTo(ServerPlayer player, ServerLevel level, BlockPos pos, float yaw) {
        ItemStack gadget = findTemPad(player);
        if (!gadget.isEmpty()) {
            setPin(gadget, level, pos);
        }
        return hop(player, gadget, level, pos, yaw);
    }

    /** The TemPad in hand, else any carried one, else an empty stack. */
    private static ItemStack findTemPad(ServerPlayer player) {
        if (player.getMainHandItem().is(ModContent.TEMPAD.get())) {
            return player.getMainHandItem();
        }
        if (player.getOffhandItem().is(ModContent.TEMPAD.get())) {
            return player.getOffhandItem();
        }
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            ItemStack stack = player.getInventory().getItem(i);
            if (stack.is(ModContent.TEMPAD.get())) {
                return stack;
            }
        }
        return ItemStack.EMPTY;
    }

    private static boolean hop(ServerPlayer player, ItemStack gadget, ServerLevel level, BlockPos pos, float yaw) {
        boolean started = startHop(player, gadget, level, pos, yaw);
        if (!started) {
            // The menu sets the clock before asking for the jump, so a refused
            // jump has to drop that flag instead of leaving it set forever.
            EXPLICIT_CLOCK.remove(player.getUUID());
        }
        return started;
    }

    /**
     * Wipes the cooldown stamp so a self-test is not sensitive to when it runs.
     *
     * <p>The cooldown is measured against level game time, which restarts at
     * zero on a fresh world - so on a brand new save the very first jump is
     * refused, and a test that never thought about that reads as a broken
     * gadget rather than a brand new world.</p>
     */
    public static void clearCooldown(ItemStack gadget) {
        TvaData.setInt(gadget, KEY_LAST_HOP, Integer.MIN_VALUE / 2);
    }

    private static boolean startHop(ServerPlayer player, ItemStack gadget,
                                    ServerLevel dialledLevel, BlockPos dialled, float yaw) {
        if (!TvaConfig.allowTemporalHop) {
            TvaFeedback.actionBar(player, TvaMessages.travelDisabled());
            return false;
        }

        if (TheVoid.blocks(player)) {
            return false;
        }

        if (TemporalTravelFX.isTravelling(player)) {
            TvaFeedback.actionBar(player, TvaMessages.alreadyTravelling());
            return false;
        }

        long now = player.serverLevel().getGameTime();
        long lastHop = TvaData.getLong(gadget, KEY_LAST_HOP, 0L);
        if (!gadget.isEmpty() && TvaConfig.hopCooldownTicks > 0 && now - lastHop < TvaConfig.hopCooldownTicks) {
            long remaining = TvaConfig.hopCooldownTicks - (now - lastHop);
            TvaFeedback.actionBar(player, TvaMessages.cooldown(remaining));
            return false;
        }

        if (!hasPower(player, TvaConfig.hopCost)) {
            TvaFeedback.actionBar(player, TvaMessages.outOfCharge());
            return false;
        }

        ServerLevel from = player.serverLevel();
        ServerLevel target = from;
        BlockPos destination;

        if (dialled != null) {
            target = dialledLevel;
            destination = nearestSafe(target, dialled);
        } else if (hasPin(gadget)) {
            String pinnedDim = pinDimension(gadget);
            if (!pinnedDim.equals(from.dimension().location().toString())) {
                target = resolveLevel(from, pinnedDim);
                if (target == null) {
                    TvaFeedback.actionBar(player, TvaMessages.wrongDimension());
                    return false;
                }
            }
            int[] pin = TvaData.getIntArray(gadget, KEY_PIN_POS);
            destination = new BlockPos(pin[0], pin[1], pin[2]);
            if (!isSafe(target, destination)) {
                destination = nearestSafe(target, destination);
            }
        } else {
            // Unpinned TemPad: a short uncontrolled flutter around the player.
            BlockPos base = player.blockPosition();
            destination = nearestSafe(from, base.offset(
                    RANDOM.nextInt(48) - 24,
                    RANDOM.nextInt(16) - 6,
                    RANDOM.nextInt(48) - 24));
        }

        // Spend batteries up front so a second tap cannot double-jump.
        if (!consumeBatteries(player, TvaConfig.hopCost)) {
            TvaFeedback.actionBar(player, TvaMessages.outOfCharge());
            return false;
        }
        if (!gadget.isEmpty()) {
            TvaData.setInt(gadget, KEY_LAST_HOP, (int) now);
        }
        // Every real jump leaves temporal residue, however short the hop.
        TimeGlitch.noteUse(player, player.blockPosition(), destination, TvaConfig.timeShiftHours);

        if (dialled != null) {
            // The door already did the waiting: stepping in is stepping out.
            walkThrough(player, target, destination, yaw);
            onArrived(player, destination);
            return true;
        }

        int duration = TemporalTravelFX.durationTicks();
        if (duration > 0) {
            return TemporalTravelFX.begin(player, target, destination, duration);
        }

        // Animation disabled in the config: move straight away.
        travel(player, target, destination);
        onArrived(player, destination);
        return true;
    }

    /**
     * Resolves a dimension id (for example {@code minecraft:the_nether}) to a
     * loaded level, or {@code null} when no such dimension exists.
     */
    public static ServerLevel resolveLevel(ServerLevel from, String dimensionId) {
        if (from == null || from.getServer() == null || dimensionId == null || dimensionId.isBlank()) {
            return null;
        }
        try {
            ResourceKey<Level> key = ResourceKey.create(Registries.DIMENSION,
                    net.minecraft.resources.ResourceLocation.parse(dimensionId.strip()));
            return from.getServer().getLevel(key);
        } catch (RuntimeException invalid) {
            return null;
        }
    }

    /** Bookkeeping that happens once the player has actually landed. */
    public static void onArrived(ServerPlayer player, BlockPos destination) {
        ServerLevel level = player.serverLevel();
        boolean clockWasChosen = consumeExplicitClock(player);
        if (!clockWasChosen) {
            shiftClock(level);
        } else {
            // Rebuild the world for the moment we just arrived in, so builds
            // from that hour are there and later ones are not.
            long hour = WorldTime.hourIndex(level);
            int rebuilt = Timeline.switchTo(level, hour);
            String moved = com.tvatech.system.TimelineItems.switchTo(level, hour);
            long[] clock = WorldTime.now(level);
            log(player, "Landed on " + WorldTime.format(clock[0], (int) clock[1]) + " - "
                    + rebuilt + " blocks, " + moved + " restored to how they were");
        }
        int variant = bumpVariant(player);
        log(player, "Time jump to " + describe(level, destination) + " - variant #" + variant);
        TvaFeedback.actionBar(player, TvaMessages.hopped(describe(level, destination)));

        // Nausea and the past self that got left behind.
        com.tvatech.system.TemPadMenu.onArrived(player, destination);
        // The projection has opinions about arriving.
        com.tvatech.system.MinutesAI.onArrived(player);
    }

    /** Performs the actual move: a puff of particles here, a portal over there. */
    public static void travel(ServerPlayer player, ServerLevel level, BlockPos destination) {
        ServerLevel from = (ServerLevel) player.level();
        move(player, level, destination, player.getYRot());
        ArrivalPortal.greet(player, from);
    }

    /** The move through a door: you come out of one just behind your back. */
    static void walkThrough(ServerPlayer player, ServerLevel level, BlockPos destination, float yaw) {
        ServerLevel from = (ServerLevel) player.level();
        move(player, level, destination, yaw);
        ArrivalPortal.stepOut(player, from);
    }

    private static void move(ServerPlayer player, ServerLevel level, BlockPos destination, float yaw) {
        ServerLevel from = (ServerLevel) player.level();
        BlockPos origin = player.blockPosition();

        from.sendParticles(ParticleTypes.PORTAL,
                origin.getX() + 0.5, origin.getY() + 1.0, origin.getZ() + 0.5,
                48, 0.6, 1.0, 0.6, 0.08);
        from.playSound(null, origin, SoundEvents.PORTAL_TRIGGER, SoundSource.PLAYERS, 0.8F, 1.2F);

        // Full player teleport (resets the camera and chunk tracking).
        if (player.connection != null) {
            player.teleportTo(level,
                    destination.getX() + 0.5, destination.getY(), destination.getZ() + 0.5,
                    java.util.Set.of(), yaw, player.getXRot());
        } else {
            // A self-test player has no client to teleport.
            player.setPos(destination.getX() + 0.5, destination.getY(), destination.getZ() + 0.5);
            player.setYRot(yaw);
        }

        ServerLevel target = player.serverLevel();
        target.playSound(null, destination, SoundEvents.PORTAL_TRAVEL, SoundSource.PLAYERS, 0.7F, 1.0F);
    }

    /** Time travel nudges the local clock so day/night visibly changes. */
    public static void shiftClock(ServerLevel level) {
        if (!TvaConfig.shiftWorldTime || TvaConfig.timeShiftHours <= 0) {
            return;
        }
        int hours = RANDOM.nextInt(TvaConfig.timeShiftHours * 2 + 1) - TvaConfig.timeShiftHours;
        if (hours == 0) {
            hours = 1;
        }
        WorldTime.shiftHours(level, hours);
    }

    /**
     * Marks a player whose clock was just set explicitly from the menu.
     *
     * <p>The random nudge in {@link #shiftClock} would immediately undo a time
     * the player picked on purpose, so arrival skips it once for them.</p>
     */
    public static void markExplicitClock(ServerPlayer player) {
        EXPLICIT_CLOCK.add(player.getUUID());
    }

    private static boolean consumeExplicitClock(ServerPlayer player) {
        return EXPLICIT_CLOCK.remove(player.getUUID());
    }

    private static final java.util.Set<java.util.UUID> EXPLICIT_CLOCK =
            java.util.concurrent.ConcurrentHashMap.newKeySet();

    // ------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------

    public static String describe(ServerLevel level, BlockPos pos) {
        return "x=" + pos.getX() + " y=" + pos.getY() + " z=" + pos.getZ();
    }

    public static boolean isSafe(ServerLevel level, BlockPos pos) {
        return level.getBlockState(pos).getCollisionShape(level, pos).isEmpty()
                && level.getBlockState(pos.above()).getCollisionShape(level, pos.above()).isEmpty()
                && TvaVault.allows(level, pos);
    }

    /**
     * The ground nearest to a spot: straight down when it hangs in the air,
     * the closest place to stand when it is buried or over something deadly.
     */
    static BlockPos floorSpot(ServerLevel level, BlockPos wanted) {
        if (TemPadMenu.TVA.equals(level.dimension())) {
            return nearestSafe(level, wanted);
        }
        BlockPos near = wanted;
        for (BlockPos at = wanted; isOpen(level, at) && at.getY() > level.getMinBuildHeight(); at = at.below()) {
            if (hasFloor(level, at)) {
                return at;
            }
            if (!isOpen(level, at.below())) {
                // Lava, most likely: look around its surface instead.
                near = at;
            }
        }
        for (int radius = 1; radius <= 24; radius++) {
            BlockPos best = null;
            for (BlockPos at : BlockPos.betweenClosed(near.offset(-radius, -radius, -radius),
                    near.offset(radius, radius, radius))) {
                int reach = Math.max(Math.abs(at.getX() - near.getX()),
                        Math.max(Math.abs(at.getY() - near.getY()), Math.abs(at.getZ() - near.getZ())));
                if (reach == radius && (best == null || at.distSqr(near) < best.distSqr(near))
                        && isOpen(level, at) && hasFloor(level, at)) {
                    best = at.immutable();
                }
            }
            if (best != null) {
                return best;
            }
        }
        return nearestSafe(level, wanted);
    }

    /** Room for a player, and no lava in it. */
    private static boolean isOpen(ServerLevel level, BlockPos pos) {
        return isSafe(level, pos) && !isLava(level, pos) && !isLava(level, pos.above());
    }

    private static boolean isLava(ServerLevel level, BlockPos pos) {
        return level.getFluidState(pos).is(net.minecraft.tags.FluidTags.LAVA);
    }

    /** Something to stand on, or water to float on. */
    private static boolean hasFloor(ServerLevel level, BlockPos pos) {
        BlockPos under = pos.below();
        return !level.getBlockState(under).getCollisionShape(level, under).isEmpty()
                || level.getFluidState(under).is(net.minecraft.tags.FluidTags.WATER);
    }

    /** Searches outwards for somewhere that will not drop the player into lava. */
    public static BlockPos nearestSafe(ServerLevel level, BlockPos wanted) {
        boolean tva = TemPadMenu.TVA.equals(level.dimension());
        if (tva) {
            // Outside that building there is nothing to stand on.
            TvaVault.ensureBuilt(level, new BlockPos(0, TvaVault.FLOOR_Y, 0));
            wanted = TvaVault.inside(wanted);
        }
        if (isSafe(level, wanted)) {
            return wanted;
        }
        for (int radius = 1; radius <= 24; radius++) {
            for (int dx = -radius; dx <= radius; dx++) {
                for (int dy = -radius; dy <= radius; dy++) {
                    for (int dz = -radius; dz <= radius; dz++) {
                        if (Math.max(Math.abs(dx), Math.max(Math.abs(dy), Math.abs(dz))) != radius) {
                            continue;
                        }
                        BlockPos candidate = wanted.offset(dx, dy, dz);
                        if (isSafe(level, candidate)) {
                            return candidate;
                        }
                    }
                }
            }
        }
        return tva ? TvaVault.LANDING : wanted;
    }
}
