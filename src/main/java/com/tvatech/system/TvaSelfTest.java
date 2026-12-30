package com.tvatech.system;

import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.item.ItemEntity;import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.server.ServerStartedEvent;
import com.tvatech.ModContent;
import com.tvatech.TvaConfig;
import com.tvatech.util.TvaData;
import org.slf4j.Logger;

import java.util.function.BooleanSupplier;

/**
 * A tiny self-check that runs once when the server has started, verifying the
 * mod's core logic against the live game registries.
     *
 * <p>It is opt-in: launch with {@code -Dtva.selftest=true} (the dev run
 * configs do not set it, so normal servers are unaffected). Every check prints
 * a PASS/FAIL line to the log, which makes regressions obvious without a human
 * clicking around.</p>
 */
public final class TvaSelfTest {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final BooleanSupplier ENABLED = () -> Boolean.getBoolean("tva.selftest");

    private TvaSelfTest() {}

    public static void onServerStarted(ServerStartedEvent event) {
        if (!ENABLED.getAsBoolean()) {
            return;
        }
        MinecraftServer server = event.getServer();
        LOGGER.info("=== TVA Tech self-test starting ===");
        // The tests travel, on a dedicated server too.
        boolean rewind = TvaConfig.multiplayerRewind;
        TvaConfig.multiplayerRewind = true;

        checkGadgetNbt();
        checkChargeClamping();
        checkBlockRegistration(server);
        checkNetworkRegistration();
        checkTimeJump(server);
        checkPruning(server);
        checkWorldClock(server);
        checkMarks(server);
        checkMinutesFacts();
        checkMinutesRecipes(server);
        checkReplyOrder();
        checkManners(server);
        checkLoom(server);
        checkVoid(server);
        checkOutfits(server);
        checkNewNotes();
        checkStaff(server);
        checkEndOfTime(server);
        checkHeist(server);
        checkFinale(server);
        checkLongText();
        checkNoodle(server);
        checkSickness(server);
        checkTimeDoor(server);
        checkEveryItemHasAModel();
        checkEveryRecipeLoads(server);
        checkChronoviumGenerates(server);
        checkTvaDimension(server);
        checkFieldManual();
        checkBlockEditingStillWorks(server);
        checkBlockTimeline(server);
        checkHourlyTimeline(server);
        checkContainerTimeline(server);
        checkDroppedItemTimeline(server);
        TvaConfig.multiplayerRewind = rewind;
        LOGGER.info("=== TVA Tech self-test finished ===");
    }

    // ------------------------------------------------------------------

    private static void checkGadgetNbt() {
        ItemStack tempad = new ItemStack(ModContent.TEMPAD.get());
        TimeTravel.setPin(tempad, "minecraft:overworld", new BlockPos(10, 64, -20));

        ItemStack copy = tempad.copy();
        boolean ok = TimeTravel.hasPin(copy)
                && "minecraft:overworld".equals(TimeTravel.pinDimension(copy))
                && "10/64/-20".equals(describePin(copy));
        report("tempad pin survives a stack copy", ok);
    }

    private static String describePin(ItemStack stack) {
        int[] pin = TvaData.getIntArray(stack, TimeTravel.KEY_PIN_POS);
        return pin.length == 3 ? pin[0] + "/" + pin[1] + "/" + pin[2] : "none";
    }

    private static void checkChargeClamping() {
        // Battery-in-inventory mode: charge helpers are compatibility no-ops and
        // power comes from chrono batteries carried by the player.
        ItemStack tempad = new ItemStack(ModContent.TEMPAD.get());
        TimeTravel.setCharge(tempad, 0);
        boolean stable = TimeTravel.charge(tempad) == TvaConfig.tempadMaxCharge;
        report("gadget power is battery-inventory based", stable);
        report("chrono battery item is registered", ModContent.CHRONO_BATTERY.get() != null);
    }

    private static void checkBlockRegistration(MinecraftServer server) {
        ServerLevel level = server.overworld();
        // Whatever the world type, the chunk under the origin has to be loaded
        // and a block lookup has to resolve. Force it in: the spawn point is
        // rarely exactly at the origin, so hasChunk would be false there.
        level.getChunk(0, 0);
        boolean blocks = level.hasChunk(0, 0)
                && level.getBlockState(BlockPos.ZERO).getBlock() != null;
        boolean items = net.minecraftforge.registries.ForgeRegistries.ITEMS.containsKey(
                net.minecraft.resources.Identifier.fromNamespaceAndPath("tvatech", "tempad"));
        report("world is loaded and blocks resolve", blocks);
        report("gadgets are registered in the item registry", items);
    }

    /**
     * A channel registered lazily (from a static initializer touched the first
     * time a player opens the phone) makes Forge throw "registry phase is over"
     * and crashes the game. Assert it was registered during mod construction.
     */
    private static void checkNetworkRegistration() {
        report("network channel registered during mod load",
                com.tvatech.network.TvaNetwork.isInitialized());
    }

    /**
     * Drives a full jump end to end: charge is spent immediately, the portal
     * animation moves the player over several ticks, and the variant only
     * bumps on arrival.
     */
    private static void checkTimeJump(MinecraftServer server) {
        ServerLevel level = server.overworld();
        ServerPlayer player;
        try {
            player = new ServerPlayer(server, level,
                    new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "TVASelfTest"),
                    ClientInformation.createDefault());
        } catch (RuntimeException e) {
            report("time jump animates and lands the player", false);
            return;
        }

        BlockPos start = TimeTravel.nearestSafe(level, openSky(level, 0, 0));
        player.setPos(start.getX() + 0.5, start.getY(), start.getZ() + 0.5);

        ItemStack tempad = new ItemStack(ModContent.TEMPAD.get());
        // Battery-in-inventory mode: give the test player the battery cost.
        player.getInventory().add(new ItemStack(ModContent.CHRONO_BATTERY.get(), Math.max(1, TvaConfig.hopCost)));

        BlockPos destination = TimeTravel.nearestSafe(level, start.offset(6, 0, 0));
        TimeTravel.setPin(tempad, level, destination);
        TimeTravel.clearCooldown(tempad);

        int before = TimeTravel.batteryCount(player);
        boolean started = TimeTravel.hop(player, tempad);
        report("time jump starts", started);
        report("a chrono battery is spent when the jump starts",
                TimeTravel.batteryCount(player) == before - TvaConfig.hopCost);
        report("the player has not moved yet",
                Math.abs(player.getX() - (destination.getX() + 0.5)) > 0.5);

        // Run the animation to completion.
        int duration = TemporalTravelFX.durationTicks();
        for (int i = 0; i < duration + 4; i++) {
            TemporalTravelFX.tick(server);
        }

        boolean landed = Math.abs(player.getX() - (destination.getX() + 0.5)) < 1.5
                && Math.abs(player.getZ() - (destination.getZ() + 0.5)) < 1.5;
        report("the portal animation lands the player", landed);
        report("the variant bumps on arrival", TimeTravel.variant(player) > 0);
        report("the jump is no longer pending", !TemporalTravelFX.isTravelling(player));

        // A door goes where it was dialled, whatever is in hand by then.
        BlockPos dialled = TimeTravel.nearestSafe(level, start.offset(40, 0, 0));
        player.getInventory().add(new ItemStack(ModContent.CHRONO_BATTERY.get(), Math.max(1, TvaConfig.hopCost)));
        boolean went = TimeTravel.hopTo(player, level, dialled, 90.0F);
        report("walking through a door takes no time", went && !TemporalTravelFX.isTravelling(player)
                && Math.abs(player.getX() - (dialled.getX() + 0.5)) < 1.5);
        report("a door works without a TemPad in hand", went
                && Math.abs(player.getX() - (dialled.getX() + 0.5)) < 1.5
                && Math.abs(player.getZ() - (dialled.getZ() + 0.5)) < 1.5);
    }

    private static void checkPruning(MinecraftServer server) {
        ServerLevel level = server.overworld();
        BlockPos far = new BlockPos(2000, 100, 2000);

        Mob mob = EntityTypes.PIG.spawn(level, far, EntitySpawnReason.COMMAND);
        if (mob == null) {
            report("pruning removes a living thing", false);
            return;
        }

        boolean variantStored = TimeTravel.variant(mob) >= 0;
        TimeTravel.setVariant(mob, 1234);
        variantStored = TimeTravel.variant(mob) == 1234;

        boolean pruned = Pruning.prune(mob, null);

        report("variant numbers persist on entities", variantStored);
        report("pruning removes the entity without drops", pruned && mob.isRemoved());
    }

    /**
     * The destination menu's arrival-time dial has to actually move the world
     * clock, otherwise picking "day 12, 6 pm" would be a no-op.
     */
    private static void checkWorldClock(MinecraftServer server) {
        ServerLevel level = server.overworld();

        WorldTime.setTime(level, 12, 18);
        long[] now = WorldTime.now(level);
        boolean day = now[0] == 12;
        boolean hour = now[1] == 18;

        // Tick 0 is 06:00, so the round trip has to survive the six hour shift.
        WorldTime.setTime(level, 3, 6);
        long[] dawn = WorldTime.now(level);
        boolean roundTrip = dawn[0] == 3 && dawn[1] == 6;

        // Put the clock back roughly where it started so the test is harmless.
        WorldTime.setTime(level, now[0], (int) now[1]);

        report("arrival day is applied to the world clock", day);
        report("arrival time of day is applied to the world clock", hour);
        report("midnight (tick 0) reads back as 06:00", roundTrip);
    }

    /** Marks are the menu's destinations: saved, listed, capped and deletable. */
    /** Questions with a right answer must never reach her language model, and small talk must. */
    /** Her answers must wait for the question to reach the chat, and stay in order. */
    private static void checkReplyOrder() {
        ReplyQueue queue = new ReplyQueue();
        java.util.UUID a = new java.util.UUID(1, 1);
        java.util.UUID b = new java.util.UUID(2, 2);
        java.util.List<String> heard = new java.util.ArrayList<>();
        queue.add(a, "one");
        queue.add(b, "gone");
        queue.tick((who, line) -> heard.add(line));
        boolean waits = heard.isEmpty() && queue.waiting(a);
        queue.add(a, "two");
        queue.drop(b);
        for (int i = 0; i < ReplyQueue.DELAY + 1; i++) {
            queue.tick((who, line) -> heard.add(line));
        }
        report("Miss Minutes answers after the question", waits);
        report("Miss Minutes keeps her answers in order", heard.equals(java.util.List.of("one", "two")));
    }

    /** Getting sick is bad luck, not the price of the first trip. */
    private static void checkSickness(MinecraftServer server) {
        ServerPlayer player = mockPlayer(server);
        if (player == null) {
            report("time sickness is rare", false);
            return;
        }
        int trips = 5000;
        int sick = 0;
        for (int i = 0; i < trips; i++) {
            TimeGlitch.noteUse(player, BlockPos.ZERO, new BlockPos(900, 0, 0), 0);
            if (TimeGlitch.dose(player) > 0) {
                sick++;
                TimeGlitch.clear(player);
            }
        }
        LOGGER.info("time sickness: {} of {} long trips", sick, trips);
        report("time sickness is rare", sick > trips / 50 && sick < trips * 3 / 20);
        report("the sick slip often", TimeGlitch.chance(1) >= 0.4 && TimeGlitch.chance(64) <= 0.7);
    }

    private static void checkNoodle(MinecraftServer server) {
        report("only the badly time-sick can turn into noodles", Noodle.chance(Noodle.MIN_DOSE - 1) == 0.0
                && Noodle.chance(Noodle.MIN_DOSE) > 0.0 && Noodle.chance(64) < 0.5);
        ServerPlayer player = mockPlayer(server);
        if (player == null) {
            report("water stops the noodles", false);
            return;
        }
        TvaData.setEntityInt(player, "tva_glitch_dose", 40);
        TvaData.setEntityInt(player, "tva_noodle_left", 12);
        TimeGlitch.noteWaterBottle(player);
        TimeGlitch.noteWaterBottle(player);
        boolean stillWarned = Noodle.isWarned(player);
        TimeGlitch.noteWaterBottle(player);
        report("water stops the noodles", stillWarned && !Noodle.isWarned(player)
                && TimeGlitch.dose(player) == 0);
    }

    private static void checkMinutesFacts() {
        report("Miss Minutes answers a recipe from her notes", contains("how do you craft a tempad?", "4 chronovium"));
        report("Miss Minutes knows who Loki is", contains("who is loki", "god of mischief"));
        report("Miss Minutes leaves small talk to her brain",
                com.tvatech.ai.MinutesPersona.factFor("do you like creepers?") == null
                        && com.tvatech.ai.MinutesPersona.factFor("i built a castle today") == null);
    }

    private static void checkMinutesRecipes(MinecraftServer server) {
        ServerLevel level = server.overworld();
        String[][] asked = {
                {"how do i craft a netherite sword", "Diamond Sword", "Netherite Ingot", "smithing table"},
                {"how to make netherite sword?", "Netherite Sword", "Diamond Sword"},
                {"how do i craft a netherite swrod", "Netherite Sword"},
                {"whats the recipe for netherite ingots", "4x Netherite Scrap", "4x Gold Ingot"},
                {"how do i craft a stick", "4x Stick", "any Planks"},
                {"how do i craft a time stick", "Time Stick", "Chrono Battery"},
                {"tempad recipe", "TemPad", "4x Chronovium Ingot", "Rows from the top"},
                {"how do you craft a tem pad", "TemPad"},
                {"how do i craft a diamond pickaxe in minecraft", "3x Diamond [D] and 2x Stick [S]", "DDD / -S- / -S-"},
                {"how do i make a boat", "Oak Boat"},
                {"how do i make a sword", "Which one", "Diamond Sword"},
                {"how do i get iron", "Raw Iron", "furnace"},
                {"how is bread made", "3x Wheat"},
                {"how do i craft a flying toaster", "There's no crafting", "flying toaster"},
        };
        for (String[] ask : asked) {
            String reply = MinutesRecipes.answer(level, ask[0]);
            LOGGER.info("  mm {} -> {}", ask[0], reply);
            boolean right = reply != null;
            for (int i = 1; right && i < ask.length; i++) {
                right = reply.contains(ask[i]);
            }
            report("Miss Minutes knows: " + ask[0], right);
        }
        String[] others = {"how do i get diamonds", "how do i get netherite", "how do i beat the wither", "how do i make friends",
                "how do i make it", "do you like to craft", "i made a netherite sword", "where do i find netherite",
                "how do i make a portal look cooler", "what do i need to beat the ender dragon"};
        for (String other : others) {
            String reply = MinutesRecipes.answer(level, other);
            if (reply != null) {
                LOGGER.info("  mm {} -> {}", other, reply);
            }
            report("not a recipe question: " + other, reply == null);
        }
    }

    private static boolean contains(String question, String expected) {
        String fact = com.tvatech.ai.MinutesPersona.factFor(question);
        return fact != null && fact.contains(expected);
    }

    private static void checkMarks(MinecraftServer server) {
        ServerPlayer player = mockPlayer(server);
        if (player == null) {
            report("a mark is saved where the player stands", false);
            return;
        }

        ServerLevel level = server.overworld();
        TvaMarks.clear(player);
        player.setYRot(45.0F);
        TvaMarks.add(player, level, 100, 64, -200);

        var marks = TvaMarks.of(player);
        boolean added = marks.size() == 1;
        boolean coords = added && marks.get(0).x() == 100 && marks.get(0).y() == 64
                && marks.get(0).z() == -200;
        boolean dim = added && TvaMarks.sameDimension(level, marks.get(0));
        boolean named = added && marks.get(0).label().startsWith("MARK");

        // Fill past the cap: the oldest entries have to be dropped.
        for (int i = 0; i < TvaMarks.MAX_MARKS + 4; i++) {
            TvaMarks.add(player, level, i, 64, i);
        }
        boolean capped = TvaMarks.of(player).size() == TvaMarks.MAX_MARKS;

        // The arrival switches are saved, and a new name leaves them alone.
        TvaMarks.setFacing(player, 3, 225);
        TvaMarks.setFloor(player, 3, true);
        TvaMarks.rename(player, 3, "Switches");
        report("a mark keeps its direction and floor switch",
                TvaMarks.of(player).get(3).facing() == 225 && TvaMarks.of(player).get(3).floor()
                        && TvaMarks.of(player).get(2).facing() == 45 && !TvaMarks.of(player).get(2).floor());

        // Renaming: the new name sticks, the position does not, and a blank
        // name falls back to an automatic one rather than an empty row.
        String original = TvaMarks.of(player).get(2).label();
        int x2 = TvaMarks.of(player).get(2).x();
        int z2 = TvaMarks.of(player).get(2).z();
        boolean renamed = TvaMarks.rename(player, 2, "  Asgard  ");
        var after = TvaMarks.of(player).get(2);
        boolean nameSticks = renamed && after.label().equals("Asgard");
        boolean keepsPlace = renamed && after.x() == x2 && after.z() == z2;
        boolean renamedBefore = !original.equals("Asgard");
        TvaMarks.rename(player, 2, "");
        boolean blankFallback = !TvaMarks.of(player).get(2).label().isBlank();
        boolean tooLong = TvaMarks.rename(player, 2, "x".repeat(80))
                && TvaMarks.of(player).get(2).label().length() <= TvaMarks.MAX_LABEL;

        TvaMarks.remove(player, 0);
        boolean deleted = TvaMarks.of(player).size() == TvaMarks.MAX_MARKS - 1;
        TvaMarks.clear(player);

        report("a mark is saved where the player stands", added && coords && dim);
        report("marks are named for the atlas list", named);
        report("the mark list is capped", capped);
        report("a mark can be renamed", nameSticks && renamedBefore);
        report("renaming keeps the position", keepsPlace);
        report("a blank name falls back to a real one", blankFallback);
        report("a very long name is trimmed", tooLong);
        report("a mark can be deleted", deleted);
    }

/**
    /**
     * The time door has to open where the player is looking, whatever grows
     * there and whichever way they face, and it has to clean up after itself.
     */
    private static void checkTimeDoor(MinecraftServer server) {
        ServerPlayer player = mockPlayer(server);
        if (player == null) {
            report("a time door can be opened", false);
            return;
        }
        ServerLevel level = server.overworld();

        // A style picked in the TemPad must come back exactly as it was sent.
        var look = new TvaPortalStyle.Look(0x12AB9F, 0x4444FF, TvaPortalStyle.SPIRAL,
                TvaPortalStyle.WIPE, TvaPortalStyle.MAX_TICKS, TvaPortalStyle.MIN_TICKS);
        TvaPortalStyle.save(player, look);
        report("a player's portal style is remembered", look.equals(TvaPortalStyle.of(player))
                && look.equals(TvaPortalStyle.Look.decode(look.encode())));
        report("a garbled portal style is refused", TvaPortalStyle.Look.decode("1,2,x") == null);
        TvaPortalStyle.reset(player);
        report("resetting the portal style returns the default",
                TvaPortalStyle.defaults().equals(TvaPortalStyle.of(player)));

        // A meadow: solid ground with grass on every single block.
        BlockPos spot = new BlockPos(40, 200, 40);
        for (int x = -6; x <= 6; x++) {
            for (int z = -6; z <= 6; z++) {
                level.setBlock(spot.offset(x, -1, z),
                        net.minecraft.world.level.block.Blocks.GRASS_BLOCK.defaultBlockState(), 2);
                level.setBlock(spot.offset(x, 0, z),
                        net.minecraft.world.level.block.Blocks.SHORT_GRASS.defaultBlockState(), 2);
            }
        }
        player.setPos(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5);
        player.setXRot(0.0F);

        TimedoorPortal.Destination there = TimedoorPortal.Destination.to(level, spot.offset(0, 1, 0));
        boolean opened = true;
        boolean ahead = true;
        for (int yaw = 0; yaw < 360; yaw += 15) {
            player.setYRot(yaw);
            opened &= TimedoorPortal.open(player, there);
            var door = TimedoorPortal.doorPosition(player);
            if (door == null) {
                ahead = false;
                continue;
            }
            var offset = door.subtract(player.position());
            double facing = (offset.x * -Math.sin(Math.toRadians(yaw))
                    + offset.z * Math.cos(Math.toRadians(yaw))) / offset.length();
            ahead &= facing > 0.99 && offset.length() < 4.5;
        }
        report("a time door can be opened", opened);
        report("the time door stands straight ahead, even in tall grass", ahead);

        TimedoorPortal.close(player, false);
        ArrivalPortal.greet(player, level);
        boolean waited = ArrivalPortal.isExpected(player);
        for (int i = 0; i < 10; i++) {
            TimedoorPortal.tick(server);
        }
        report("a portal greets a traveller on arrival", waited && !ArrivalPortal.isExpected(player));

        // Stepping out of a door leaves it standing open behind your back.
        level.getEntitiesOfClass(com.tvatech.entity.TvaPortalEntity.class, player.getBoundingBox().inflate(3.0))
                .forEach(net.minecraft.world.entity.Entity::discard);
        player.setYRot(90.0F);
        ArrivalPortal.stepOut(player, level);
        var behind = level.getEntitiesOfClass(com.tvatech.entity.TvaPortalEntity.class,
                player.getBoundingBox().inflate(3.0), p -> p.isAlive()
                        && Math.abs(p.getX() - player.getX() - 1.0) < 0.01
                        && Math.abs(p.getZ() - player.getZ()) < 0.01
                        && p.phase() == com.tvatech.entity.TvaPortalEntity.PHASE_OPEN);
        report("the arrival door stands open one block behind you", behind.size() == 1);
        behind.forEach(net.minecraft.world.entity.Entity::discard);

        // The floor switch: from the air down to the ground, and out of the ground.
        BlockPos ground = spot.offset(4, 0, 4);
        report("the floor switch lands an airborne mark on the ground",
                TimeTravel.floorSpot(level, ground.above(30)).equals(ground));
        report("the floor switch finds the way out of solid blocks",
                TimeTravel.floorSpot(level, ground.below()).equals(ground));

        report("a time door never sends itself away", !TimedoorPortal.canBeSent(
                new com.tvatech.entity.TvaPortalEntity(com.tvatech.ModContent.TVA_PORTAL.get(), level)));

        // One wall in front of the nose must not push the door behind it.
        player.setYRot(0.0F);
        for (int x = -6; x <= 6; x++) {
            for (int y = 0; y < 4; y++) {
                level.setBlock(spot.offset(x, y, 3),
                        net.minecraft.world.level.block.Blocks.STONE.defaultBlockState(), 2);
            }
        }
        TimedoorPortal.open(player, there);
        var door = TimedoorPortal.doorPosition(player);
        report("the time door stays on this side of a wall",
                door != null && door.z > player.getZ() && door.z < spot.getZ() + 3);

        // And it must not hold forever: left alone it shuts itself.
        for (int i = 0; i < TimedoorPortal.LIFETIME + 80; i++) {
            TimedoorPortal.tick(server);
        }
        report("the time door closes on its own", !TimedoorPortal.isOpen(player));

        for (int x = -6; x <= 6; x++) {
            for (int z = -6; z <= 6; z++) {
                for (int y = 3; y >= -1; y--) {
                    level.setBlock(spot.offset(x, y, z),
                            net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2);
                }
            }
        }
    }

    /** Counts blocks of one kind in a box around a spot. */
    private static int countBlocks(ServerLevel level, BlockPos centre,
                                   net.minecraft.world.level.block.Block block,
                                   int radius, int height) {
        int total = 0;
        for (int x = -radius; x <= radius; x++) {
            for (int y = -1; y <= height; y++) {
                for (int z = -radius; z <= radius; z++) {
                    if (level.getBlockState(centre.offset(x, y, z)).is(block)) {
                        total++;
                    }
                }
            }
        }
        return total;
    }

    /**
     * Every item this mod registers has to resolve all the way to a texture, or
     * it renders as the missing-texture checkerboard.
     *
     * <p>This walks the whole chain on purpose, because there are two places a
     * model can live and only one of them is read. In 26.x an item's definition
     * lives at {@code assets/<ns>/items/<id>.json} and points at a model under
     * {@code models/}. A {@code models/item/<id>.json} on its own is silently
     * ignored - which is exactly the bug this test was added for.</p>
     */
    private static void checkEveryItemHasAModel() {
        var items = net.minecraft.core.registries.BuiltInRegistries.ITEM;
        java.util.List<String> noDefinition = new java.util.ArrayList<>();
        java.util.List<String> noModel = new java.util.ArrayList<>();

        for (var entry : items.entrySet()) {
            var id = entry.getKey().identifier();
            if (!id.getNamespace().equals(com.tvatech.TVATech.MODID)) {
                continue;
            }
            String definition = "assets/" + id.getNamespace() + "/items/"
                    + id.getPath() + ".json";
            String definitionText = readResource(definition);
            if (definitionText == null) {
                noDefinition.add(id.getPath());
                continue;
            }
            // Pull the "model" field out of the definition.
            var matcher = java.util.regex.Pattern
                    .compile("\"model\"\\s*:\\s*\"([a-z0-9_:]+/[a-z0-9_/:]+)\"")
                    .matcher(definitionText);
            if (!matcher.find()) {
                noModel.add(id.getPath() + " (no model field)");
            // The model id carries its own namespace and its own folder; models
            // live under models/, and the colon becomes a slash.
            } else if (readResource("assets/" + id.getNamespace() + "/models/"
                    + matcher.group(1).substring(id.getNamespace().length() + 1)
                            .replace(':', '/') + ".json") == null) {
                noModel.add(id.getPath() + " -> " + matcher.group(1));
            }
        }

        if (!noDefinition.isEmpty()) {
            LOGGER.info("  no items/ definition for: {}", String.join(", ", noDefinition));
        }
        if (!noModel.isEmpty()) {
            LOGGER.info("  broken model link for: {}", String.join(", ", noModel));
        }
        report("every item has an items/ definition", noDefinition.isEmpty());
        report("every item's model link resolves", noModel.isEmpty());
    }

    /** Reads a resource off the classpath, or null if it is not there. */
    private static String readResource(String path) {
        try (var stream = TvaSelfTest.class.getClassLoader()
                .getResourceAsStream(path)) {
            return stream == null ? null : new String(stream.readAllBytes(),
                    java.nio.charset.StandardCharsets.UTF_8);
        } catch (java.io.IOException e) {
            return null;
        }
    }

    /**
     * The End of Time has to come up with the server, not after a world reload,
    /**
     * Every recipe this mod ships has to actually load.
     *
     * <p>A recipe with an ingredient id that no longer exists - which is easy to
     * do, because Minecraft has renamed plenty of blocks - is dropped at load
     * time without failing anything, and the item simply becomes uncraftable.
     * Asking the recipe manager for it by name is the only way to notice.</p>
     */
    private static void checkEveryRecipeLoads(MinecraftServer server) {
        String[] expected = {
                "chronovium_ingot_from_smelting_raw_chronovium",
                "chronovium_ingot_from_blasting_raw_chronovium",
                "chronovium_ingot_from_block", "chronovium_block",
                "arc_reactor", "chrono_battery", "variant_scanner", "mobius_mobile",
                "tempad", "time_door", "computer", "terminal", "console", "tva_manual",
        };
        var manager = server.getRecipeManager();
        java.util.List<String> missing = new java.util.ArrayList<>();

        for (String name : expected) {
            var key = net.minecraft.resources.ResourceKey.create(
                    net.minecraft.core.registries.Registries.RECIPE,
                    net.minecraft.resources.Identifier.fromNamespaceAndPath(
                            com.tvatech.TVATech.MODID, name));
            if (manager.byKey(key).isEmpty()) {
                missing.add(name);
            }
        }

        if (!missing.isEmpty()) {
            LOGGER.info("  did not load: {}", String.join(", ", missing));
        }
        report("every recipe loads", missing.isEmpty());
    }

    /**
     * The TVA has to come up with the server, not after a world reload, because
    /**
     * The chronovium has to actually come out of the ground.
     *
     * <p>World generation fails quietly: a configured feature with a typo in
     * its predicate, or a biome modifier the loader never registers, drops the
     * vein and logs nothing useful. The only way to know is to generate a chunk
     * and count.</p>
     */
    private static void checkChronoviumGenerates(MinecraftServer server) {
        var level = server.overworld();
        var ore = com.tvatech.ModContent.CHRONOVIUM_ORE.get();
        var deepOre = com.tvatech.ModContent.DEEPSLATE_CHRONOVIUM_ORE.get();

        // The features and the modifier have to be in the registries at all.
        var featureKey = net.minecraft.resources.ResourceKey.create(
                net.minecraft.core.registries.Registries.FEATURE,
                net.minecraft.resources.Identifier.fromNamespaceAndPath(
                        com.tvatech.TVATech.MODID, "chronovium_ore_placed"));
        var placedKey = net.minecraft.resources.ResourceKey.create(
                net.minecraft.core.registries.Registries.PLACED_FEATURE,
                net.minecraft.resources.Identifier.fromNamespaceAndPath(
                        com.tvatech.TVATech.MODID, "chronovium_ore_placed"));

        boolean placedThere = server.registryAccess()
                .lookupOrThrow(net.minecraft.core.registries.Registries.PLACED_FEATURE)
                .containsKey(placedKey);
        report("the chronovium vein is a placed feature", placedThere);

        // The biome modifier is a datapack file that either reaches the biome's
        // feature list or is quietly dropped. Nothing logs when it is dropped,
        // so the only honest way to know is to ask the biome itself.
        var modRegistry = server.registryAccess()
                .lookup(net.minecraftforge.registries.ForgeRegistries.Keys.BIOME_MODIFIERS);
        boolean modifierThere = modRegistry.map(r -> r.containsKey(
                net.minecraft.resources.ResourceKey.create(
                        net.minecraftforge.registries.ForgeRegistries.Keys.BIOME_MODIFIERS,
                        net.minecraft.resources.Identifier.fromNamespaceAndPath(
                                com.tvatech.TVATech.MODID, "add_chronovium")))).orElse(false);
        report("the chronovium biome modifier is registered", modifierThere);

        boolean inBiome = false;
        int veinCount = 0;
        var plainsKey = net.minecraft.resources.ResourceKey.create(
                net.minecraft.core.registries.Registries.BIOME,
                net.minecraft.resources.Identifier.withDefaultNamespace("plains"));
        var plains = server.registryAccess()
                .lookupOrThrow(net.minecraft.core.registries.Registries.BIOME).get(plainsKey);
        var veinHolder = server.registryAccess()
                .lookupOrThrow(net.minecraft.core.registries.Registries.PLACED_FEATURE)
                .get(placedKey);
        if (plains.isPresent()) {
            var settings = plains.get().value().getGenerationSettings();
            veinCount = settings.features().size();
            inBiome = veinHolder
                    .map(v -> settings.hasFeature(v.value()))
                    .orElse(false);
        }
        LOGGER.info("  plains has {} feature sets; vein present: {}", veinCount, inBiome);
        report("the chronovium vein reaches the overworld biome", inBiome);

        // Generate a spread of chunks and count. Plain getChunk hands back an
        // ungenerated chunk, so ask for a fully generated one - otherwise the
        // count is always zero and the test proves nothing.
        level.getChunkSource().getChunk(0, 0,
                net.minecraft.world.level.chunk.status.ChunkStatus.FULL, true);
        level.getChunkSource().getChunk(8, 8,
                net.minecraft.world.level.chunk.status.ChunkStatus.FULL, true);

        LOGGER.info("  overworld spans y {} to {}", level.getMinY(), level.getMaxY());
        int surface = level.getMaxY();
        while (surface > level.getMinY() && level.getBlockState(
                new BlockPos(8, surface, 8)).isAir()) {
            surface--;
        }
        LOGGER.info("  first solid block in the column at 8,8 is y {} ({})", surface,
                level.getBlockState(new BlockPos(8, surface, 8)).getBlock().getName());

        int found = 0;
        int rock = 0;
        for (int bx = 0; bx < 32; bx++) {
            for (int bz = 0; bz < 32; bz++) {
                for (int y = level.getMinY(); y <= surface; y++) {
                    var block = level.getBlockState(new BlockPos(bx, y, bz)).getBlock();
                    if (block == ore || block == deepOre) {
                        found++;
                    } else if (block == net.minecraft.world.level.block.Blocks.STONE
                            || block == net.minecraft.world.level.block.Blocks.DEEPSLATE) {
                        rock++;
                    }
                }
            }
        }
        LOGGER.info("  {} chronovium blocks against {} stone in the sample", found, rock);
        report("chronovium generates in the overworld", found > 0);
    }

    /**
     * The TVA has to come up with the server, not after a world reload, because
     * the TemPad sends players there. It also has to be sealed: the whole point
     * is that you cannot walk out.
     */
    private static void checkTvaDimension(MinecraftServer server) {
        var key = net.minecraft.resources.ResourceKey.create(
                net.minecraft.core.registries.Registries.DIMENSION,
                net.minecraft.resources.Identifier.fromNamespaceAndPath("tvatech", "tva"));
        var stemKey = net.minecraft.resources.ResourceKey.create(
                net.minecraft.core.registries.Registries.LEVEL_STEM,
                net.minecraft.resources.Identifier.fromNamespaceAndPath("tvatech", "tva"));

        boolean stemRegistered = server.registryAccess()
                .lookupOrThrow(net.minecraft.core.registries.Registries.LEVEL_STEM)
                .containsKey(stemKey);
        ServerLevel level = server.getLevel(key);
        boolean levelUp = level != null;
        report("the TVA is defined as a dimension", stemRegistered);
        report("the TVA loads when the server starts", levelUp);

        if (!levelUp) {
            report("the TVA is sealed", false);
            report("the TVA has a lobby", false);
            report("the TVA has an atrium", false);
            report("the TVA has a reset room", false);
            report("the TVA has offices", false);
            return;
        }

        // It is an interior: no sky light, no weather, no dragon.
        var type = level.dimensionType();
        boolean indoors = !type.hasSkyLight();
        boolean noDragon = !type.hasEnderDragonFight();
        report("the TVA is indoors", indoors && noDragon);

        TvaVault.ensureBuilt(level, new BlockPos(0, TvaVault.FLOOR_Y, 0));

        int x = 0;
        int z = 0;
        int y = TvaVault.FLOOR_Y;

        // Sealed on all four sides, so there is no walking out.
        boolean sealed = true;
        for (int d = 0; d < 4; d++) {
            int dx = d == 0 ? -TvaVault.R : d == 1 ? TvaVault.R : 0;
            int dz = d == 2 ? -TvaVault.R : d == 3 ? TvaVault.R : 0;
            // Some of the wall is window, so ask for a wall and the barrier behind it.
            BlockPos wall = new BlockPos(x + dx, y + 2, z + dz);
            BlockPos behind = wall.offset(Integer.signum(dx), 0, Integer.signum(dz));
            if (level.getBlockState(wall).isAir() || !level.getBlockState(behind).is(
                    net.minecraft.world.level.block.Blocks.BARRIER)) {
                sealed = false;
            }
        }
        // ...and the world border stops anyone who gets past them.
        double border = level.getWorldBorder().getSize();
        boolean bordered = border <= TvaVault.BORDER;
        report("the TVA is sealed", sealed);
        report("you cannot walk out of the TVA", sealed && bordered);

        // The lobby, the atrium, the offices and the basement.
        boolean hasLobby = level.getBlockState(
                new BlockPos(x, y + 1, TvaVault.ARRIVAL_Z)).isAir()
                && !level.getBlockState(new BlockPos(x, y, TvaVault.ARRIVAL_Z)).isAir();
        boolean hasAtrium = level.getBlockState(new BlockPos(x, y, z)).is(
                net.minecraft.world.level.block.Blocks.OCHRE_FROGLIGHT)
                && level.getBlockState(new BlockPos(x, TvaVault.TOP_Y, TvaVault.ARRIVAL_Z)).isAir();
        boolean hasOffices = countBlocks(level, new BlockPos(x, y + 1, z),
                com.tvatech.ModContent.COMPUTER.get(), TvaVault.R, 20) >= 8;
        boolean hasResetRoom = level.getBlockState(
                new BlockPos(x, TvaVault.RESET_ROOM_Y + 4, z)).is(
                net.minecraft.world.level.block.Blocks.REDSTONE_BLOCK);
        report("the TVA has a lobby", hasLobby);
        report("the TVA has an atrium", hasAtrium);
        report("the TVA has offices", hasOffices);
        report("the TVA has the reset room", hasResetRoom);

        // Every way in ends inside: a mark in the void, a slip through a wall.
        boolean caught = true;
        for (BlockPos lost : new BlockPos[]{new BlockPos(500, 70, 500), new BlockPos(0, 6, 36),
                new BlockPos(39, 14, 39), new BlockPos(0, 200, 0), new BlockPos(-60, 13, 0)}) {
            BlockPos spot = TimeTravel.nearestSafe(level, lost);
            if (!TvaVault.allows(level, spot) || !TimeTravel.isSafe(level, spot)) {
                caught = false;
            }
        }
        report("nobody ends up outside the TVA", caught);

        report("the TVA is only built once", !TvaVault.ensureBuilt(level,
                new BlockPos(0, TvaVault.FLOOR_Y, 0)));

        // The stairs have to actually be climbable. A stairwell that only looks
        // like a stairwell is indistinguishable from a working one until you
        // try to use it, so walk the building the way a player would.
        report("you can climb from the lobby to the top floor",
                canClimbTo(level,
                        new BlockPos(0, y + 1, TvaVault.ARRIVAL_Z),
                        new BlockPos(16, TvaVault.TOP_Y + 1, 0)));
        report("you can climb out of the sub-basement",
                canClimbTo(level,
                        new BlockPos(6, TvaVault.RESET_ROOM_Y + 1, 0),
                        new BlockPos(16, TvaVault.FLOOR_Y + 1, 0)));

        drawFloorPlan(level);
    }

    /**
     * Walks from one place to another the way a player would: one block up or
     * sideways at a time, with no dropping more than a single step, so a gap in
     * a staircase is a gap rather than a shortcut.
     */
    private static boolean canClimbTo(ServerLevel level, BlockPos start, BlockPos goal) {
        var seen = new java.util.HashSet<BlockPos>();
        var queue = new java.util.ArrayDeque<BlockPos>();
        queue.add(start);
        seen.add(start);
        int steps = 0;
        int highest = start.getY();
        while (!queue.isEmpty() && steps++ < 500_000) {
            BlockPos here = queue.poll();
            highest = Math.max(highest, here.getY());
            if (here.equals(goal)) {
                LOGGER.info("  climb reached y {} in {} steps", goal.getY(), steps);
                return true;
            }
            for (BlockPos next : new BlockPos[]{
                    here.offset(1, 0, 0), here.offset(-1, 0, 0),
                    here.offset(0, 0, 1), here.offset(0, 0, -1),
                    here.offset(0, 1, 0),
                    // Stepping up onto a tread is a diagonal move, and leaving
                    // them out makes every staircase look like a wall.
                    here.offset(1, 1, 0), here.offset(-1, 1, 0),
                    here.offset(0, 1, 1), here.offset(0, 1, -1)}) {
                if (next.getY() > TvaVault.TOP_Y + 2 || seen.contains(next)) {
                    continue;
                }
                if (!standable(level, next)) {
                    continue;
                }
                seen.add(next);
                queue.add(next);
            }
        }
        LOGGER.info("  climb gave up after {} steps, highest y {} (wanted {})",
                steps, highest, goal.getY());
        return false;
    }

    /** Something solid underneath, and two blocks of headroom above. */
    private static boolean standable(ServerLevel level, BlockPos feet) {
        return level.getBlockState(feet).isAir()
                && level.getBlockState(feet.offset(0, 1, 0)).isAir()
                && !level.getBlockState(feet.offset(0, -1, 0)).isAir();
    }

    /**
     * Prints a plan of one floor of the Vault, so a build that came out as a
     * featureless box is obvious in the log rather than only in game.
     */
    private static void drawFloorPlan(ServerLevel level) {
        int base = TvaVault.FLOOR_Y;
        StringBuilder art = new StringBuilder();
        for (int dz = -TvaVault.R; dz <= TvaVault.R; dz++) {
            StringBuilder row = new StringBuilder();
            for (int dx = -TvaVault.R; dx <= TvaVault.R; dx++) {
                var state = level.getBlockState(new BlockPos(dx, base + 1, dz));
                char c = '.';
                if (!state.isAir()) {
                    if (state.is(com.tvatech.ModContent.COMPUTER.get())
                            || state.is(com.tvatech.ModContent.CONSOLE.get())) {
                        c = 'T';
                    } else if (state.is(net.minecraft.world.level.block.Blocks.OCHRE_FROGLIGHT)
                            || state.is(net.minecraft.world.level.block.Blocks.STAINED_GLASS.orange())) {
                        c = 'o';
                    } else {
                        c = '#';
                    }
                }
                row.append(c);
            }
            art.append(row).append('\n');
        }
        LOGGER.info("  the TVA, ground floor (# wall, T terminal, o lit):\n{}", art);
    }

    /**
     * The field manual has to be a real book with real pages, and it has to carry
     * the Authority's motto - that is the whole joke of the thing.
     */
private static void checkFieldManual() {
        ItemStack book = com.tvatech.item.TvaManual.create();
        var content = book.get(net.minecraft.core.component.DataComponents.WRITTEN_BOOK_CONTENT);

        boolean isBook = book.is(net.minecraft.world.item.Items.WRITTEN_BOOK);
        boolean hasContent = content != null && !content.pages().isEmpty();
        int pageCount = hasContent ? content.pages().size() : 0;

        StringBuilder all = new StringBuilder();
        if (hasContent) {
            for (var page : content.pages()) {
                all.append(page.get(false).getString()).append('\n');
            }
        }
        boolean motto = all.toString().contains("For all time always");

        report("the field manual is a written book", isBook);
        report("the field manual is a real book item",
                com.tvatech.ModContent.TVA_MANUAL.get()
                        instanceof net.minecraft.world.item.WrittenBookItem);
        report("the field manual has all its pages", pageCount >= 30);
        report("the field manual says \"For all time always\"", motto);
    }

    /**
     * Guards the block-timeline listeners against vetoing gameplay.
     *
     * <p>Registering these hooks as predicates instead of consumers made every
     * block placement fail, because {@code EntityPlaceEvent} has no Result: the
     * predicate's return value alone decides whether the place goes ahead, and
     * returning true vetoes it. This fires the real event through Forge's own
     * call path and asserts nothing here interferes.</p>
     */
    private static void checkBlockEditingStillWorks(MinecraftServer server) {
        ServerLevel level = server.overworld();
        BlockPos spot = new BlockPos(48, 72, 48);

        // 1. Placing must not be vetoed by our EntityPlaceEvent listener. In this
        // event bus post() == false means "not cancelled", so the place is
        // allowed when onBlockPlace reports false.
        var snapshot = net.minecraftforge.common.util.BlockSnapshot.create(
                level.dimension(), level, spot);
        boolean placeAllowed = !net.minecraftforge.event.ForgeEventFactory
                .onBlockPlace(null, snapshot, net.minecraft.core.Direction.UP);

        // 2. Breaking must not be denied by our BreakEvent listener.
        // BreakEvent's constructor reads the player's held item, so it needs a
        // real player rather than null.
        ServerPlayer breaker = mockPlayer(server);
        boolean breakAllowed = true;
        if (breaker != null) {
            var breakEvent = new net.minecraftforge.event.level.BlockEvent.BreakEvent(level, spot,
                    level.getBlockState(spot), breaker, net.minecraftforge.common.util.Result.DEFAULT);
            net.minecraftforge.event.level.BlockEvent.BreakEvent.BUS.fire(breakEvent);
            breakAllowed = !breakEvent.getResult().isDenied();
        }

        // 3. The real item-placement path, which is the one that fired onBlockPlace
        // and therefore the one a player actually uses. This is the check that
        // catches a listener throwing during a placement.
        boolean itemPlaced = false;
        String itemFailure = null;
        try {
            itemPlaced = placeWithItem(server, level, spot);
        } catch (RuntimeException e) {
            itemFailure = e.toString();
            LOGGER.info("  placement threw: {}", e.toString());
        }

        // Put it back.
        level.setBlock(spot, level.getBlockState(spot).getBlock().defaultBlockState(),
                net.minecraft.world.level.block.Block.UPDATE_ALL, 0);

        report("placing a block is never vetoed by the timeline listener", placeAllowed);
        report("breaking a block is never denied by the timeline listener", breakAllowed);
        report("placing a block item works with the timeline installed", itemPlaced);
        if (!itemPlaced && itemFailure != null) {
            LOGGER.info("  (placement failed: {})", itemFailure);
        }
        report("the timeline listeners never throw", itemFailure == null);

        // 4. The thing that looks exactly like "I can't place blocks": a
        // placement that is silently undone a moment later by the sweep, the
        // startup resync or a chunk rebuild.
        if (itemPlaced) {
            BlockPos kept = spot;
            WorldTime.setTime(level, WorldTime.now(level)[0], 12);
            Timeline.sweep(level);
            Timeline.switchTo(level, WorldTime.hourIndex(level));
            Timeline.drainPendingChunks(level);
            boolean survivedMaintenance = level.getBlockState(kept)
                    .is(net.minecraft.world.level.block.Blocks.DIAMOND_BLOCK);
            report("a placed block is not reverted by the timeline upkeep", survivedMaintenance);
        } else {
            report("a placed block is not reverted by the timeline upkeep", false);
        }
    }

    /** Uses a real block item on a real face, exactly as a player would. */
    private static boolean placeWithItem(MinecraftServer server, ServerLevel level, BlockPos spot) {
        ServerPlayer player = mockPlayer(server);
        if (player == null) {
            return false;
        }
        // A floor block with air above it, so the click lands on a real face.
        BlockPos base = spot.below();
        level.setBlock(base, net.minecraft.world.level.block.Blocks.STONE.defaultBlockState(),
                net.minecraft.world.level.block.Block.UPDATE_ALL, 0);
        level.setBlock(spot, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(),
                net.minecraft.world.level.block.Block.UPDATE_ALL, 0);

        ItemStack stack = new ItemStack(net.minecraft.world.item.Items.DIAMOND_BLOCK);
        var hit = new net.minecraft.world.phys.BlockHitResult(
                net.minecraft.world.phys.Vec3.atCenterOf(base).add(0, 1, 0),
                net.minecraft.core.Direction.UP, base, false);
        var context = new net.minecraft.world.item.context.UseOnContext(
                player, net.minecraft.world.InteractionHand.MAIN_HAND, hit);
        // The registry's own block item, so this is byte for byte the path a
        // player's placement takes.
        net.minecraft.world.item.Items.DIAMOND_BLOCK.useOn(context);
        return level.getBlockState(spot).is(net.minecraft.world.level.block.Blocks.DIAMOND_BLOCK);
    }

    /**
     * Storage blocks: what is inside a chest on day 3 must still be inside it
     * on day 3, even after it was emptied on day 7.
     */
    private static void checkContainerTimeline(MinecraftServer server) {
        ServerLevel level = server.overworld();
        BlockPos pos = new BlockPos(56, 74, 56);

        level.setBlockAndUpdate(pos, net.minecraft.world.level.block.Blocks.CHEST.defaultBlockState());
        level.setBlockAndUpdate(pos.above(),
                net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
        if (!(level.getBlockEntity(pos) instanceof net.minecraft.world.Container chest)) {
            report("a chest can carry a per-day inventory", false);
            return;
        }

        // Day 3: put a diamond in.
        WorldTime.setTime(level, 3, 12);
        chest.clearContent();
        chest.setItem(0, new ItemStack(net.minecraft.world.item.Items.DIAMOND));
        chest.setChanged();
        TimelineItems.onContainerTouched(level, pos);

        // Day 7: empty it.
        WorldTime.setTime(level, 7, 12);
        chest.clearContent();
        chest.setChanged();
        TimelineItems.sweep(level);

        // Back to day 3: the diamond should be waiting.
        WorldTime.setTime(level, 3, 12);
        TimelineItems.switchTo(level, WorldTime.hourIndex(3, 12));
        boolean onDay3 = chest.getItem(0).is(net.minecraft.world.item.Items.DIAMOND);

        // Forward to day 7: empty again.
        WorldTime.setTime(level, 7, 12);
        TimelineItems.switchTo(level, WorldTime.hourIndex(7, 12));
        boolean onDay7 = chest.getItem(0).isEmpty();

        report("day 3 still holds what the chest held on day 3", onDay3);
        report("day 7 sees the chest after it was emptied", onDay7);

        chest.clearContent();
        chest.setChanged();
    }

    /**
     * Dropped items: drop a stack on day 3, pick it up on day 7, and going
     * back to day 3 must put it on the ground again.
     */
    private static void checkDroppedItemTimeline(MinecraftServer server) {
        ServerLevel level = server.overworld();
        BlockPos pos = new BlockPos(60, 76, 60);
        level.setBlockAndUpdate(pos.below(),
                net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(pos,
                net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());

        // Day 3: drop it.
        WorldTime.setTime(level, 3, 12);
        ItemEntity dropped = new ItemEntity(level, pos.getX() + 0.5, pos.getY(),
                pos.getZ() + 0.5, new ItemStack(net.minecraft.world.item.Items.EMERALD, 3));
        level.addFreshEntity(dropped);
        TimelineItems.onJoin(level, dropped);
        String id = dropped.getUUID().toString();
        boolean tracked = TimelineItems.objects(level).itemState(id, WorldTime.hourIndex(3, 12)) != null;

        // Day 7: picked up.
        WorldTime.setTime(level, 7, 12);
        TimelineItems.onLeave(level, dropped);
        dropped.discard();

        // Back to day 3: it should be lying there again.
        WorldTime.setTime(level, 3, 12);
        TimelineItems.switchTo(level, WorldTime.hourIndex(3, 12));
        ItemEntity restored = findItem(level, id);
        boolean backOnDay3 = restored != null
                && restored.getItem().is(net.minecraft.world.item.Items.EMERALD)
                && restored.getItem().getCount() == 3;

        // Day 7 again: gone once more.
        WorldTime.setTime(level, 7, 12);
        TimelineItems.switchTo(level, WorldTime.hourIndex(7, 12));
        boolean goneOnDay7 = findItem(level, id) == null;

        report("a dropped item is written to the timeline", tracked);
        report("day 3 has the drop that day 7 picked up", backOnDay3);
        report("day 7 does not have it either", goneOnDay7);

        // The stack travels as Base64 NBT, so the save format has to keep it.
        TimelineObjects objects = TimelineItems.objects(level);
        TimelineObjects reloaded = TimelineObjects.fromJson(objects.toJson());
        String[] reloadedState = reloaded.itemState(id, WorldTime.hourIndex(3, 12));
        ItemStack reloadedStack = reloadedState == null ? ItemStack.EMPTY
                : Nbt.loadStack(level.registryAccess(), reloadedState[1]);
        boolean stackSurvives = reloadedStack.is(net.minecraft.world.item.Items.EMERALD)
                && reloadedStack.getCount() == 3;
        boolean inventorySurvives = reloaded.containerContents(
                new BlockPos(56, 74, 56).asLong(), WorldTime.hourIndex(3, 12)) != null;
        boolean writes = true;
        try {
            objects.setDirty();
            level.getDataStorage().saveAndJoin();
        } catch (RuntimeException e) {
            LOGGER.info("  object timeline write failed: {}", e.toString());
            writes = false;
        }
        report("a stored item survives a save and reload", stackSurvives);
        report("a stored chest survives a save and reload", inventorySurvives);
        report("the item timeline can be written to disk", writes);

        ItemEntity leftover = findItem(level, id);
        if (leftover != null) {
            leftover.discard();
        }
        TimelineItems.clearLive();
    }

    private static ItemEntity findItem(ServerLevel level, String uuid) {
        var wanted = java.util.UUID.fromString(uuid);
        for (ItemEntity item : level.getEntitiesOfClass(ItemEntity.class,
                new net.minecraft.world.phys.AABB(level.getMinY(), level.getMinY(),
                        level.getMinY(), level.getMaxY(), level.getMaxY(), level.getMaxY()),
                e -> e.getUUID().equals(wanted))) {
            return item;
        }
        return null;
    }

    /**
     * Same day, different hours: the whole point of moving from days to hours.
     */
    private static void checkHourlyTimeline(MinecraftServer server) {
        ServerLevel level = server.overworld();
        BlockPos spot = new BlockPos(64, 78, 64);
        var air = net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
        var stone = net.minecraft.world.level.block.Blocks.STONE.defaultBlockState();
        var gold = net.minecraft.world.level.block.Blocks.GOLD_BLOCK.defaultBlockState();

        level.setBlockAndUpdate(spot, air);

        // Day 3, 10:00 - build it.
        TimelineTestHelper.editAs(level, spot, air, stone, WorldTime.hourIndex(3, 10));
        // Day 3, 14:00 - swap it for gold. Same day, four hours later.
        TimelineTestHelper.editAs(level, spot, stone, gold, WorldTime.hourIndex(3, 14));

        // Back to 10:00: the stone build has to be back.
        WorldTime.setTime(level, 3, 10);
        Timeline.switchTo(level, WorldTime.hourIndex(3, 10));
        boolean atTenAm = level.getBlockState(spot) == stone;

        // Forward to 14:00: gold again.
        WorldTime.setTime(level, 3, 14);
        Timeline.switchTo(level, WorldTime.hourIndex(3, 14));
        boolean atTwoPm = level.getBlockState(spot) == gold;

        // Midday, between the two.
        WorldTime.setTime(level, 3, 12);
        Timeline.switchTo(level, WorldTime.hourIndex(3, 12));
        boolean midday = level.getBlockState(spot) == stone;

        report("the same day at 10am shows the morning build", atTenAm);
        report("the same day at 2pm shows the afternoon change", atTwoPm);
        report("an hour between the two shows the earlier state", midday);

        TimelineTestHelper.editAs(level, spot, level.getBlockState(spot), air,
                WorldTime.hourIndex(4, 9));
        WorldTime.setTime(level, 3, 12);
        Timeline.switchTo(level, WorldTime.hourIndex(3, 12));
    }

    /**
     * The headline feature: build on day 3, break it on day 7, and it must be
     * back when you drop to day 3 again.
     */
    private static void checkBlockTimeline(MinecraftServer server) {
        ServerLevel level = server.overworld();
        Timeline.clearPending();

        BlockPos spot = new BlockPos(40, 70, 40);
        var air = net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
        var stone = net.minecraft.world.level.block.Blocks.STONE.defaultBlockState();
        var gold = net.minecraft.world.level.block.Blocks.GOLD_BLOCK.defaultBlockState();

        // Day 3: build three blocks. Day 7: replace them with gold.
        TimelineTestHelper.editAs(level, spot, air, stone, WorldTime.hourIndex(3, 12));
        boolean recorded = Timeline.history(level).isTracked(spot.asLong());

        TimelineTestHelper.editAs(level, spot, stone, gold, WorldTime.hourIndex(7, 12));

        // Drop back to day 3 and rebuild the world for that day.
        WorldTime.setTime(level, 3, 12);
        Timeline.switchTo(level, WorldTime.hourIndex(3, 12));
        boolean backOnDay3 = level.getBlockState(spot) == stone;

        // Forward to day 7 again: the gold must return.
        WorldTime.setTime(level, 7, 12);
        Timeline.switchTo(level, WorldTime.hourIndex(7, 12));
        boolean forwardToDay7 = level.getBlockState(spot) == gold;

        // Day 1 predates everything: the spot goes back to what it was before
        // the very first record.
        WorldTime.setTime(level, 1, 12);
        Timeline.switchTo(level, WorldTime.hourIndex(1, 12));
        boolean beforeEverything = level.getBlockState(spot) == air;

        // Midpoint between the two records (day 5): still the day-3 build.
        WorldTime.setTime(level, 5, 12);
        Timeline.switchTo(level, WorldTime.hourIndex(5, 12));
        boolean midpoint = level.getBlockState(spot) == stone;

        report("a block edit is written to the timeline", recorded);
        report("day 3 shows the build that day 7 destroyed", backOnDay3);
        report("day 7 shows the later edit again", forwardToDay7);
        report("a day before everything reverts the block", beforeEverything);
        insidesFollowTheClock(level, spot.above(4));
        report("days between records show the earlier state", midpoint);

        // The save has to survive a restart, so the on-disk form must carry
        // every record. Round-trip it and compare, then force a real write so
        // a broken codec would blow up here rather than silently lose builds.
        TimelineHistory saved = Timeline.history(level);
        TimelineHistory reloaded = TimelineHistory.fromJson(saved.toJson());
        boolean survives = reloaded.size() == saved.size()
                && reloaded.resolve(spot.asLong(), WorldTime.hourIndex(3, 12)) == saved.resolve(spot.asLong(), WorldTime.hourIndex(3, 12))
                && reloaded.resolve(spot.asLong(), WorldTime.hourIndex(7, 12)) == saved.resolve(spot.asLong(), WorldTime.hourIndex(7, 12))
                && reloaded.resolve(spot.asLong(), WorldTime.hourIndex(1, 12)) == saved.resolve(spot.asLong(), WorldTime.hourIndex(1, 12));
        boolean writes = true;
        try {
            saved.setDirty();
            level.getDataStorage().saveAndJoin();
        } catch (RuntimeException e) {
            LOGGER.info("  timeline write failed: {}", e.toString());
            writes = false;
        }

        report("the timeline survives a save and reload", survives);
        report("the timeline can be written to disk", writes);

        // Leave the world as we found it.
        TimelineTestHelper.editAs(level, spot, level.getBlockState(spot), air, 9);
        WorldTime.setTime(level, 3, 12);
        Timeline.switchTo(level, WorldTime.hourIndex(3, 12));
        Timeline.clearPending();
    }

    /**
     * A throwaway ServerPlayer.
     *
     * <p>Deliberately never added to the world: it is only used for its
     * persistent data and as a coordinate holder, and a player entity left in
     * a level would get ticked by the server loop.</p>
     */
    private static ServerPlayer mockPlayer(MinecraftServer server) {
        try {
            ServerLevel level = server.overworld();
            return new ServerPlayer(server, level,
                    new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "TVASelfTest"),
                    ClientInformation.createDefault());
        } catch (RuntimeException e) {
            LOGGER.info("  [SKIP] could not build a test player: {}", e.toString());
            return null;
        }
    }

    /**
     * Scans down from the top of the world for the first solid block.
     *
     * <p>The heightmap helpers can answer before a chunk is generated, so the
     * test world would report an unusable spot; reading the blocks forces the
     * column to exist and gives a position where entities can actually spawn.</p>
     */
    private static BlockPos openSky(ServerLevel level, int x, int z) {
        for (int y = level.getMaxY() - 1; y >= level.getMinY(); y--) {
            BlockPos pos = new BlockPos(x, y, z);
            if (!level.getBlockState(pos).isAir()) {
                return pos.above();
            }
        }
        return new BlockPos(x, level.getMaxY() - 2, z);
    }

    // ------------------------------------------------------------------

    // ------------------------------------------------------------------
    // 5.0.0: manners, the Loom, the Void, outfits
    // ------------------------------------------------------------------

    private static void checkManners(MinecraftServer server) {
        String[] rude = {"you are stupid", "you're so dumb", "shut up", "i hate you", "stupid", "ugly clock", "you suck",
                "ur annoying", "go away", "you are the worst", "why are you so useless", "stupid clock", "your jokes are lame"};
        String[] polite = {"how do i kill the stupid zombies", "you are not stupid", "is a bad omen dangerous?", "i am dumb",
                "how do i craft a tempad", "what is the worst biome", "my base is ugly", "tell me a joke", "hi", "i'm bored",
                "how old are you", "why is my portal broken", "can you find me a trash can", "you're the best", "i don't hate you",
                "how do you fix a broken sword", "do you like old maps", "i fell off a bad cliff", "the creeper was annoying"};
        StringBuilder wrong = new StringBuilder();
        for (String line : rude) {
            if (com.tvatech.ai.MinutesTemper.insult(line) < 0) {
                wrong.append(" [missed: ").append(line).append(']');
            }
        }
        for (String line : polite) {
            if (com.tvatech.ai.MinutesTemper.insult(line) >= 0) {
                wrong.append(" [took offence: ").append(line).append(']');
            }
        }
        if (!wrong.isEmpty()) {
            LOGGER.info("  manners:{}", wrong);
        }
        report("Miss Minutes can tell rude from polite", wrong.isEmpty());

        ServerPlayer player = mockPlayer(server);
        if (player == null) {
            report("rudeness earns pranks and sorry ends them", false);
            return;
        }
        boolean offended = MinutesGrudge.hear(player, "you are stupid") != null && MinutesGrudge.cross(player) == 3;
        for (int i = 0; i < 9; i++) {
            player.getInventory().setItem(i, new ItemStack(ModContent.CHRONOVIUM_INGOT.get(), i + 1));
        }
        for (int round = 0; round < 40; round++) {
            for (int kind = 0; kind < MinutesGrudge.PRANKS; kind++) {
                MinutesGrudge.prank(player, kind);
            }
        }
        int kept = 0;
        for (int i = 0; i < 9; i++) {
            kept += player.getInventory().getItem(i).getCount();
        }
        report("her pranks never lose or hurt anything", kept == 45 && player.getHealth() == player.getMaxHealth());
        boolean calm = MinutesGrudge.hear(player, "ok sorry") != null && MinutesGrudge.cross(player) == 0;
        report("rudeness earns pranks and sorry ends them", offended && calm
                && MinutesGrudge.hear(player, "how do i craft a tempad") == null);
    }

    private static void checkFinale(MinecraftServer server) {
        ServerPlayer player = mockPlayer(server);
        if (player == null) {
            report("the big finale", false);
            return;
        }
        int before = Workshop.doorTime(player);
        int marks = Workshop.marks(player);
        for (int i = 0; i < Workshop.UPGRADES; i++) {
            TvaData.setEntityInt(player, "tva_up_" + i, 2);
        }
        report("O.B.'s upgrades do something", Workshop.doorTime(player) == before + 200
                && Workshop.marks(player) == marks + 8);
        boolean poor = TimeTravel.hasPower(player, 1);
        TvaData.setEntityInt(player, "tva_god", 1);
        report("God Loki travels for free", !poor && GodLoki.is(player) && TimeTravel.consumeBatteries(player, 5));
        int found = 0;
        for (var advancement : server.getAdvancements().getAllAdvancements()) {
            for (String step : Guide.STEPS) {
                found += advancement.id().toString().equals("tvatech:" + step) ? 1 : 0;
            }
        }
        report("every step of the guide exists", found == Guide.STEPS.length && Guide.next(0b1011) == 2);
        report("the horned crown goes on your head", ModContent.HORNED_CROWN.get() != null);
    }

    private static void checkHeist(MinecraftServer server) {
        ServerLevel tva = server.getLevel(TemPadMenu.TVA);
        ServerPlayer player = mockPlayer(server);
        if (tva == null || player == null) {
            report("the TVA has a Loom of its own", false);
            return;
        }
        TvaVault.ensureBuilt(tva, BlockPos.ZERO);
        report("the TVA has a Loom of its own, and a way to it", LoomRoom.isStanding(tva));
        tva.removeBlock(LoomRoom.LOOM, false);
        player.getInventory().add(new ItemStack(ModContent.TEMPORAL_LOOM_ITEM.get()));
        boolean wanted = NexusEvents.steal(player) && NexusEvents.state(player) == NexusEvents.HEIST;
        report("taking it makes you wanted", wanted && !LoomRoom.isBack(server));
        boolean back = LoomRoom.takeBack(player);
        report("Minutemen put it back", back && LoomRoom.isBack(server) && !LoomRoom.takeBack(player));
        NexusEvents.clear(player.getUUID());
    }

    private static void checkLoom(MinecraftServer server) {
        ServerLevel level = server.overworld();
        ServerPlayer player = mockPlayer(server);
        BlockPos pos = new BlockPos(40, 250, 40);
        level.getChunk(pos);
        level.setBlock(pos, ModContent.TEMPORAL_LOOM.get().defaultBlockState(), 3);
        if (player == null || !(level.getBlockEntity(pos) instanceof com.tvatech.block.TemporalLoomBlockEntity loom)) {
            report("the Temporal Loom can be placed", false);
            return;
        }
        player.setPos(42.5, 250, 40.5);
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,
                new ItemStack(ModContent.CHRONOVIUM_INGOT.get(), 20));
        boolean unbuilt = !TemporalLoom.isBuilt(level, pos);
        feedLoom(player, level, pos, 1);
        report("an unfinished Loom takes no chronovium", unbuilt && loom.fuel() == 0);

        level.setBlock(pos.below(), ModContent.ARC_REACTOR.get().defaultBlockState(), 3);
        for (int[] c : new int[][]{{2, 0}, {-2, 0}, {0, 2}, {0, -2}}) {
            level.setBlock(pos.offset(c[0], -1, c[1]), ModContent.CHRONOVIUM_BLOCK.get().defaultBlockState(), 3);
        }
        int batteries = TimeTravel.batteryCount(player);
        boolean before = TemporalLoom.powers(player);
        feedLoom(player, level, pos, 5);
        TemporalLoom.tick(level, pos, loom);
        boolean lit = level.getBlockState(pos).getValue(com.tvatech.block.TemporalLoomBlock.LIT);
        report("a fed Loom runs and powers gadgets nearby", !before && lit && TemporalLoom.percent(loom.fuel()) == 50
                && TemporalLoom.powers(player) && TimeTravel.consumeBatteries(player, 3)
                && TimeTravel.batteryCount(player) == batteries);
        player.setPos(140.5, 250, 40.5);
        report("the Loom's power has a limit", !TemporalLoom.powers(player));
        player.setPos(42.5, 250, 40.5);

        feedLoom(player, level, pos, 6);
        TemporalLoom.tick(level, pos, loom);
        boolean warned = loom.fuse() > 0;
        loom.set(TemporalLoom.SAFE / 2, loom.fuse());
        TemporalLoom.tick(level, pos, loom);
        report("an overfed Loom warns first and calms down again", warned && loom.fuse() == 0);
        loom.set(TemporalLoom.SAFE * 2, 0);
        for (int i = 0; i <= TemporalLoom.FUSE; i++) {
            if (level.getBlockEntity(pos) == loom) {
                TemporalLoom.tick(level, pos, loom);
            }
        }
        report("ignore the warning and it goes boom", !level.getBlockState(pos).is(ModContent.TEMPORAL_LOOM.get()));
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                level.removeBlock(pos.offset(dx, -1, dz), false);
            }
        }
        level.removeBlock(pos, false);
    }

    private static void feedLoom(ServerPlayer player, ServerLevel level, BlockPos pos, int times) {
        for (int i = 0; i < times; i++) {
            TemporalLoom.interact(player, level, pos, net.minecraft.world.InteractionHand.MAIN_HAND);
        }
    }

    private static void checkVoid(MinecraftServer server) {
        ServerLevel level = server.getLevel(TheVoid.VOID);
        report("the Void exists", level != null);
        if (level == null) {
            return;
        }
        long start = System.nanoTime();
        int loot = 0;
        int solid = 0;
        int columns = 0;
        for (int cx = 0; cx < 9; cx++) {
            for (int cz = 0; cz < 9; cz++) {
                level.getChunk(cx, cz);
                VoidLand.shape(level, cx, cz);
                for (int x = cx * 16; x < cx * 16 + 16; x++) {
                    for (int z = cz * 16; z < cz * 16 + 16; z++) {
                        columns++;
                        if (!level.getBlockState(new BlockPos(x, VoidLand.BASE - 2, z)).isAir()) {
                            solid++;
                        }
                        for (int y = VoidLand.BASE; y < VoidLand.BASE + 26; y++) {
                            if (level.getBlockEntity(new BlockPos(x, y, z)) instanceof net.minecraft.world.Container barrel
                                    && !barrel.isEmpty()) {
                                loot++;
                            }
                        }
                    }
                }
            }
        }
        LOGGER.info("  the Void: {} loot barrels in 81 chunks, {} ms", loot, (System.nanoTime() - start) / 1_000_000);
        report("the Void has ground everywhere and loot to find", solid == columns && loot >= 10);
        report("a shaped chunk is left alone", !VoidLand.shape(level, 4, 4));
        report("the arrow points the right way", TheVoid.arrow(0.0F, 0, 10).equals("\u2191")
                && TheVoid.arrow(0.0F, -10, 0).equals("\u2192") && TheVoid.arrow(90.0F, -10, 0).equals("\u2191")
                && TheVoid.arrow(0.0F, 0, -10).equals("\u2193"));
    }

    private static void checkStaff(MinecraftServer server) {
        report("Miss Minutes knows about hunting", contains("how do i hunt variants", "Mobius")
                && contains("where is mobius", "big hall") && contains("what are merits for", "merits"));
        report("ranks go up at the right case", VariantHunts.rank(0) == 0 && VariantHunts.rank(1) == 0
                && VariantHunts.rank(2) == 1 && VariantHunts.rank(9) == 2 && VariantHunts.rank(500) == 4
                && VariantHunts.toNextRank(3) == 2 && VariantHunts.toNextRank(20) == 0);
        ServerLevel tva = server.getLevel(TemPadMenu.TVA);
        java.util.List<String> bad = tva == null ? java.util.List.of("no TVA") : TvaStaff.badPosts(tva);
        bad.forEach(post -> LOGGER.info("  bad post: {}", post));
        report("everybody at the TVA has room to stand or a chair", bad.isEmpty());
        ServerPlayer hunter = mockPlayer(server);
        if (hunter == null) {
            report("a new hunter gets easy work", false);
            return;
        }
        int[] offers = VariantHunts.offers(hunter);
        report("a new hunter gets easy work", offers.length == 6 && VariantHunts.rankFor(offers[0]) == 0
                && VariantHunts.rankFor(offers[2]) == 0 && VariantHunts.rankFor(offers[4]) > 0
                && java.util.Arrays.equals(offers, VariantHunts.offers(hunter)));
        boolean room = true;
        for (int i = 0; i < TvaStaff.CREW; i++) {
            room &= TvaStaff.employ(hunter, com.tvatech.entity.TvaPerson.RUNNER, 8999);
        }
        report("four hired variants and no more", room && TvaStaff.crew(hunter) == TvaStaff.CREW
                && !TvaStaff.employ(hunter, com.tvatech.entity.TvaPerson.RUNNER, 1));
    }

    private static void checkEndOfTime(MinecraftServer server) {
        report("Miss Minutes knows the Citadel, nexus events and the badge",
                contains("what is a nexus event", "root") && contains("who is he who remains", "Citadel")
                        && contains("how do i get my own office", "Badge"));
        report("far jumps strain the timeline more, up to a point", NexusEvents.strainOf(0) > 0
                && NexusEvents.strainOf(20) > NexusEvents.strainOf(0)
                && NexusEvents.strainOf(100_000) == NexusEvents.strainOf(200_000));
        ServerLevel edge = server.getLevel(TheVoid.VOID);
        boolean castle = false;
        if (edge != null) {
            CitadelLand.ensureBuilt(edge);
            castle = TimeTravel.isSafe(edge, CitadelLand.LANDING)
                    && !edge.getBlockState(CitadelLand.LANDING.below()).isAir();
        }
        report("the Citadel has room to land", castle);
        ServerLevel tva = server.getLevel(TemPadMenu.TVA);
        int slot = tva == null ? -1 : TvaOffices.build(tva);
        report("an office is a safe place to arrive", slot >= 0 && TvaOffices.isBuilt(tva, slot)
                && TimeTravel.isSafe(tva, TvaOffices.entrance(slot)));
        ServerPlayer rookie = mockPlayer(server);
        if (rookie == null) {
            report("a rookie has no partner", false);
            return;
        }
        TvaStaff.employ(rookie, com.tvatech.entity.TvaPerson.RUNNER, 1);
        Career.choosePartner(rookie, 0);
        report("a rookie has no partner", Career.partner(rookie) < 0);
    }

    private static void checkNewNotes() {
        report("Miss Minutes knows the Void, the Loom and the outfits",
                contains("what is the void", "Alioth") && contains("who is alioth", "smoke")
                        && contains("how do i build the temporal loom", "Arc Reactor")
                        && contains("what happens when i get pruned", "Void")
                        && contains("where do i get a mobius jacket", "wool")
                        && contains("how do i craft a time stick", "chrono battery"));
    }

    private static void checkOutfits(MinecraftServer server) {
        ServerPlayer player = mockPlayer(server);
        if (player == null) {
            report("outfits can be worn", false);
            return;
        }
        var slots = java.util.Map.of(
                ModContent.MINUTEMAN_HELMET.get(), net.minecraft.world.entity.EquipmentSlot.HEAD,
                ModContent.MINUTEMAN_CHESTPLATE.get(), net.minecraft.world.entity.EquipmentSlot.CHEST,
                ModContent.MOBIUS_JACKET.get(), net.minecraft.world.entity.EquipmentSlot.CHEST,
                ModContent.VARIANT_JACKET.get(), net.minecraft.world.entity.EquipmentSlot.CHEST,
                ModContent.MINUTEMAN_LEGGINGS.get(), net.minecraft.world.entity.EquipmentSlot.LEGS,
                ModContent.MOBIUS_TROUSERS.get(), net.minecraft.world.entity.EquipmentSlot.LEGS,
                ModContent.MINUTEMAN_BOOTS.get(), net.minecraft.world.entity.EquipmentSlot.FEET,
                ModContent.MOBIUS_SHOES.get(), net.minecraft.world.entity.EquipmentSlot.FEET);
        boolean right = true;
        for (var entry : slots.entrySet()) {
            right &= player.getEquipmentSlotForItem(new ItemStack(entry.getKey())) == entry.getValue();
        }
        report("outfits can be worn", right);
    }

    // >>long text
    /** A big world's history has to survive a trip to the disk. */
    private static void checkLongText() {
        String text = "chest \u20ac ".repeat(30000);
        boolean same = false;
        try {
            var tag = new net.minecraft.nbt.CompoundTag();
            tag.put("data", com.tvatech.util.SavedText.CODEC.encodeStart(net.minecraft.nbt.NbtOps.INSTANCE, text).getOrThrow());
            var file = new java.io.ByteArrayOutputStream();
            net.minecraft.nbt.NbtIo.write(tag, new java.io.DataOutputStream(file));
            var back = net.minecraft.nbt.NbtIo.read(new java.io.DataInputStream(
                    new java.io.ByteArrayInputStream(file.toByteArray())));
            same = text.equals(com.tvatech.util.SavedText.CODEC.parse(net.minecraft.nbt.NbtOps.INSTANCE, back.get("data")).getOrThrow());
            var old = new net.minecraft.nbt.CompoundTag();
            old.putString("data", "{}");
            back = old;
            same &= "{}".equals(com.tvatech.util.SavedText.CODEC.parse(net.minecraft.nbt.NbtOps.INSTANCE, back.get("data")).getOrThrow());
        } catch (java.io.IOException | RuntimeException e) {
            LOGGER.info("  long text: {}", e.toString());
        }
        report("a long history survives saving, and old saves still load", same);

        TimelineObjects chests = new TimelineObjects();
        net.minecraft.core.BlockPos chest = new net.minecraft.core.BlockPos(1, 64, 1);
        chests.recordContainerRaw(chest.asLong(), 50, "full", chest);
        chests.recordItem("item", 50, true, "stack", "1,2,3");
        TimelineObjects again = TimelineObjects.fromJson(chests.toJson());
        report("a chest keeps its first known insides after a restart",
                "full".equals(again.containerContents(chest.asLong(), 10))
                        && "full".equals(again.containerContents(chest.asLong(), 60)));
        report("a dropped item is not there before it was dropped",
                !again.itemAlive("item", 10) && again.itemAlive("item", 60) && !chests.itemAlive("item", 10));
    }
    // <<long text

    private static void report(String name, boolean ok) {
        LOGGER.info("  [{}] {}", ok ? "PASS" : "FAIL", name);
    }

    /** A chest, a furnace and a plain block, changed in the live world like a player would. */
    private static void insidesFollowTheClock(ServerLevel level, BlockPos chestPos) {
        BlockPos furnacePos = chestPos.above();
        BlockPos housePos = furnacePos.above();
        var air = net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
        WorldTime.setTime(level, 20, 7);
        Timeline.watch(level, chestPos);
        for (BlockPos pos : java.util.List.of(chestPos, furnacePos, housePos)) {
            level.setBlock(pos, air, 3);
        }
        WorldTime.setTime(level, 20, 8);
        Timeline.watch(level, chestPos);
        level.setBlock(chestPos, net.minecraft.world.level.block.Blocks.CHEST.defaultBlockState(), 3);
        level.setBlock(furnacePos, net.minecraft.world.level.block.Blocks.FURNACE.defaultBlockState(), 3);
        put(level, chestPos, 5, new ItemStack(net.minecraft.world.item.Items.DIAMOND, 7));
        put(level, furnacePos, 1, new ItemStack(net.minecraft.world.item.Items.COAL, 9));

        WorldTime.setTime(level, 22, 8);
        Timeline.watch(level, chestPos);
        put(level, chestPos, 5, ItemStack.EMPTY);
        put(level, furnacePos, 1, new ItemStack(net.minecraft.world.item.Items.COAL, 2));
        level.setBlock(housePos, net.minecraft.world.level.block.Blocks.BRICKS.defaultBlockState(), 3);

        WorldTime.setTime(level, 20, 9);
        report("chests go back in time", count(level, chestPos, 5) == 7);
        report("furnaces go back in time", count(level, furnacePos, 1) == 9);
        report("a later house is not there yet", level.getBlockState(housePos).isAir());

        WorldTime.setTime(level, 19, 8);
        report("a day before the chest there is no chest", level.getBlockState(chestPos).isAir());
        var spilled = level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
                new net.minecraft.world.phys.AABB(chestPos).inflate(3.0),
                item -> item.getItem().is(net.minecraft.world.item.Items.DIAMOND)
                        || item.getItem().is(net.minecraft.world.item.Items.COAL));
        report("a chest that vanishes spills nothing", spilled.isEmpty());

        WorldTime.setTime(level, 22, 9);
        report("the present comes back", count(level, chestPos, 5) == 0 && count(level, furnacePos, 1) == 2
                && level.getBlockState(housePos).is(net.minecraft.world.level.block.Blocks.BRICKS));

        TimelineHistory again = TimelineHistory.fromJson(Timeline.history(level).toJson());
        report("the history survives a restart", again.resolve(housePos.asLong(), WorldTime.hourIndex(20, 9))
                == Timeline.history(level).resolve(housePos.asLong(), WorldTime.hourIndex(20, 9))
                && again.isTracked(housePos.asLong()));

        level.getServer().getCommands().performPrefixedCommand(
                level.getServer().createCommandSourceStack().withSuppressedOutput(), "time set 1000");
        Timeline.sync(level.getServer());
        report("a time command takes nothing away",
                level.getBlockState(housePos).is(net.minecraft.world.level.block.Blocks.BRICKS));

        // With friends around, a trip only moves the clock.
        WorldTime.setTime(level, 30, 8);
        Timeline.watch(level, chestPos);
        put(level, chestPos, 5, new ItemStack(net.minecraft.world.item.Items.DIAMOND, 3));
        TvaConfig.multiplayerRewind = false;
        Timeline.shared = true;
        WorldTime.setTime(level, 1, 8);
        boolean stays = level.getBlockState(housePos).is(net.minecraft.world.level.block.Blocks.BRICKS)
                && count(level, chestPos, 5) == 3;
        WorldTime.setTime(level, 30, 9);
        Timeline.shared = false;
        TvaConfig.multiplayerRewind = true;
        report("nobody's house is taken away on a server", stays
                && level.getBlockState(housePos).is(net.minecraft.world.level.block.Blocks.BRICKS)
                && count(level, chestPos, 5) == 3 && WorldTime.now(level)[0] == 30);

        Timeline.watch(level, chestPos);
        for (BlockPos pos : java.util.List.of(housePos, furnacePos, chestPos)) {
            level.removeBlockEntity(pos);
            level.setBlock(pos, air, 3);
        }
        Timeline.sweep(level);
    }

    private static void put(ServerLevel level, BlockPos pos, int slot, ItemStack stack) {
        ((net.minecraft.world.Container) level.getBlockEntity(pos)).setItem(slot, stack);
    }

    private static int count(ServerLevel level, BlockPos pos, int slot) {
        return level.getBlockEntity(pos) instanceof net.minecraft.world.Container container
                ? container.getItem(slot).getCount() : -1;
    }
}
