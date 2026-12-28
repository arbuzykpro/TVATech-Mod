/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.mojang.brigadier.CommandDispatcher
 *  net.minecraft.commands.CommandSourceStack
 *  net.minecraft.core.BlockPos
 *  net.minecraft.core.particles.ParticleOptions
 *  net.minecraft.core.particles.ParticleTypes
 *  net.minecraft.nbt.CompoundTag
 *  net.minecraft.network.chat.Component
 *  net.minecraft.server.MinecraftServer
 *  net.minecraft.server.level.ServerLevel
 *  net.minecraft.server.level.ServerPlayer
 *  net.minecraft.sounds.SoundEvents
 *  net.minecraft.sounds.SoundSource
 *  net.minecraft.world.InteractionHand
 *  net.minecraft.world.InteractionResult
 *  net.minecraft.world.entity.Entity
 *  net.minecraft.world.entity.LivingEntity
 *  net.minecraft.world.entity.player.Player
 *  net.minecraft.world.item.ItemStack
 *  net.minecraft.world.level.Level
 *  net.minecraft.world.level.LevelAccessor
 *  net.minecraft.world.level.block.state.BlockState
 *  net.minecraft.world.level.block.state.properties.Property
 *  net.minecraftforge.eventbus.api.SubscribeEvent
 *  net.minecraftforge.fml.common.Mod
 *  net.minecraftforge.event.RegisterCommandsEvent
 *  net.minecraftforge.event.ServerChatEvent
 *  net.minecraftforge.event.entity.EntityJoinLevelEvent
 *  net.minecraftforge.event.entity.EntityLeaveLevelEvent
 *  net.minecraftforge.event.entity.living.LivingDeathEvent
 *  net.minecraftforge.event.entity.player.PlayerEvent$PlayerChangedDimensionEvent
 *  net.minecraftforge.event.entity.player.PlayerEvent$PlayerLoggedOutEvent
 *  net.minecraftforge.event.entity.player.PlayerEvent$PlayerRespawnEvent
 *  net.minecraftforge.event.entity.player.PlayerInteractEvent$EntityInteract
 *  net.minecraftforge.event.entity.player.PlayerInteractEvent$EntityInteractSpecific
 *  net.minecraftforge.event.entity.player.PlayerInteractEvent$RightClickBlock
 *  net.minecraftforge.event.entity.player.PlayerInteractEvent$RightClickItem
 *  net.minecraftforge.event.level.BlockEvent$BreakEvent
 *  net.minecraftforge.event.level.ChunkEvent$Load
 *  net.minecraftforge.event.server.ServerStartedEvent
 *  net.minecraftforge.event.TickEvent$Post
 */
package com.tvatech.event;

import com.mojang.brigadier.CommandDispatcher;
import com.tvatech.ModContent;
import com.tvatech.TvaConfig;
import com.tvatech.TvaMessages;
import com.tvatech.block.TimeDoorBlock;
import com.tvatech.command.TvaCommands;
import com.tvatech.system.ChronoFreeze;
import com.tvatech.system.MinutesAI;
import com.tvatech.system.MissMinutes;
import com.tvatech.system.MobileAbilities;
import com.tvatech.system.Pruning;
import com.tvatech.system.ResetCharges;
import com.tvatech.system.TemPadMenu;
import com.tvatech.system.TemporalTravelFX;
import com.tvatech.system.TimeCells;
import com.tvatech.system.TimeCollar;
import com.tvatech.system.Noodle;
import com.tvatech.system.TimeGlitch;
import com.tvatech.system.TimeStick;
import com.tvatech.system.TimeTravel;
import com.tvatech.system.TimedoorPortal;
import com.tvatech.system.Timeline;
import com.tvatech.system.TimelineItems;
import com.tvatech.system.TvaMarks;
import com.tvatech.system.TvaSelfTest;
import com.tvatech.system.WorldTime;
import com.tvatech.util.TvaData;
import com.tvatech.util.TvaEntityName;
import com.tvatech.util.TvaFeedback;
import java.util.Set;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.ServerChatEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.level.ChunkEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.TickEvent;

@Mod.EventBusSubscriber(modid="tvatech")
public final class TvaEvents {
    private static final ThreadLocal<Boolean> IN_ENTITY_EVENT = ThreadLocal.withInitial(() -> Boolean.FALSE);

    private TvaEvents() {
    }

    @SubscribeEvent
    public static void onRightClickItem(PlayerInteractEvent.RightClickItem event) {
        InteractionResult result = TvaEvents.interactItem(event.getEntity(), event.getLevel(), event.getHand());
        if (result != InteractionResult.PASS) {
            event.setCanceled(true);
            event.setCancellationResult(result);
        }
    }

    @SubscribeEvent
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        InteractionResult result = TvaEvents.interactBlock(event.getEntity(), event.getLevel(), event.getHand(), event.getPos());
        if (result != InteractionResult.PASS) {
            event.setCanceled(true);
            event.setCancellationResult(result);
        }
    }

    @SubscribeEvent
    public static void onEntityInteract(PlayerInteractEvent.EntityInteract event) {
        InteractionResult result = TvaEvents.interactEntity(event.getEntity(), event.getLevel(), event.getHand(), event.getTarget());
        if (result != InteractionResult.PASS) {
            event.setCanceled(true);
            event.setCancellationResult(result);
        }
    }

    @SubscribeEvent
    public static void onEntityInteractSpecific(PlayerInteractEvent.EntityInteractSpecific event) {
        InteractionResult result = TvaEvents.interactEntity(event.getEntity(), event.getLevel(), event.getHand(), event.getTarget());
        if (result != InteractionResult.PASS) {
            event.setCanceled(true);
            event.setCancellationResult(result);
        }
    }

    @SubscribeEvent
    public static void onLivingFall(net.minecraftforge.event.entity.living.LivingFallEvent event) {
        if (TimeCells.breaksFall(event.getEntity().getUUID())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onLivingDeath(LivingDeathEvent event) {
        TimeCollar.dropOnDeath((Entity)event.getEntity());
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        MinecraftServer server = event.getServer();
        MinutesAI.tick(server);
        TemporalTravelFX.tick(server);
        TimedoorPortal.tick(server);
        TimeGlitch.tick(server);
        Noodle.tick(server);
        com.tvatech.system.TheVoid.tick(server);
        com.tvatech.system.TvaStaff.tick(server);
        com.tvatech.system.VariantHunts.tick(server);
        com.tvatech.system.Career.tick(server);
        com.tvatech.system.NexusEvents.tick(server);
        TimeCells.tick(server);
        TimeCollar.tick(server);
        ResetCharges.tick(server);
        MissMinutes.tick(server);
        Timeline.drainPendingChunks(server.overworld());
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (player.tickCount % 20 == 0) {
                MobileAbilities.tickCooldown(player);
                MissMinutes.onInventorySeen(player);
            }
            ChronoFreeze.tickFor((Player)player);
        }
    }

    @SubscribeEvent
    public static void onTimelineSweep(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        MinecraftServer server = event.getServer();
        if (!TvaConfig.timelineBlocks || TvaConfig.timelineSweepTicks <= 0) {
            return;
        }
        if (server.getTickCount() == 40) {
            for (ServerLevel level : server.getAllLevels()) {
                long hour = WorldTime.hourIndex(level);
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

    @SubscribeEvent
    public static void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        Player player = event.getEntity();
        if (player instanceof ServerPlayer) {
            ServerPlayer player2 = (ServerPlayer)player;
            ChronoFreeze.releaseAllLockedBy((Player)player2);
            MinutesAI.clear(player2.getUUID());
            TemporalTravelFX.cancel(player2.getUUID());
            TimedoorPortal.openerLeft(player2.getUUID());
            MissMinutes.clear(player2.getUUID());
            com.tvatech.system.TheVoid.clear(player2.getUUID());
            com.tvatech.system.VariantHunts.clear(player2.getUUID());
            com.tvatech.system.NexusEvents.clear(player2.getUUID());
        }
    }

    @SubscribeEvent
    public static void onChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            TemporalTravelFX.onDimensionChange(player);
        }
    }

    @SubscribeEvent
    public static void onServerChat(ServerChatEvent event) {
        ServerPlayer serverPlayer = event.getPlayer();
        if (serverPlayer instanceof ServerPlayer) {
            ServerPlayer player = serverPlayer;
            MinutesAI.handleChat(player, event.getRawText());
        }
    }

    @SubscribeEvent
    public static void onClone(PlayerEvent.Clone event) {
        if (event.getOriginal() instanceof ServerPlayer from && event.getEntity() instanceof ServerPlayer to) {
            com.tvatech.system.TvaPortalStyle.copy(from, to);
            com.tvatech.system.MinutesGrudge.copy(from, to);
            com.tvatech.system.VariantHunts.copy(from, to);
        }
    }

    @SubscribeEvent
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        Player player = event.getEntity();
        if (player instanceof ServerPlayer) {
            ServerPlayer player2 = (ServerPlayer)player;
            TvaEvents.respawnToAnchor(player2);
        }
    }

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        TvaCommands.register((CommandDispatcher<CommandSourceStack>)event.getDispatcher());
    }

    @SubscribeEvent
    public static void onBlockBreak(BlockEvent.BreakEvent event) {
        LevelAccessor levelAccessor = event.getLevel();
        if (!(levelAccessor instanceof Level)) {
            return;
        }
        Level world = (Level)levelAccessor;
        BlockPos pos = event.getPos();
        BlockState state = event.getState();
        if (state.is(ModContent.TIMEDOOR_FIELD.get())) {
            world.playSound(null, pos, SoundEvents.BEACON_POWER_SELECT, SoundSource.BLOCKS, 0.4f, 2.0f);
            event.setCanceled(true);
            return;
        }
        if (world instanceof ServerLevel) {
            ServerLevel serverLevel = (ServerLevel)world;
            Timeline.stashBreak(pos, state);
        }
    }

    @SubscribeEvent
    public static void onChunkLoad(ChunkEvent.Load event) {
        LevelAccessor levelAccessor = event.getLevel();
        if (levelAccessor instanceof ServerLevel) {
            ServerLevel world = (ServerLevel)levelAccessor;
            Timeline.onChunkLoaded(world, event.getChunk().getPos());
        }
    }

    @SubscribeEvent
    public static void onEntityJoin(EntityJoinLevelEvent event) {
        Level level = event.getLevel();
        if (level instanceof ServerLevel) {
            ServerLevel world = (ServerLevel)level;
            if (!IN_ENTITY_EVENT.get().booleanValue()) {
                IN_ENTITY_EVENT.set(Boolean.TRUE);
                try {
                    TimelineItems.onJoin(world, event.getEntity());
                }
                finally {
                    IN_ENTITY_EVENT.set(Boolean.FALSE);
                }
            }
        }
    }

    @SubscribeEvent
    public static void onEntityLeave(EntityLeaveLevelEvent event) {
        Level level = event.getLevel();
        if (level instanceof ServerLevel) {
            ServerLevel world = (ServerLevel)level;
            if (!IN_ENTITY_EVENT.get().booleanValue()) {
                IN_ENTITY_EVENT.set(Boolean.TRUE);
                try {
                    TimelineItems.onLeave(world, event.getEntity());
                }
                finally {
                    IN_ENTITY_EVENT.set(Boolean.FALSE);
                }
            }
        }
    }

    @SubscribeEvent
    public static void onServerStarted(ServerStartedEvent event) {
        TvaSelfTest.onServerStarted(event.getServer());
    }

    private static InteractionResult interactItem(Player player, Level level, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (player.isShiftKeyDown() && TvaEvents.tryChargeFromHand(player, hand, player.blockPosition())) {
            return InteractionResult.SUCCESS;
        }
        if (stack.is(ModContent.TEMPAD.get())) {
            if (player instanceof ServerPlayer) {
                ServerPlayer serverPlayer = (ServerPlayer)player;
                TemPadMenu.open(serverPlayer);
            }
            return InteractionResult.SUCCESS;
        }
        if (stack.is(ModContent.MOBIUS_MOBILE.get())) {
            if (player instanceof ServerPlayer) {
                ServerPlayer serverPlayer = (ServerPlayer)player;
                MobileAbilities.pushState(serverPlayer);
            }
            return InteractionResult.SUCCESS;
        }
        if (stack.is(ModContent.TVA_BADGE.get())) {
            if (player instanceof ServerPlayer owner) {
                com.tvatech.system.Career.open(owner);
            }
            return InteractionResult.SUCCESS;
        }
        if (stack.is(ModContent.VARIANT_SCANNER.get())) {
            return InteractionResult.SUCCESS;
        }
        return InteractionResult.PASS;
    }

    private static InteractionResult interactBlock(Player player, Level level, InteractionHand hand, BlockPos pos) {
        ItemStack gadget;
        ServerPlayer serverPlayer;
        ItemStack stack = player.getItemInHand(hand);
        BlockState state = level.getBlockState(pos);
        if (player instanceof ServerPlayer) {
            serverPlayer = (ServerPlayer)player;
            TimelineItems.onContainerTouched(serverPlayer.serverLevel(), pos);
        }

        // Feeding or reading a Temporal Loom.
        InteractionResult loom = com.tvatech.system.TemporalLoom.interact(player, level, pos, hand);
        if (loom != InteractionResult.PASS) {
            return loom;
        }
        if (player.isShiftKeyDown() && TvaEvents.tryChargeFromHand(player, hand, pos)) {
            return InteractionResult.SUCCESS;
        }
        if (state.is(ModContent.ARC_REACTOR.get()) && player.isShiftKeyDown() && (gadget = TvaEvents.gadgetInEitherHand(player)) != null) {
            if (player instanceof ServerPlayer) {
                ServerPlayer serverPlayer2 = (ServerPlayer)player;
                TvaEvents.chargeGadget(serverPlayer2, gadget, pos, false);
            }
            return InteractionResult.SUCCESS;
        }
        if (state.is(ModContent.TIME_DOOR.get())) {
            gadget = TvaEvents.gadgetInEitherHand(player);
            if (gadget != null && gadget.is(ModContent.TEMPAD.get())) {
                if (player instanceof ServerPlayer) {
                    ServerPlayer serverPlayer3 = (ServerPlayer)player;
                    TemPadMenu.open(serverPlayer3);
                }
                return InteractionResult.SUCCESS;
            }
            if (!(level instanceof ServerLevel)) {
                return InteractionResult.PASS;
            }
            ServerLevel serverLevel = (ServerLevel)level;
            TimeDoorBlock.setOpen(level, pos, (Boolean)state.getValue((Property)TimeDoorBlock.OPEN) == false);
            level.playSound(null, pos, (Boolean)state.getValue((Property)TimeDoorBlock.OPEN) != false ? SoundEvents.BEACON_DEACTIVATE : SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, 0.7f, 1.2f);
            serverLevel.sendParticles((ParticleOptions)ParticleTypes.PORTAL, (double)pos.getX() + 0.5, (double)pos.getY() + 0.9, (double)pos.getZ() + 0.5, 24, 0.4, 0.6, 0.4, 0.05);
            return InteractionResult.SUCCESS;
        }
        if (stack.is(ModContent.TEMPAD.get())) {
            if (player instanceof ServerPlayer) {
                serverPlayer = (ServerPlayer)player;
                if (player.isShiftKeyDown()) {
                    TvaEvents.markHere(serverPlayer);
                } else {
                    TemPadMenu.open(serverPlayer);
                }
            }
            return InteractionResult.SUCCESS;
        }
        return ResetCharges.interactPlaced(player, level, pos);
    }

    private static void markHere(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        BlockPos standing = player.blockPosition();
        BlockPos safe = TimeTravel.nearestSafe(level, standing);
        TvaMarks.add(player, level, safe.getX(), safe.getY(), safe.getZ());
        TvaFeedback.actionBar(player, (Component)TvaMessages.markMade(String.valueOf(TvaMarks.of((Entity)player).size())));
        level.sendParticles((ParticleOptions)ParticleTypes.ELECTRIC_SPARK, (double)safe.getX() + 0.5, (double)safe.getY() + 1.0, (double)safe.getZ() + 0.5, 16, 0.4, 0.6, 0.4, 0.02);
        level.playSound(null, safe, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.8f, 1.6f);
    }

    private static InteractionResult interactEntity(Player player, Level level, InteractionHand hand, Entity target) {
        InteractionResult person = com.tvatech.system.VariantHunts.interact(player, hand, target);
        if (person != InteractionResult.PASS) {
            return person;
        }
        ServerPlayer serverPlayer;
        ServerPlayer agent;
        ItemStack stack = player.getItemInHand(hand);
        if (stack.isEmpty() && player.isShiftKeyDown() && player instanceof ServerPlayer && TimeCollar.remove(target, (agent = (ServerPlayer)player).getUUID())) {
            return InteractionResult.SUCCESS;
        }
        if (stack.is(ModContent.VARIANT_SCANNER.get())) {
            if (player instanceof ServerPlayer) {
                serverPlayer = (ServerPlayer)player;
                if (target.isAlive()) {
                    if (TimeTravel.variant(target) == 0) {
                        int variant = 100 + Math.abs(target.getUUID().hashCode() % 900);
                        TimeTravel.setVariant(target, variant);
                        TvaFeedback.actionBar(serverPlayer, (Component)TvaMessages.scannerTagged(TvaEntityName.of(target), variant));
                        serverPlayer.serverLevel().playSound(null, target.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.9f, 1.6f);
                    } else {
                        TvaFeedback.actionBar(serverPlayer, (Component)TvaMessages.alreadyScanned(TvaEntityName.of(target), TimeTravel.variant(target)));
                    }
                }
            }
            return InteractionResult.SUCCESS;
        }
        if (stack.is(ModContent.TEMPAD.get())) {
            if (player instanceof ServerPlayer) {
                serverPlayer = (ServerPlayer)player;
                if (!TvaConfig.allowPruning) {
                    TvaFeedback.actionBar(serverPlayer, (Component)TvaMessages.pruningDisabled());
                } else if (target instanceof LivingEntity) {
                    Pruning.prune(target, serverPlayer);
                } else {
                    Pruning.pruneNonLiving(target);
                }
            }
            return InteractionResult.SUCCESS;
        }
        return TimeStick.interact(player, level, hand, target, stack);
    }

    public static void respawnToAnchor(ServerPlayer player) {
        CompoundTag anchor = TvaData.anchor((Entity)player);
        if (anchor == null) {
            return;
        }
        TvaData.clearAnchor((Entity)player);
        String dimString = anchor.getString("dim");
        ServerLevel level = null;
        for (ServerLevel candidate : player.serverLevel().getServer().getAllLevels()) {
            if (!candidate.dimension().location().toString().equals(dimString)) continue;
            level = candidate;
            break;
        }
        if (level == null) {
            return;
        }
        BlockPos wanted = new BlockPos(anchor.getInt("x"), anchor.getInt("y"), anchor.getInt("z"));
        BlockPos safe = TimeTravel.nearestSafe(level, wanted);
        player.teleportTo(level, (double)safe.getX() + 0.5, (double)safe.getY(), (double)safe.getZ() + 0.5, Set.of(), player.getYRot(), player.getXRot());
        TimeTravel.log(player, "Returned from the void at " + TimeTravel.describe(level, safe));
        TvaFeedback.actionBar(player, (Component)TvaMessages.prunedRespawn());
        com.tvatech.system.ArrivalPortal.greet(player, null);
        level.playSound(null, safe, SoundEvents.PORTAL_TRAVEL, SoundSource.PLAYERS, 0.8f, 0.9f);
    }

    private static ItemStack gadgetInEitherHand(Player player) {
        ItemStack main = player.getMainHandItem();
        if (TvaEvents.isGadget(main)) {
            return main;
        }
        ItemStack off = player.getOffhandItem();
        return TvaEvents.isGadget(off) ? off : null;
    }

    private static boolean isGadget(ItemStack stack) {
        return stack.is(ModContent.TEMPAD.get()) || stack.is(ModContent.MOBIUS_MOBILE.get());
    }

    private static ItemStack batteryInEitherHand(Player player) {
        ItemStack main = player.getMainHandItem();
        if (main.is(ModContent.CHRONO_BATTERY.get())) {
            return main;
        }
        ItemStack off = player.getOffhandItem();
        return off.is(ModContent.CHRONO_BATTERY.get()) ? off : null;
    }

    private static boolean tryChargeFromHand(Player player, InteractionHand hand, BlockPos pos) {
        // Battery-in-inventory mode: gadgets consume chrono batteries automatically.
        return false;
    }

    private static boolean chargeGadget(ServerPlayer player, ItemStack gadget, BlockPos pos, boolean fromBattery) {
        return false;
    }
}

