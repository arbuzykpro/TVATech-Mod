package com.tvatech.event;

import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityWorldChangeEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import com.tvatech.ModContent;
import com.tvatech.TvaConfig;
import com.tvatech.TvaMessages;
import com.tvatech.block.TimeDoorBlock;
import com.tvatech.system.ChronoFreeze;
import com.tvatech.system.MobileAbilities;
import com.tvatech.system.Pruning;
import com.tvatech.system.TemPadMenu;
import com.tvatech.system.Timeline;
import com.tvatech.system.TimelineItems;
import com.tvatech.system.TimeTravel;
import com.tvatech.system.TvaMarks;
import com.tvatech.system.TvaSelfTest;
import com.tvatech.util.TvaData;
import com.tvatech.util.TvaEntityName;
import com.tvatech.util.TvaFeedback;

/**
 * All gameplay wiring in one place.
 *
 * <p>Fabric has no mod event bus: these are the loader's own callback
 * interfaces, registered once from the entrypoint.</p>
 */
public final class TvaEvents {

    private TvaEvents() {}

    public static void register() {
        // Right clicking with the gadgets.
        UseItemCallback.EVENT.register(TvaEvents::onRightClickItem);
        UseBlockCallback.EVENT.register(TvaEvents::onRightClickBlock);
        UseEntityCallback.EVENT.register(TvaEvents::onEntityInteract);

        // Death must not swallow a worn collar: it pops off and drops.
        ServerLivingEntityEvents.AFTER_DEATH.register((entity, damageSource) ->
                com.tvatech.system.TimeCollar.dropOnDeath(entity));

        // Server tick: portal animation, time doors, timeline catch-up.
        ServerTickEvents.END_SERVER_TICK.register(TvaEvents::onServerTick);
        ServerTickEvents.END_SERVER_TICK.register(TvaEvents::onTimelineSweep);

        // A jump in flight must never outlive the player who started it.
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            ServerPlayer player = handler.getPlayer();
            ChronoFreeze.releaseAllLockedBy(player);
            com.tvatech.system.MinutesAI.clear(player.getUUID());
            com.tvatech.system.TemporalTravelFX.cancel(player.getUUID());
            // The door outlives a logout until its lifetime runs out, so
            // anyone following the owner can still step through.
            com.tvatech.system.TimedoorPortal.openerLeft(player.getUUID());
            com.tvatech.system.MissMinutes.clear(player.getUUID());
            com.tvatech.system.TheVoid.clear(player.getUUID());
            com.tvatech.system.VariantHunts.clear(player.getUUID());
            com.tvatech.system.NexusEvents.clear(player.getUUID());
        });
        // Anything said with the Minutes prefix goes to Miss Minutes.
        net.fabricmc.fabric.api.message.v1.ServerMessageEvents.CHAT_MESSAGE.register((message, sender, params) ->
                com.tvatech.system.MinutesAI.handleChat(sender, message.decoratedContent().getString()));
        ServerEntityWorldChangeEvents.AFTER_PLAYER_CHANGE_WORLD.register((player, origin, destination) ->
                com.tvatech.system.TemporalTravelFX.onDimensionChange(player));

        // /tva admin + testing commands.
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
                com.tvatech.command.TvaCommands.register(dispatcher));

        // The world remembers what it looked like on every day.
        //
        // Breaking is the only block event Fabric exposes; placements and
        // neighbour updates are picked up by the periodic sweep instead, which
        // is the same code path that catches fire, decay and pistons.
        PlayerBlockBreakEvents.BEFORE.register((world, player, pos, state, blockEntity) -> {
            // A time door is held together by the TemPad. It is not something
            // you can mine apart while it is open.
            if (state.is(ModContent.TIMEDOOR_FIELD.get())) {
                world.playSound(null, pos, SoundEvents.BEACON_POWER_SELECT,
                        SoundSource.BLOCKS, 0.4F, 2.0F);
                return false;
            }
            if (world instanceof ServerLevel serverLevel) {
                Timeline.stashBreak(pos, state);
            }
            return true;
        });

        ServerChunkEvents.CHUNK_LOAD.register((world, chunk) ->
                Timeline.onChunkLoaded(world, chunk.getPos()));

        // Dropped items and storage blocks follow the timeline as well.
        ServerEntityEvents.ENTITY_LOAD.register((entity, world) -> TimelineItems.onJoin(world, entity));
        ServerEntityEvents.ENTITY_UNLOAD.register((entity, world) -> TimelineItems.onLeave(world, entity));

        // Optional startup self-check (launch with -Dtva.selftest=true).
        ServerLifecycleEvents.SERVER_STARTED.register(TvaSelfTest::onServerStarted);

        // "Time of death" respawn.
        ServerPlayerEvents.COPY_FROM.register((oldPlayer, newPlayer, alive) -> {
            com.tvatech.system.TvaPortalStyle.copy(oldPlayer, newPlayer);
            com.tvatech.system.MinutesGrudge.copy(oldPlayer, newPlayer);
            com.tvatech.system.VariantHunts.copy(oldPlayer, newPlayer);
        });
        ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) -> respawnToAnchor(newPlayer));
    }

    // ==================================================================
    // Ticks
    // ==================================================================

    private static void onServerTick(net.minecraft.server.MinecraftServer server) {
        // Miss Minutes: projections, hover, and the occasional orientation.
        com.tvatech.system.MinutesAI.tick(server);
        com.tvatech.system.TemporalTravelFX.tick(server);
        // Time doors you can walk through: ripple, notice the player, shut.
        com.tvatech.system.TimedoorPortal.tick(server);
        // Loki-style time slips from heavy TemPad use.
        com.tvatech.system.TimeGlitch.tick(server);
        com.tvatech.system.Noodle.tick(server);
        // Time cells: prisoners drop and drop, and the clock burns hot.
        com.tvatech.system.TheVoid.tick(server);
        com.tvatech.system.TvaStaff.tick(server);
        com.tvatech.system.VariantHunts.tick(server);
        com.tvatech.system.Career.tick(server);
        com.tvatech.system.NexusEvents.tick(server);
        com.tvatech.system.TimeCells.tick(server);
        // Collared creatures file where they stand, for the rewind.
        com.tvatech.system.TimeCollar.tick(server);
        // The reset charge: countdown, then a whole past comes back.
        com.tvatech.system.ResetCharges.tick(server);
        // Miss Minutes runs her orientations.
        com.tvatech.system.MissMinutes.tick(server);
        // Chunks that finished loading since the last tick get the version of
        // themselves that belongs to the current day.
        Timeline.drainPendingChunks(server.overworld());

        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (player.tickCount % 20 == 0) {
                MobileAbilities.tickCooldown(player);
                // Fabric has no crafted event, so a first one of the gadgets
                // surfacing in the inventory is the next best orientation bell.
                com.tvatech.system.MissMinutes.onInventorySeen(player);
            }
            ChronoFreeze.tickFor(player);
        }
    }

    private static void onTimelineSweep(net.minecraft.server.MinecraftServer server) {
        if (!TvaConfig.timelineBlocks || TvaConfig.timelineSweepTicks <= 0) {
            return;
        }
        if (server.getTickCount() == 40) {
            for (ServerLevel level : server.getAllLevels()) {
                long hour = com.tvatech.system.WorldTime.hourIndex(level);
                Timeline.switchTo(level, hour);
                TimelineItems.switchTo(level, hour);
            }
            return;
        }
        if (server.getTickCount() % TvaConfig.timelineSweepTicks == 0) {
            Timeline.sweep(server.overworld());
            TimelineItems.sweep(server.overworld());
        }
    }

    // ==================================================================
    // Interaction
    // ==================================================================

    private static InteractionResultHolder<ItemStack> onRightClickItem(Player player, Level level, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);

        // Charging in mid-air needs sneaking so it never steals a travel tap.
        if (player.isShiftKeyDown() && tryChargeFromHand(player, hand, player.blockPosition())) {
            return InteractionResultHolder.success(stack);
        }

        if (stack.is(ModContent.TEMPAD.get())) {
            if (player instanceof ServerPlayer serverPlayer) {
                TemPadMenu.open(serverPlayer);
            }
            return InteractionResultHolder.success(stack);
        }
        if (stack.is(ModContent.MOBIUS_MOBILE.get())) {
            if (player instanceof ServerPlayer serverPlayer) {
                MobileAbilities.pushState(serverPlayer);
            }
            return InteractionResultHolder.success(stack);
        }
        if (stack.is(ModContent.TVA_BADGE.get())) {
            if (player instanceof ServerPlayer owner) {
                com.tvatech.system.Career.open(owner);
            }
            return InteractionResultHolder.success(stack);
        }
        if (stack.is(ModContent.VARIANT_SCANNER.get())) {
            return InteractionResultHolder.success(stack);
        }

        return InteractionResultHolder.pass(stack);
    }

    private static InteractionResult onRightClickBlock(Player player, Level level, InteractionHand hand,
                                                       BlockHitResult hit) {
        ItemStack stack = player.getItemInHand(hand);
        BlockPos pos = hit.getBlockPos();
        BlockState state = level.getBlockState(pos);

        // Using a storage block starts tracking it, whatever else this click
        // ends up doing.
        if (player instanceof ServerPlayer serverPlayer) {
            TimelineItems.onContainerTouched(serverPlayer.serverLevel(), pos);
        }

        // Feeding or reading a Temporal Loom.
        InteractionResult loom = com.tvatech.system.TemporalLoom.interact(player, level, pos, hand);
        if (loom != InteractionResult.PASS) {
            return loom;
        }

        // A Chrono Battery in either hand tops up the gadget in the other one.
        //
        // Sneaking is required: without it, simply having a battery in your
        // offhand silently ate every block right-click.
        if (player.isShiftKeyDown() && tryChargeFromHand(player, hand, pos)) {
            return InteractionResult.SUCCESS;
        }

        // Arc Reactors are a free charging station.
        if (state.is(ModContent.ARC_REACTOR.get()) && player.isShiftKeyDown()) {
            ItemStack gadget = gadgetInEitherHand(player);
            if (gadget != null) {
                if (player instanceof ServerPlayer serverPlayer) {
                    chargeGadget(serverPlayer, gadget, pos, false);
                }
                return InteractionResult.SUCCESS;
            }
        }

        // Time doors.
        if (state.is(ModContent.TIME_DOOR.get())) {
            ItemStack gadget = gadgetInEitherHand(player);
            if (gadget != null && gadget.is(ModContent.TEMPAD.get())) {
                if (player instanceof ServerPlayer serverPlayer) {
                    TemPadMenu.open(serverPlayer);
                }
                return InteractionResult.SUCCESS;
            }

            // Bare handed: toggle the door.
            TimeDoorBlock.setOpen(level, pos, !state.getValue(TimeDoorBlock.OPEN));
            level.playSound(null, pos,
                    state.getValue(TimeDoorBlock.OPEN) ? SoundEvents.BEACON_DEACTIVATE : SoundEvents.BEACON_ACTIVATE,
                    SoundSource.BLOCKS, 0.7F, 1.2F);
            if (level instanceof ServerLevel serverLevel) {
                serverLevel.sendParticles(ParticleTypes.PORTAL,
                        pos.getX() + 0.5, pos.getY() + 0.9, pos.getZ() + 0.5, 24, 0.4, 0.6, 0.4, 0.05);
            }
            return InteractionResult.SUCCESS;
        }

        // Right-clicking anything with the TemPad opens the destination menu.
        // Sneaking drops a mark where you stand without opening it.
        if (stack.is(ModContent.TEMPAD.get())) {
            if (player instanceof ServerPlayer serverPlayer) {
                if (player.isShiftKeyDown()) {
                    markHere(serverPlayer);
                } else {
                    TemPadMenu.open(serverPlayer);
                }
            }
            return InteractionResult.SUCCESS;
        }

        // The reset charge: right-clicking a placed one dials or arms it.
        return com.tvatech.system.ResetCharges.interactPlaced(player, level, pos);
    }



    private static ItemStack gadgetInEitherHand(Player player) {
        ItemStack main = player.getMainHandItem();
        if (isGadget(main)) {
            return main;
        }
        ItemStack off = player.getOffhandItem();
        return isGadget(off) ? off : null;
    }

    private static boolean isGadget(ItemStack stack) {
        return stack.is(ModContent.TEMPAD.get()) || stack.is(ModContent.MOBIUS_MOBILE.get());
    }

    private static InteractionResult onEntityInteract(Player player, Level level, InteractionHand hand, Entity entity, EntityHitResult hitResult) {
        InteractionResult person = com.tvatech.system.VariantHunts.interact(player, hand, entity);
        if (person != InteractionResult.PASS) {
            return person;
        }
        if (level.isClientSide()) {
            return InteractionResult.PASS;
        }
        if (!(player instanceof ServerPlayer serverPlayer)) {
            return InteractionResult.PASS;
        }
        ItemStack held = player.getItemInHand(hand);
        if (held.is(ModContent.TIME_COLLAR.get())) {
            if (com.tvatech.system.TimeCollar.put(entity, player.getUUID())) {
                if (!serverPlayer.getAbilities().instabuild) {
                    held.shrink(1);
                }
                return InteractionResult.SUCCESS;
            }
            return InteractionResult.PASS;
        }
        if (held.is(ModContent.TIME_COLLAR_REMOTE.get())) {
            return com.tvatech.system.TimeCollar.rewind(entity, player.getUUID())
                    ? InteractionResult.SUCCESS
                    : InteractionResult.PASS;
        }
        if (held.is(ModContent.VARIANT_SCANNER.get())) {
            return scanEntity(serverPlayer, entity, held)
                    ? InteractionResult.SUCCESS
                    : InteractionResult.PASS;
        }
        if (held.is(ModContent.TEMPAD.get())) {
            if (!TvaConfig.allowPruning) {
                TvaFeedback.actionBar(serverPlayer, TvaMessages.pruningDisabled());
            } else if (entity instanceof net.minecraft.world.entity.LivingEntity) {
                com.tvatech.system.Pruning.prune(entity, serverPlayer);
            } else {
                com.tvatech.system.Pruning.pruneNonLiving(entity);
            }
            return InteractionResult.SUCCESS;
        }
        return InteractionResult.PASS;
    }

    private static boolean scanEntity(ServerPlayer player, Entity target, ItemStack scanner) {
        if (!(target instanceof net.minecraft.world.entity.LivingEntity living) || target instanceof Player) {
            return false;
        }
        if (TimeTravel.variant(target) == 0) {
            int variant = 100 + Math.abs(target.getUUID().hashCode() % 900);
            TimeTravel.setVariant(target, variant);
            TvaFeedback.actionBar(player, TvaMessages.scannerTagged(TvaEntityName.of(target), variant));
            player.serverLevel().playSound(null, target.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.9F, 1.6F);
        } else {
            TvaFeedback.actionBar(player, TvaMessages.alreadyScanned(TvaEntityName.of(target), TimeTravel.variant(target)));
        }
        return true;
    }

    private static void markHere(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        BlockPos standing = player.blockPosition();
        BlockPos safe = TimeTravel.nearestSafe(level, standing);
        com.tvatech.system.TvaMarks.add(player, level, safe.getX(), safe.getY(), safe.getZ());
        TvaFeedback.actionBar(player, TvaMessages.markMade(String.valueOf(com.tvatech.system.TvaMarks.of(player).size())));
        level.sendParticles(ParticleTypes.ELECTRIC_SPARK, (double) safe.getX() + 0.5, (double) safe.getY() + 1.0, (double) safe.getZ() + 0.5, 16, 0.4, 0.6, 0.4, 0.02);
        level.playSound(null, safe, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.8F, 1.6F);
    }

    public static void respawnToAnchor(ServerPlayer player) {
        net.minecraft.nbt.CompoundTag anchor = TvaData.anchor(player);
        if (anchor == null) {
            return;
        }
        TvaData.clearAnchor(player);
        String dimString = anchor.getString("dim");
        ServerLevel level = null;
        for (ServerLevel candidate : player.serverLevel().getServer().getAllLevels()) {
            if (candidate.dimension().location().toString().equals(dimString)) {
                level = candidate;
                break;
            }
        }
        if (level == null) {
            return;
        }
        BlockPos wanted = new BlockPos(anchor.getInt("x"), anchor.getInt("y"), anchor.getInt("z"));
        BlockPos safe = TimeTravel.nearestSafe(level, wanted);
        player.teleportTo(level, (double) safe.getX() + 0.5, (double) safe.getY(), (double) safe.getZ() + 0.5, java.util.Set.of(), player.getYRot(), player.getXRot());
        TimeTravel.log(player, "Returned from the void at " + TimeTravel.describe(level, safe));
        TvaFeedback.actionBar(player, TvaMessages.prunedRespawn());
        com.tvatech.system.ArrivalPortal.greet(player, null);
        level.playSound(null, safe, SoundEvents.PORTAL_TRAVEL, SoundSource.PLAYERS, 0.8F, 0.9F);
    }
    /**
     * Legacy hand-charging is disabled in battery-inventory mode: gadgets draw
     * chrono batteries directly from the player's inventory when used.
     */
    private static boolean tryChargeFromHand(Player player, InteractionHand hand, BlockPos pos) {
        // Battery-in-inventory mode: gadgets consume chrono batteries automatically.
        return false;
    }

    /** Legacy Arc Reactor block-charge feedback kept harmlessly inert. */
    private static boolean chargeGadget(ServerPlayer player, ItemStack gadget, BlockPos pos, boolean fromBattery) {
        return false;
    }
}
