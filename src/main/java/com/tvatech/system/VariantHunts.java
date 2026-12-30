package com.tvatech.system;

import com.tvatech.ModContent;
import com.tvatech.TvaConfig;
import com.tvatech.TvaMessages;
import com.tvatech.entity.TvaPerson;
import com.tvatech.network.TvaNetwork;
import com.tvatech.util.TvaData;
import com.tvatech.util.TvaFeedback;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/**
 * Variant hunts: Mobius hands out a case, the hunter wears the variant down,
 * collars it, walks it into the courtroom and says what happens to it.
 *
 * <p>A case is saved on its hunter as a handful of numbers. The variant itself
 * is a prop, put back from those numbers after a restart or a long walk.</p>
 */
public final class VariantHunts {

    private VariantHunts() {}

    private static final String KEY_KIND = "tva_case";
    private static final String KEY_STATE = "tva_case_state";
    private static final String KEY_SEED = "tva_case_seed";
    private static final String KEY_X = "tva_case_x";
    private static final String KEY_Z = "tva_case_z";
    /** The last place in the Overworld they were seen; cases happen around it. */
    private static final String KEY_HOME_X = "tva_case_home_x";
    private static final String KEY_HOME_Z = "tva_case_home_z";
    private static final String KEY_MERITS = "tva_merits";
    private static final String KEY_CLOSED = "tva_cases_closed";
    /** Goes up with every case taken or dropped, so the offers change. */
    private static final String KEY_FILE = "tva_case_file";
    private static final String[] KEYS = {KEY_KIND, KEY_STATE, KEY_SEED, KEY_X, KEY_Z, KEY_HOME_X, KEY_HOME_Z,
            KEY_MERITS, KEY_CLOSED, KEY_FILE};

    public static final int AT_LARGE = 1;
    public static final int CAUGHT = 2;

    /** Cases closed before each rank. */
    private static final int[] RANKS = {0, 2, 5, 10, 20};
    public static final int CRIMES = 12;

    public static final int PRUNE = 0;
    public static final int RESET = 1;
    public static final int HIRE = 2;

    /** What Mobius keeps in his desk. */
    public record Ware(Supplier<Item> item, int count, int price, int rank) {}

    public static final List<Ware> WARES = List.of(
            new Ware(() -> ModContent.CHRONO_BATTERY.get(), 4, 1, 0),
            new Ware(() -> ModContent.TIME_COLLAR.get(), 2, 1, 0),
            new Ware(() -> ModContent.CHRONOVIUM_INGOT.get(), 6, 2, 0),
            new Ware(() -> ModContent.TIME_STICK.get(), 1, 6, 1),
            new Ware(() -> ModContent.MOBIUS_MOBILE.get(), 1, 6, 1),
            new Ware(() -> ModContent.TEMPORAL_LOOM_ITEM.get(), 1, 10, 2));

    private static final int DAZE = 14 * 20;
    private static final Random RANDOM = new Random();

    /** The moving parts of one hunter's case. Rebuilt from the saved numbers. */
    private static final class Hunt {
        TvaPerson variant;
        final List<TvaPerson> copies = new ArrayList<>();
        int age;
        int swing;
        int trick;
        int dazed;
        /** Where the hunter is about to be sent, while that place still loads. */
        BlockPos landing;
        int loading;
        int looks;
        /** How often a captive has waited for its hunter to land. */
        int waited;
        /** The hired variant that came along. */
        TvaPerson partner;
        int jab;
        /** Ticks since the judge sat down, or -1 outside a trial. */
        int trial = -1;
    }

    private static final Map<UUID, Hunt> HUNTS = new HashMap<>();
    private static final Map<UUID, Integer> CLICKED = new HashMap<>();

    // ------------------------------------------------------------------
    // The numbers
    // ------------------------------------------------------------------

    private static int get(ServerPlayer player, String key) {
        return TvaData.entityInt(player, key, 0);
    }

    private static void put(ServerPlayer player, String key, int value) {
        TvaData.setEntityInt(player, key, value);
    }

    public static int rank(int closed) {
        int rank = 0;
        while (rank + 1 < RANKS.length && closed >= RANKS[rank + 1]) {
            rank++;
        }
        return rank;
    }

    static int closed(ServerPlayer player) {
        return get(player, KEY_CLOSED);
    }

    static int rankOf(ServerPlayer player) {
        return rank(closed(player));
    }

    static void pay(ServerPlayer player, int merits) {
        put(player, KEY_MERITS, get(player, KEY_MERITS) + merits);
    }

    /** Takes merits away, if there are enough of them. */
    static boolean charge(ServerPlayer player, int merits) {
        if (get(player, KEY_MERITS) < merits) {
            return false;
        }
        put(player, KEY_MERITS, get(player, KEY_MERITS) - merits);
        return true;
    }

    /** Cases still to close for the next rank, or 0 at the top. */
    public static int toNextRank(int closed) {
        int rank = rank(closed);
        return rank + 1 < RANKS.length ? RANKS[rank + 1] - closed : 0;
    }

    /** What a case pays, in merits. */
    public static int pay(int kind) {
        return kind - TvaPerson.RUNNER + 2;
    }

    /** The rank a case asks for. */
    public static int rankFor(int kind) {
        return kind == TvaPerson.DOUBLE ? 2 : kind == TvaPerson.TRICKSTER ? 1 : 0;
    }

    /** The number on a variant's file. */
    public static String code(int seed) {
        return "L" + (1000 + Math.floorMod(seed, 9000));
    }

    /** The three files on Mobius' desk: kind and seed for each. They stay the same until one is taken. */
    static int[] offers(ServerPlayer player) {
        Random dice = new Random(player.getUUID().getLeastSignificantBits() ^ get(player, KEY_FILE) * 7919L);
        int middle = rank(get(player, KEY_CLOSED)) > 0 && dice.nextBoolean() ? TvaPerson.TRICKSTER : TvaPerson.BRUISER;
        return new int[]{TvaPerson.RUNNER, dice.nextInt(9000), middle, dice.nextInt(9000),
                middle == TvaPerson.TRICKSTER || rank(get(player, KEY_CLOSED)) >= 2 ? TvaPerson.DOUBLE
                        : TvaPerson.TRICKSTER, dice.nextInt(9000)};
    }

    public static void copy(ServerPlayer from, ServerPlayer to) {
        for (String key : KEYS) {
            put(to, key, get(from, key));
        }
        TvaStaff.copy(from, to);
        Career.copy(from, to);
        NexusEvents.copy(from, to);
        Citadel.copy(from, to);
    }

    /** The hunter left: the props go, the case stays with them. */
    public static void clear(UUID who) {
        CLICKED.remove(who);
        drop(who);
    }

    /** Takes the props of a case away; the case itself stays. */
    private static void drop(UUID who) {
        Hunt hunt = HUNTS.remove(who);
        if (hunt != null) {
            if (hunt.variant != null) {
                hunt.variant.discard();
            }
            dropCopies(hunt);
            dropPartner(hunt);
        }
    }

    private static void dropPartner(Hunt hunt) {
        if (hunt.partner != null) {
            hunt.partner.discard();
            hunt.partner = null;
        }
    }

    private static void dropCopies(Hunt hunt) {
        hunt.copies.forEach(TvaPerson::discard);
        hunt.copies.clear();
    }

    // ------------------------------------------------------------------
    // Clicking on people
    // ------------------------------------------------------------------

    /** Right-click on anybody. PASS lets the item in hand do its own thing. */
    public static InteractionResult interact(Player player, InteractionHand hand, Entity target) {
        if (!(target instanceof TvaPerson person)) {
            return InteractionResult.PASS;
        }
        if (person.role() == TvaPerson.REMAINS) {
            if (player instanceof ServerPlayer guest && hand == InteractionHand.MAIN_HAND) {
                Citadel.click(guest);
            }
            return InteractionResult.SUCCESS;
        }
        ItemStack stack = player.getItemInHand(hand);
        boolean wild = !person.isStaff() && !person.isCuffed();
        if (wild && stack.is(ModContent.TIME_STICK.get()) && TimeStick.mode(stack) == TimeStick.MODE_STUN) {
            return InteractionResult.PASS;
        }
        if (!(player instanceof ServerPlayer agent) || hand != InteractionHand.MAIN_HAND) {
            return InteractionResult.SUCCESS;
        }
        // One click can arrive twice, as "the entity" and as "this spot on the entity".
        Integer last = CLICKED.put(agent.getUUID(), agent.tickCount);
        if (last != null && Math.abs(agent.tickCount - last) < 4) {
            return InteractionResult.SUCCESS;
        }
        if (person.isStaff()) {
            if (person.role() == TvaPerson.MOBIUS) {
                openDesk(agent);
            } else if (person.role() == TvaPerson.OB) {
                Workshop.open(agent);
            } else if (person.role() != TvaPerson.JUDGE || !askAgain(agent) && !NexusEvents.askAgain(agent)) {
                TvaStaff.talk(agent, person);
                Career.did(agent, Career.TALKS);
            }
        } else if (!agent.getUUID().equals(person.hunter)) {
            TvaFeedback.actionBar(agent, TvaMessages.tell("case.not_yours"));
        } else if (person.isCuffed()) {
            if (!askAgain(agent)) {
                toCourt(agent);
            }
        } else if (person.isIllusion()) {
            poof(person);
        } else if (!person.isDazed()) {
            TvaFeedback.actionBar(agent, TvaMessages.tell("case.too_lively"));
        } else if (stack.is(ModContent.TIME_COLLAR.get())) {
            collar(agent, person, stack);
        } else {
            TvaFeedback.actionBar(agent, TvaMessages.tell("case.needs_collar"));
        }
        return InteractionResult.SUCCESS;
    }

    private static void collar(ServerPlayer player, TvaPerson person, ItemStack stack) {
        Hunt hunt = HUNTS.get(player.getUUID());
        if (hunt == null || hunt.variant != person) {
            return;
        }
        if (!player.getAbilities().instabuild) {
            stack.shrink(1);
        }
        put(player, KEY_STATE, CAUGHT);
        dropCopies(hunt);
        dropPartner(hunt);
        person.setDazed(false);
        person.setCuffed(true);
        person.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        ServerLevel level = (ServerLevel) person.level();
        level.sendParticles(ParticleTypes.ELECTRIC_SPARK, person.getX(), person.getY() + 1.5, person.getZ(),
                30, 0.3, 0.2, 0.3, 0.1);
        level.playSound(null, person.blockPosition(), SoundEvents.CHAIN_PLACE, SoundSource.PLAYERS, 1.0F, 0.8F);
        TvaFeedback.chat(player, TvaMessages.tell("case.caught").withStyle(ChatFormatting.GOLD));
        TimeTravel.log(player, "Collared variant " + code(get(player, KEY_SEED)));
    }

    // ------------------------------------------------------------------
    // The desk
    // ------------------------------------------------------------------

    private static boolean atDesk(ServerPlayer player) {
        return !player.level().getEntitiesOfClass(TvaPerson.class, player.getBoundingBox().inflate(10.0),
                person -> person.role() == TvaPerson.MOBIUS && person.isStaff()).isEmpty();
    }

    static void openDesk(ServerPlayer player) {
        if (closed(player) > 0) {
            lend(player, ModContent.TVA_BADGE.get());
        }
        int[] offers = offers(player);
        send(player, 0, offers);
    }

    /**
     * One page of the case file screen: 0 the desk, 1 the verdict, 2 your own trial, 3 the badge, 4 the Citadel,
     * 5 the desk at the end of time, 6 the workshop, 7 the guide.
     */
    static void send(ServerPlayer player, int page, int... more) {
        StringBuilder out = new StringBuilder();
        out.append(page).append(',').append(get(player, KEY_MERITS)).append(',').append(get(player, KEY_CLOSED))
                .append(',').append(get(player, KEY_KIND)).append(',').append(get(player, KEY_STATE))
                .append(',').append(get(player, KEY_SEED)).append(',').append(TvaStaff.crew(player));
        for (int number : more) {
            out.append(',').append(number);
        }
        TvaNetwork.sendToPlayer(player, new TvaNetwork.CaseFilePayload(out.toString()));
    }

    /** Everything the case file screen can ask for. It arrives as /tvacase, so nothing here is taken on trust. */
    public static void act(ServerPlayer player, String what, int number) {
        if ("citadel".equals(what)) {
            Citadel.choose(player, number);
            return;
        }
        if ("timeline".equals(what)) {
            Council.order(player, number);
            return;
        }
        if ("guide".equals(what)) {
            Guide.open(player);
            return;
        }
        if (!TvaConfig.tvaStaff) {
            return;
        }
        if ("verdict".equals(what)) {
            verdict(player, number);
            return;
        }
        if ("plead".equals(what)) {
            NexusEvents.plead(player, number);
            return;
        }
        if (Workshop.act(player, what, number)) {
            return;
        }
        if (closed(player) > 0 && Career.act(player, what, number)) {
            return;
        }
        if (!atDesk(player)) {
            TvaFeedback.actionBar(player, TvaMessages.tell("case.not_here"));
            return;
        }
        switch (what) {
            case "take" -> take(player, number);
            case "go" -> toScene(player);
            case "drop" -> {
                if (get(player, KEY_KIND) != 0) {
                    end(player);
                    openDesk(player);
                }
            }
            case "buy" -> buy(player, number);
            default -> openDesk(player);
        }
    }

    private static void take(ServerPlayer player, int index) {
        int[] offers = offers(player);
        if (get(player, KEY_KIND) != 0 || index < 0 || index > 2
                || rank(get(player, KEY_CLOSED)) < rankFor(offers[index * 2])) {
            return;
        }
        ServerLevel world = player.level().getServer().overworld();
        BlockPos scene = scene(world, get(player, KEY_HOME_X), get(player, KEY_HOME_Z));
        put(player, KEY_KIND, offers[index * 2]);
        put(player, KEY_SEED, offers[index * 2 + 1]);
        put(player, KEY_STATE, AT_LARGE);
        put(player, KEY_X, scene.getX());
        put(player, KEY_Z, scene.getZ());
        put(player, KEY_FILE, get(player, KEY_FILE) + 1);
        lend(player, ModContent.VARIANT_SCANNER.get());
        lend(player, ModContent.TIME_COLLAR.get());
        TvaStaff.say(player, TvaMessages.plain("staff.name.mobius"), "case.brief." + (offers[index * 2] - TvaPerson.RUNNER));
        toScene(player);
    }

    /** Dry land, some way off. Asks the world generator, so no chunk is made just to look at it. */
    private static BlockPos scene(ServerLevel world, int homeX, int homeZ) {
        int x = homeX;
        int z = homeZ;
        for (int tries = 0; tries < 24; tries++) {
            double angle = RANDOM.nextDouble() * Math.PI * 2.0;
            double far = 220.0 + RANDOM.nextDouble() * 260.0 + tries * 40.0;
            x = homeX + (int) (Math.cos(angle) * far);
            z = homeZ + (int) (Math.sin(angle) * far);
            int ground = natural(world, x, z);
            if (ground > world.getSeaLevel() && world.getWorldBorder().isWithinBounds(new BlockPos(x, ground, z))) {
                break;
            }
        }
        return new BlockPos(x, 0, z);
    }

    /** How high the land is meant to be here, before caves and ravines. Loads nothing. */
    private static int natural(ServerLevel world, int x, int z) {
        return world.getChunkSource().getGenerator().getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG,
                world, world.getChunkSource().randomState());
    }

    private static BlockPos surface(ServerLevel world, int x, int z) {
        world.getChunk(x >> 4, z >> 4);
        return new BlockPos(x, world.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
    }

    private static void toScene(ServerPlayer player) {
        if (get(player, KEY_KIND) == 0 || get(player, KEY_STATE) != AT_LARGE) {
            return;
        }
        Hunt hunt = HUNTS.computeIfAbsent(player.getUUID(), k -> new Hunt());
        if (hunt.landing != null || TemporalTravelFX.isTravelling(player)) {
            return;
        }
        hunt.looks = 0;
        look(player, hunt);
        TvaFeedback.chat(player, TvaMessages.tell("case.track"));
    }

    /** Picks a place near the variant, on dry land, and has it loaded in the background. */
    private static void look(ServerPlayer player, Hunt hunt) {
        ServerLevel world = player.level().getServer().overworld();
        double angle = RANDOM.nextDouble() * Math.PI * 2.0;
        int x = get(player, KEY_X);
        int z = get(player, KEY_Z);
        for (int i = 0; i < 12; i++) {
            int nearX = get(player, KEY_X) + (int) (Math.cos(angle + i) * 30.0);
            int nearZ = get(player, KEY_Z) + (int) (Math.sin(angle + i) * 30.0);
            if (natural(world, nearX, nearZ) > world.getSeaLevel()) {
                x = nearX;
                z = nearZ;
                break;
            }
        }
        hunt.landing = new BlockPos(x, 0, z);
        hunt.loading = 0;
        hunt.looks++;
        load(world, hunt.landing);
    }

    /** Asks for a chunk without waiting for it. The ticket runs out by itself. */
    private static void load(ServerLevel world, BlockPos at) {
        world.getChunkSource().addTicketWithRadius(TicketType.PORTAL, new ChunkPos(at.getX() >> 4, at.getZ() >> 4), 2);
    }

    /** Waits for the ground at the far end, then opens the way there. */
    private static void depart(ServerPlayer player, Hunt hunt) {
        if (!atDesk(player)) {
            // Wandered off meanwhile. Mobius can always be asked again.
            hunt.landing = null;
            return;
        }
        ServerLevel world = player.level().getServer().overworld();
        BlockPos at = hunt.landing;
        if (!world.hasChunkAt(at)) {
            if (++hunt.loading % 100 == 0) {
                load(world, at);
            }
            if (hunt.loading % 20 == 0) {
                TvaFeedback.actionBar(player, TvaMessages.tell("case.loading"));
            }
            return;
        }
        BlockPos to = surface(world, at.getX(), at.getZ());
        boolean hole = to.getY() < natural(world, at.getX(), at.getZ()) - 6 || !TimeTravel.isSafe(world, to);
        if (hole && hunt.looks < 3) {
            look(player, hunt);
            return;
        }
        hunt.landing = null;
        move(player, world, TimeTravel.nearestSafe(world, to));
    }

    /** The Authority pays for trips on duty: no batteries, and no time sickness. */
    private static void move(ServerPlayer player, ServerLevel level, BlockPos to) {
        if (TemporalTravelFX.isTravelling(player) || TheVoid.blocks(player)) {
            return;
        }
        int duration = TemporalTravelFX.durationTicks();
        if (duration <= 0 || !TemporalTravelFX.begin(player, level, to, duration)) {
            TimeTravel.travel(player, level, to);
        }
    }

    private static void toCourt(ServerPlayer player) {
        ServerLevel tva = player.level().getServer().getLevel(TemPadMenu.TVA);
        if (tva == null) {
            return;
        }
        if (player.level() == tva) {
            TvaFeedback.actionBar(player, TvaMessages.tell("case.this_way"));
            return;
        }
        move(player, tva, TimeTravel.nearestSafe(tva, new BlockPos(-17, TvaBuilding.FLOOR + 1, -21)));
    }

    private static void lend(ServerPlayer player, Item item) {
        if (!player.getInventory().contains(new ItemStack(item))) {
            give(player, new ItemStack(item));
        }
    }

    private static void give(ServerPlayer player, ItemStack stack) {
        if (!player.getInventory().add(stack)) {
            player.drop(stack, false, net.minecraft.util.Prediction.SERVER_ONLY);
        }
    }

    private static void buy(ServerPlayer player, int index) {
        if (index < 0 || index >= WARES.size()) {
            return;
        }
        Ware ware = WARES.get(index);
        int merits = get(player, KEY_MERITS);
        if (merits < ware.price() || rank(get(player, KEY_CLOSED)) < ware.rank()) {
            return;
        }
        put(player, KEY_MERITS, merits - ware.price());
        give(player, new ItemStack(ware.item().get(), ware.count()));
        player.level().playSound(null, player.blockPosition(), SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS,
                0.6F, 0.9F);
        openDesk(player);
    }

    /** Closes the file, whatever the outcome. */
    private static void end(ServerPlayer player) {
        put(player, KEY_KIND, 0);
        put(player, KEY_STATE, 0);
        drop(player.getUUID());
    }

    // ------------------------------------------------------------------
    // Every tick
    // ------------------------------------------------------------------

    public static void tick(MinecraftServer server) {
        for (ServerPlayer player : new ArrayList<>(server.getPlayerList().getPlayers())) {
            boolean outside = player.level() == server.overworld();
            if (outside && player.tickCount % 100 == 0) {
                put(player, KEY_HOME_X, player.getBlockX());
                put(player, KEY_HOME_Z, player.getBlockZ());
            }
            if (get(player, KEY_KIND) == 0 || !TvaConfig.tvaStaff) {
                drop(player.getUUID());
                continue;
            }
            if (!player.isAlive() || player.isSpectator() || player.isChangingDimension()) {
                continue;
            }
            Hunt hunt = HUNTS.computeIfAbsent(player.getUUID(), k -> new Hunt());
            if (hunt.variant != null && hunt.variant.isRemoved()) {
                hunt.variant = null;
            }
            hunt.age++;
            if (get(player, KEY_STATE) == CAUGHT) {
                escort(player, hunt);
            } else {
                if (hunt.landing != null) {
                    depart(player, hunt);
                }
                chase(player, hunt, outside);
            }
        }
    }

    private static TvaPerson appear(ServerPlayer player, ServerLevel level, double x, double y, double z, boolean copy) {
        int kind = get(player, KEY_KIND);
        int seed = get(player, KEY_SEED);
        TvaPerson person = new TvaPerson(ModContent.PERSON.get(), level);
        person.become(kind, seed, player.getUUID().toString());
        person.hunter = player.getUUID();
        person.setIllusion(copy);
        person.setPos(x, y, z);
        person.setCustomName(kind == TvaPerson.DOUBLE
                ? TvaMessages.plain("case.name.double", player.getGameProfile().name())
                : TvaMessages.plain("case.name", code(seed)));
        double health = kind == TvaPerson.RUNNER ? 14.0 : kind == TvaPerson.TRICKSTER ? 34.0 : 40.0;
        person.getAttribute(Attributes.MAX_HEALTH).setBaseValue(health);
        person.setHealth((float) health);
        if (get(player, KEY_STATE) == CAUGHT) {
            person.setCuffed(true);
        } else {
            arm(player, person, kind);
        }
        level.addFreshEntity(person);
        return person;
    }

    private static void arm(ServerPlayer player, TvaPerson person, int kind) {
        if (kind == TvaPerson.BRUISER) {
            person.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_AXE));
        } else if (kind == TvaPerson.TRICKSTER) {
            person.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.GOLDEN_SWORD));
        } else if (kind == TvaPerson.DOUBLE) {
            // Whatever the original is wearing, down to the enchantments. Nothing of it ever drops.
            for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST,
                    EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
                person.setItemSlot(slot, player.getItemBySlot(slot).copy());
            }
            person.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
        }
    }

    private static void chase(ServerPlayer player, Hunt hunt, boolean outside) {
        ServerLevel level = (ServerLevel) player.level();
        double wasX = get(player, KEY_X) + 0.5;
        double wasZ = get(player, KEY_Z) + 0.5;
        if (hunt.age % 5 == 0 && holding(player, ModContent.VARIANT_SCANNER.get())) {
            scan(player, hunt, outside, wasX, wasZ);
        }
        if (!outside) {
            dropPartner(hunt);
            return;
        }
        TvaPerson variant = hunt.variant;
        if (variant == null || hunt.dazed > 0) {
            partner(level, player, hunt);
        }
        if (variant == null) {
            double dx = player.getX() - wasX;
            double dz = player.getZ() - wasZ;
            BlockPos at = BlockPos.containing(wasX, player.getY(), wasZ);
            if (dx * dx + dz * dz < 56.0 * 56.0 && hunt.age % 10 == 0 && level.hasChunkAt(at)) {
                BlockPos ground = TimeTravel.nearestSafe(level, surface(level, at.getX(), at.getZ()));
                hunt.variant = appear(player, level, ground.getX() + 0.5, ground.getY(), ground.getZ() + 0.5, false);
                hunt.dazed = 0;
                hunt.trick = 60;
            }
            return;
        }
        if (hunt.age % 20 == 0) {
            put(player, KEY_X, variant.getBlockX());
            put(player, KEY_Z, variant.getBlockZ());
        }
        if (hunt.dazed > 0) {
            daze(level, player, hunt);
            return;
        }
        hunt.swing--;
        hunt.trick--;
        partner(level, player, hunt);
        hunt.copies.removeIf(Entity::isRemoved);
        double distance = Math.sqrt(variant.distanceToSqr(player));
        switch (get(player, KEY_KIND)) {
            case TvaPerson.RUNNER -> run(player, hunt, distance);
            case TvaPerson.TRICKSTER -> {
                if (hunt.trick <= 0 && distance < 20.0) {
                    trick(level, player, hunt);
                }
                fight(player, hunt, variant, distance, 4.0F, 26);
                for (TvaPerson copy : hunt.copies) {
                    follow(copy, player, 1.0);
                }
            }
            case TvaPerson.DOUBLE -> {
                if (hunt.trick <= 0 && distance < 24.0) {
                    behind(level, player, variant);
                    hunt.trick = 110 + RANDOM.nextInt(60);
                }
                fight(player, hunt, variant, distance, 5.0F, 20);
            }
            default -> fight(player, hunt, variant, distance, 6.0F, 28);
        }
    }

    // ------------------------------------------------------------------
    // The partner
    // ------------------------------------------------------------------

    /** Is the hired variant in this slot out on a case? */
    static boolean isOut(ServerPlayer player, int slot) {
        Hunt hunt = HUNTS.get(player.getUUID());
        return hunt != null && hunt.partner != null && Career.partner(player) == slot;
    }

    /** One of the hired variants comes along and helps in its own way. */
    private static void partner(ServerLevel level, ServerPlayer player, Hunt hunt) {
        int slot = Career.partner(player);
        TvaPerson partner = hunt.partner;
        if (slot < 0) {
            dropPartner(hunt);
            return;
        }
        if (partner == null || partner.isRemoved() || partner.level() != level
                || partner.distanceToSqr(player) > 26.0 * 26.0) {
            if (hunt.age % 10 != 0 || falling(player) || TemporalTravelFX.isTravelling(player)) {
                return;
            }
            dropPartner(hunt);
            BlockPos at = TimeTravel.nearestSafe(level, player.blockPosition().relative(player.getDirection().getClockWise()));
            hunt.partner = TvaStaff.partner(player, slot, level, Vec3.atBottomCenterOf(at));
            arm(player, hunt.partner, hunt.partner.role());
            level.sendParticles(ParticleTypes.PORTAL, at.getX() + 0.5, at.getY() + 1.0, at.getZ() + 0.5,
                    24, 0.3, 0.6, 0.3, 0.05);
            return;
        }
        hunt.jab--;
        TvaPerson variant = hunt.variant;
        if (variant == null || variant.isRemoved() || variant.isDazed() || partner.distanceToSqr(variant) > 22.0 * 22.0) {
            if (partner.distanceToSqr(player) > 12.0) {
                follow(partner, player, 1.25);
            } else {
                partner.getNavigation().stop();
            }
            return;
        }
        follow(partner, variant, 1.2);
        if (partner.distanceToSqr(variant) > 6.0) {
            if (hunt.jab < -80) {
                // No way to walk there: skip the walk.
                hunt.jab = 10;
                BlockPos at = TimeTravel.nearestSafe(level, variant.blockPosition().relative(variant.getDirection()));
                partner.teleportTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
                level.sendParticles(ParticleTypes.PORTAL, at.getX() + 0.5, at.getY() + 1.0, at.getZ() + 0.5,
                        24, 0.3, 0.6, 0.3, 0.05);
            }
            return;
        }
        if (hunt.jab > 0) {
            return;
        }
        hunt.jab = 30;
        partner.swing(InteractionHand.MAIN_HAND,
                    net.minecraft.world.item.component.SwingAnimation.DEFAULT);
        level.playSound(null, variant.blockPosition(), SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.PLAYERS, 0.7F, 1.0F);
        level.sendParticles(ParticleTypes.CRIT, variant.getX(), variant.getY() + 1.2, variant.getZ(), 8, 0.3, 0.3, 0.3, 0.1);
        switch (partner.role()) {
            // Runners trip it up, tricksters keep it busy, the others just hit.
            case TvaPerson.RUNNER -> variant.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 50, 1));
            case TvaPerson.TRICKSTER -> hunt.swing = Math.max(hunt.swing, 45);
            default -> {
            }
        }
        variant.setHealth(variant.getHealth() - (partner.role() == TvaPerson.BRUISER ? 3.0F
                : partner.role() == TvaPerson.DOUBLE ? 2.5F : 1.0F));
    }

    static boolean holding(ServerPlayer player, Item item) {
        return player.getMainHandItem().is(item) || player.getOffhandItem().is(item);
    }

    private static void scan(ServerPlayer player, Hunt hunt, boolean outside, double wasX, double wasZ) {
        if (!outside) {
            TvaFeedback.actionBar(player, TvaMessages.plain("case.scan_far").withStyle(ChatFormatting.GOLD));
            return;
        }
        double dx = (hunt.variant == null ? wasX : hunt.variant.getX()) - player.getX();
        double dz = (hunt.variant == null ? wasZ : hunt.variant.getZ()) - player.getZ();
        int distance = (int) Math.sqrt(dx * dx + dz * dz);
        TvaFeedback.actionBar(player, TvaMessages.plain("case.scan", TheVoid.arrow(player.getYRot(), dx, dz),
                String.valueOf(distance)).withStyle(ChatFormatting.GOLD));
        // Faster the closer you get.
        if (hunt.age % (distance < 12 ? 5 : distance < 40 ? 15 : 40) == 0) {
            player.level().playSound(null, player.blockPosition(), SoundEvents.UI_BUTTON_CLICK.value(),
                    SoundSource.PLAYERS, 0.12F, 1.9F);
        }
    }

    // ------------------------------------------------------------------
    // How they behave
    // ------------------------------------------------------------------

    private static void follow(TvaPerson person, Entity target, double speed) {
        person.getLookControl().setLookAt(target, 30.0F, 30.0F);
        if (person.tickCount % 8 == 0 || person.getNavigation().isDone()) {
            person.getNavigation().moveTo(target, speed);
        }
    }

    /** Runs whenever the hunter gets close, and has to catch its breath now and then. */
    private static void run(ServerPlayer player, Hunt hunt, double distance) {
        TvaPerson variant = hunt.variant;
        boolean winded = hunt.age % 180 > 135;
        if (winded) {
            variant.getNavigation().stop();
            variant.getLookControl().setLookAt(player, 30.0F, 30.0F);
            if (hunt.age % 6 == 0) {
                ((ServerLevel) variant.level()).sendParticles(ParticleTypes.CLOUD, variant.getX(),
                        variant.getY() + 1.6, variant.getZ(), 2, 0.1, 0.05, 0.1, 0.01);
            }
            return;
        }
        if (distance < 18.0 && (variant.getNavigation().isDone() || hunt.age % 20 == 0)) {
            Vec3 away = variant.position().subtract(player.position()).multiply(1.0, 0.0, 1.0).normalize();
            double bend = (RANDOM.nextDouble() - 0.5) * 1.6;
            double x = variant.getX() + (away.x * Math.cos(bend) - away.z * Math.sin(bend)) * 14.0;
            double z = variant.getZ() + (away.x * Math.sin(bend) + away.z * Math.cos(bend)) * 14.0;
            ServerLevel level = (ServerLevel) variant.level();
            if (level.hasChunkAt(BlockPos.containing(x, variant.getY(), z))) {
                variant.getNavigation().moveTo(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                        (int) Math.floor(x), (int) Math.floor(z)), z, 1.15);
            }
        }
    }

    private static void fight(ServerPlayer player, Hunt hunt, TvaPerson variant, double distance, float damage, int pause) {
        if (player.isCreative() || distance > 40.0) {
            variant.getLookControl().setLookAt(player, 30.0F, 30.0F);
            return;
        }
        follow(variant, player, 1.0);
        if (distance < 2.4 && hunt.swing <= 0 && variant.hasLineOfSight(player)) {
            hunt.swing = pause;
            variant.swing(InteractionHand.MAIN_HAND,
                    net.minecraft.world.item.component.SwingAnimation.DEFAULT);
            player.hurtServer(player.level(), player.damageSources().mobAttack(variant), damage);
        }
    }

    /** A trickster is somewhere else, and so are its copies. */
    private static void trick(ServerLevel level, ServerPlayer player, Hunt hunt) {
        hunt.trick = 120 + RANDOM.nextInt(60);
        dropCopies(hunt);
        double turn = RANDOM.nextDouble() * Math.PI * 2.0;
        for (int i = 0; i < 4; i++) {
            double angle = turn + Math.PI * 0.5 * i;
            BlockPos at = TimeTravel.nearestSafe(level, player.blockPosition().offset(
                    (int) Math.round(Math.cos(angle) * 6.0), 0, (int) Math.round(Math.sin(angle) * 6.0)));
            flash(level, at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
            if (i == 0) {
                flash(level, hunt.variant.getX(), hunt.variant.getY(), hunt.variant.getZ());
                hunt.variant.teleportTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
            } else {
                hunt.copies.add(appear(player, level, at.getX() + 0.5, at.getY(), at.getZ() + 0.5, true));
            }
        }
        level.playSound(null, player.blockPosition(), SoundEvents.ILLUSIONER_MIRROR_MOVE, SoundSource.HOSTILE, 1.0F, 1.2F);
    }

    /** Your double owns a TemPad too. */
    static void behind(ServerLevel level, ServerPlayer player, TvaPerson variant) {
        double yaw = Math.toRadians(player.getYRot());
        BlockPos at = TimeTravel.nearestSafe(level, BlockPos.containing(player.getX() + Math.sin(yaw) * 2.5,
                player.getY(), player.getZ() - Math.cos(yaw) * 2.5));
        level.sendParticles(ParticleTypes.PORTAL, variant.getX(), variant.getY() + 1.0, variant.getZ(),
                40, 0.3, 0.8, 0.3, 0.1);
        variant.teleportTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
        level.sendParticles(ParticleTypes.ELECTRIC_SPARK, at.getX() + 0.5, at.getY() + 1.0, at.getZ() + 0.5,
                30, 0.3, 0.8, 0.3, 0.1);
        level.playSound(null, at, SoundEvents.PORTAL_TRAVEL, SoundSource.HOSTILE, 0.25F, 1.8F);
    }

    private static void flash(ServerLevel level, double x, double y, double z) {
        level.sendParticles(ParticleTypes.HAPPY_VILLAGER, x, y + 1.0, z, 24, 0.4, 0.8, 0.4, 0.0);
    }

    private static void poof(TvaPerson copy) {
        ServerLevel level = (ServerLevel) copy.level();
        flash(level, copy.getX(), copy.getY(), copy.getZ());
        level.playSound(null, copy.blockPosition(), SoundEvents.FIRE_EXTINGUISH, SoundSource.HOSTILE, 0.5F, 1.8F);
        copy.discard();
    }

    /** Only players can hurt a variant, and a touch is enough for a copy. */
    public static boolean mayHurt(TvaPerson person, DamageSource source) {
        if (!(source.getEntity() instanceof ServerPlayer player)) {
            return false;
        }
        if (person.role() == TvaPerson.REMAINS && !Council.has(person) && !Citadel.mayHurt(player)) {
            return false;
        }
        if (person.isIllusion()) {
            poof(person);
            return false;
        }
        return true;
    }

    /** Down, not dead. There is a short while to put a collar on. */
    public static void wornDown(TvaPerson person) {
        if (Council.beaten(person)) {
            return;
        }
        if (person.role() == TvaPerson.REMAINS) {
            Citadel.beaten(person);
            return;
        }
        Hunt hunt = person.hunter == null ? null : HUNTS.get(person.hunter);
        if (hunt == null || hunt.variant != person || person.isDazed()) {
            return;
        }
        person.setDazed(true);
        person.getNavigation().stop();
        hunt.dazed = DAZE;
        dropCopies(hunt);
        ServerPlayer hunter = person.level().getServer().getPlayerList().getPlayer(person.hunter);
        if (hunter != null) {
            TvaFeedback.chat(hunter, TvaMessages.tell("case.dazed").withStyle(ChatFormatting.GOLD));
        }
    }

    private static void daze(ServerLevel level, ServerPlayer player, Hunt hunt) {
        TvaPerson variant = hunt.variant;
        variant.getNavigation().stop();
        if (hunt.dazed % 8 == 0) {
            double angle = hunt.dazed * 0.35;
            level.sendParticles(ParticleTypes.CRIT, variant.getX() + Math.cos(angle) * 0.5, variant.getY() + 1.45,
                    variant.getZ() + Math.sin(angle) * 0.5, 2, 0.05, 0.02, 0.05, 0.0);
        }
        if (--hunt.dazed == 0) {
            variant.setDazed(false);
            variant.setHealth(variant.getMaxHealth() * 0.5F);
            TvaFeedback.actionBar(player, TvaMessages.tell("case.recovered"));
        }
    }

    // ------------------------------------------------------------------
    // The walk to court, and the trial
    // ------------------------------------------------------------------

    private static boolean inCourt(ServerPlayer player) {
        return TemPadMenu.TVA.equals(player.level().dimension())
                && player.getX() > -40.0 && player.getX() < -20.0 && player.getZ() > -40.0 && player.getZ() < -5.0
                && player.getY() > TvaBuilding.FLOOR && player.getY() < TvaBuilding.FLOOR + 10;
    }

    /** In the air, and not by flying, swimming or riding: a bad moment to put somebody next to them. */
    private static boolean falling(ServerPlayer player) {
        return !player.onGround() && !player.getAbilities().flying && !player.isInWater() && !player.isPassenger();
    }

    private static void escort(ServerPlayer player, Hunt hunt) {
        ServerLevel level = (ServerLevel) player.level();
        if (TheVoid.isIn(player)) {
            return;
        }
        TvaPerson variant = hunt.variant;
        if (variant == null || variant.level() != level || hunt.trial < 0 && variant.distanceToSqr(player) > 18 * 18) {
            // Wherever the hunter goes, the collar goes.
            if (hunt.age % 10 != 0 || TemporalTravelFX.isTravelling(player)
                    || falling(player) && ++hunt.waited < 6) {
                return;
            }
            if (variant != null) {
                variant.discard();
            }
            BlockPos at = TimeTravel.nearestSafe(level, player.blockPosition().relative(
                    player.getDirection().getOpposite()));
            hunt.variant = appear(player, level, at.getX() + 0.5, at.getY(), at.getZ() + 0.5, false);
            hunt.trial = -1;
            hunt.waited = 0;
            level.sendParticles(ParticleTypes.PORTAL, at.getX() + 0.5, at.getY() + 1.0, at.getZ() + 0.5,
                    24, 0.3, 0.6, 0.3, 0.05);
            return;
        }
        if (hunt.age % 30 == 0) {
            level.sendParticles(ParticleTypes.ELECTRIC_SPARK, variant.getX(), variant.getY() + 1.5, variant.getZ(),
                    3, 0.2, 0.05, 0.2, 0.02);
        }
        if (inCourt(player)) {
            trial(level, player, hunt);
            return;
        }
        if (hunt.trial >= 0) {
            // Walked out on the judge. It starts again when they come back.
            hunt.trial = -1;
        }
        if (variant.distanceToSqr(player) > 9.0) {
            follow(variant, player, 1.25);
        } else {
            variant.getNavigation().stop();
            variant.getLookControl().setLookAt(player, 30.0F, 30.0F);
        }
        if (hunt.age % 60 == 0) {
            TvaFeedback.actionBar(player, TvaMessages.plain(TemPadMenu.TVA.equals(level.dimension())
                    ? "case.this_way" : "case.to_court").withStyle(ChatFormatting.GOLD));
        }
    }

    /** Ticks between two lines in court. */
    private static final int LINE = 65;
    private static final int ASK = LINE * 4;

    private static void trial(ServerLevel level, ServerPlayer player, Hunt hunt) {
        TvaPerson variant = hunt.variant;
        int kind = get(player, KEY_KIND);
        int seed = get(player, KEY_SEED);
        if (++hunt.trial == 0) {
            variant.getNavigation().stop();
            // Two hunters can be in court at once: the second one's variant stands next to the first.
            long before = HUNTS.values().stream().filter(other -> other != hunt && other.trial >= 0).count();
            variant.teleportTo(TvaStaff.DOCK_X + Math.min(before, 2) * 1.1, TvaBuilding.FLOOR + 1, TvaStaff.DOCK_Z);
            TvaStaff.turn(variant, 180.0F);
            level.playSound(null, variant.blockPosition(), SoundEvents.ANVIL_LAND, SoundSource.NEUTRAL, 0.5F, 1.6F);
        }
        variant.getNavigation().stop();
        Component judge = TvaMessages.plain("staff.name.judge");
        if (hunt.trial == LINE / 2) {
            TvaStaff.say(player, judge, "court.open", variant.getName());
        } else if (hunt.trial == LINE + LINE / 2) {
            TvaStaff.say(player, judge, "court.charge", TvaMessages.plain("case.crime." + Math.floorMod(seed, CRIMES)));
        } else if (hunt.trial == LINE * 2 + LINE / 2) {
            TvaStaff.say(player, variant.getName(), "court.plea." + (kind - TvaPerson.RUNNER));
        } else if (hunt.trial == LINE * 3 + LINE / 2) {
            TvaStaff.say(player, judge, "court.ask");
        } else if (hunt.trial == ASK) {
            send(player, 1);
        } else if (hunt.trial > ASK && hunt.trial % 100 == 0) {
            TvaFeedback.actionBar(player, TvaMessages.plain("court.waiting").withStyle(ChatFormatting.GOLD));
        }
    }

    /** Clicking the judge or the accused brings the verdict screen back. */
    private static boolean askAgain(ServerPlayer player) {
        Hunt hunt = HUNTS.get(player.getUUID());
        if (hunt == null || hunt.trial < ASK) {
            return false;
        }
        send(player, 1);
        return true;
    }

    private static void verdict(ServerPlayer player, int choice) {
        Hunt hunt = HUNTS.get(player.getUUID());
        if (hunt == null || hunt.trial < ASK || hunt.variant == null || choice < PRUNE || choice > HIRE) {
            return;
        }
        int kind = get(player, KEY_KIND);
        int seed = get(player, KEY_SEED);
        if (choice == HIRE && !TvaStaff.employ(player, kind, seed)) {
            TvaFeedback.actionBar(player, TvaMessages.tell("court.no_room"));
            return;
        }
        ServerLevel level = (ServerLevel) player.level();
        TvaPerson variant = hunt.variant;
        level.playSound(null, variant.blockPosition(), SoundEvents.ANVIL_LAND, SoundSource.NEUTRAL, 0.6F, 1.8F);
        TvaStaff.say(player, TvaMessages.plain("staff.name.judge"), "court.verdict." + choice);
        double x = variant.getX();
        double y = variant.getY() + 1.0;
        double z = variant.getZ();
        if (choice == PRUNE) {
            level.sendParticles(ParticleTypes.SOUL, x, y, z, 40, 0.3, 0.9, 0.3, 0.02);
            level.sendParticles(ParticleTypes.ELECTRIC_SPARK, x, y, z, 25, 0.4, 0.9, 0.4, 0.05);
            level.playSound(null, variant.blockPosition(), SoundEvents.BEACON_DEACTIVATE, SoundSource.NEUTRAL, 0.8F, 1.6F);
        } else {
            level.sendParticles(ParticleTypes.PORTAL, x, y, z, 60, 0.3, 0.9, 0.3, 0.1);
            level.playSound(null, variant.blockPosition(), SoundEvents.PORTAL_TRAVEL, SoundSource.NEUTRAL, 0.3F, 1.5F);
        }

        int before = rank(get(player, KEY_CLOSED));
        int merits = pay(kind) + (choice == PRUNE ? 1 : choice == HIRE ? -1 : 0);
        put(player, KEY_MERITS, get(player, KEY_MERITS) + merits);
        put(player, KEY_CLOSED, get(player, KEY_CLOSED) + 1);
        Career.did(player, Career.CASES);
        lend(player, ModContent.TVA_BADGE.get());
        if (before == 0 && get(player, KEY_CLOSED) == 1) {
            TvaFeedback.chat(player, TvaMessages.tell("badge.given").withStyle(ChatFormatting.GOLD));
        }
        player.giveExperiencePoints(pay(kind) * (choice == RESET ? 60 : 25));
        give(player, new ItemStack(ModContent.TIME_COLLAR.get()));
        TvaFeedback.chat(player, TvaMessages.tell("case.closed", String.valueOf(merits)).withStyle(ChatFormatting.GOLD));
        int after = rank(get(player, KEY_CLOSED));
        if (after > before) {
            TvaFeedback.chat(player, TvaMessages.tell("case.promoted", TvaMessages.plain("rank." + after))
                    .withStyle(ChatFormatting.GOLD));
            if (after == Career.PARTNER_RANK || after == Career.OFFICE_RANK) {
                TvaFeedback.chat(player, TvaMessages.tell(after == Career.OFFICE_RANK ? "badge.office" : "badge.partner")
                        .withStyle(ChatFormatting.GOLD));
            }
            level.playSound(null, player.blockPosition(), SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.8F, 0.8F);
        }
        TimeTravel.log(player, "Closed the case of variant " + code(seed));
        MinecraftServer server = level.getServer();
        server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(),
                "advancement grant " + player.getGameProfile().name() + " only tvatech:case_closed");
        end(player);
    }
}
