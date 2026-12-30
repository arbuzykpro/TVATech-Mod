package com.tvatech;

import com.mojang.logging.LogUtils;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import com.tvatech.block.ArcReactorBlock;
import com.tvatech.block.ChronoviumBlock;
import com.tvatech.block.TimeDoorBlock;
import com.tvatech.item.TvaGadgetItem;
import com.tvatech.item.TvaTooltips;

import java.util.function.Supplier;

/**
 * Registry holders for every block and item in the mod.
 *
 * <p>Kept in one place so the creative tab, recipes and the event handlers all
 * talk about the exact same objects.</p>
 */
public final class ModContent {

    private ModContent() {}

    // ---------------------------------------------------------------------
    // Deferred registers
    // ---------------------------------------------------------------------
    public static final DeferredRegister<Block> BLOCKS =
            DeferredRegister.create(ForgeRegistries.BLOCKS, TVATech.MODID);

    public static final DeferredRegister<Item> ITEMS =
            DeferredRegister.create(ForgeRegistries.ITEMS, TVATech.MODID);

    public static final DeferredRegister<CreativeModeTab> TABS =
            DeferredRegister.create(net.minecraft.core.registries.Registries.CREATIVE_MODE_TAB, TVATech.MODID);

    public static final DeferredRegister<net.minecraft.world.level.block.entity.BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES, TVATech.MODID);

    public static final DeferredRegister<net.minecraft.world.entity.EntityType<?>> ENTITY_TYPES =
            DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, TVATech.MODID);

    // ---------------------------------------------------------------------
    // Blocks
    // ---------------------------------------------------------------------

    /** The glowing portal frame from the show. Traversal requires a TemPad. */
    public static final RegistryObject<Block> TIME_DOOR = BLOCKS.register("time_door",
            () -> new TimeDoorBlock(BlockBehaviour.Properties.of()
                    .setId(BLOCKS.key("time_door"))
                    .mapColor(MapColor.COLOR_ORANGE)
                    .strength(3.0F, 6.0F)
                    .sound(SoundType.COPPER)
                    .lightLevel(state -> state.getValue(TimeDoorBlock.OPEN) ? 15 : 4)
                    .noOcclusion()));

    /** Power source: lights the area and feeds the Mobius Mobile's abilities. */
    public static final RegistryObject<Block> ARC_REACTOR = BLOCKS.register("arc_reactor",
            () -> new ArcReactorBlock(BlockBehaviour.Properties.of()
                    .setId(BLOCKS.key("arc_reactor"))
                    .mapColor(MapColor.COLOR_LIGHT_BLUE)
                    .strength(4.0F, 8.0F)
                    .sound(SoundType.METAL)
                    .lightLevel(state -> 14)));

    /** Decorative chronovium alloy used to build TVA tech. */
    public static final RegistryObject<Block> CHRONOVIUM_BLOCK = BLOCKS.register("chronovium_block",
            () -> new ChronoviumBlock(BlockBehaviour.Properties.of()
                    .setId(BLOCKS.key("chronovium_block"))
                    .mapColor(MapColor.METAL)
                    .strength(5.0F, 6.0F)
                    .sound(SoundType.METAL)
                    .requiresCorrectToolForDrops()));

    /**
     * The reset charge: place it, dial the chunk radius, arm it, and the
     * countdown hands the area back to the past - completely.
     */
    public static final RegistryObject<Block> RESET_CHARGE = BLOCKS.register("reset_charge",
            () -> new com.tvatech.block.ResetChargeBlock(BlockBehaviour.Properties.of()
                    .setId(BLOCKS.key("reset_charge"))
                    .mapColor(MapColor.COLOR_ORANGE)
                    .strength(1.5F, 3.0F)
                    .sound(SoundType.AMETHYST)
                    .lightLevel(state -> 9)
                    .noOcclusion()));

    /** The heart of the machine that powers gadgets around it. */
    public static final RegistryObject<Block> TEMPORAL_LOOM = BLOCKS.register("temporal_loom",
            () -> new com.tvatech.block.TemporalLoomBlock(BlockBehaviour.Properties.of()
                    .setId(BLOCKS.key("temporal_loom"))
                    .mapColor(MapColor.GOLD)
                    .strength(4.0F, 8.0F)
                    .sound(SoundType.METAL)
                    .lightLevel(state -> state.getValue(com.tvatech.block.TemporalLoomBlock.LIT) ? 15 : 0)
                    .noOcclusion()));

    // --- TVA office furniture ---------------------------------------------

    /** A wall-mounted terminal: the amber scrolling screens of the Vault. */
    public static final RegistryObject<Block> COMPUTER = BLOCKS.register("computer",
            () -> new net.minecraft.world.level.block.RotatedPillarBlock(
                    BlockBehaviour.Properties.of()
                            .setId(BLOCKS.key("computer"))
                            .mapColor(MapColor.COLOR_ORANGE)
                            .strength(3.0F, 6.0F)
                            .sound(SoundType.WOOD)
                            .lightLevel(state -> 7)
                            .noOcclusion()));

    /** A full-height terminal bank, floor to ceiling. */
    public static final RegistryObject<Block> TERMINAL = BLOCKS.register("terminal",
            () -> new net.minecraft.world.level.block.RotatedPillarBlock(
                    BlockBehaviour.Properties.of()
                            .setId(BLOCKS.key("terminal"))
                            .mapColor(MapColor.COLOR_ORANGE)
                            .strength(3.5F, 6.0F)
                            .sound(SoundType.WOOD)
                            .lightLevel(state -> 11)
                            .noOcclusion()));

    /** A half-height console desk. */
    public static final RegistryObject<Block> CONSOLE = BLOCKS.register("console",
            () -> new net.minecraft.world.level.block.SlabBlock(BlockBehaviour.Properties.of()
                    .setId(BLOCKS.key("console"))
                    .mapColor(MapColor.COLOR_ORANGE)
                    .strength(2.5F, 5.0F)
                    .sound(SoundType.WOOD)
                    .lightLevel(state -> 5)));

    /**
     * The glowing surface of an open time door.
     *
     * <p>Deliberately has no item: a doorway is something the TemPad builds, not
     * something you carry around and place.</p>
     */
    public static final RegistryObject<Block> TIMEDOOR_FIELD = BLOCKS.register("timedoor_field",
            () -> new com.tvatech.block.TimedoorFieldBlock(BlockBehaviour.Properties.of()
                    .setId(BLOCKS.key("timedoor_field"))
                    .mapColor(MapColor.COLOR_ORANGE)
                    .noCollision()
                    .noOcclusion()
                    .lightLevel(state -> 11)
                    .strength(-1.0F, 3600000.0F)
                    .sound(SoundType.GLASS)));

    /**
     * Chronovium in the stone.
     *
     * <p>Mining one drops the ingot directly, the way nether ore drops a
     * nugget rather than making you smelt it first.</p>
     */
    public static final RegistryObject<Block> CHRONOVIUM_ORE = BLOCKS.register("chronovium_ore",
            () -> new Block(BlockBehaviour.Properties.of()
                    .setId(BLOCKS.key("chronovium_ore"))
                    .mapColor(MapColor.STONE)
                    .strength(3.0F, 3.0F)
                    .sound(SoundType.STONE)
                    .requiresCorrectToolForDrops()));

    /** The same ore, underground, where deepslate is the rock. */
    public static final RegistryObject<Block> DEEPSLATE_CHRONOVIUM_ORE =
            BLOCKS.register("deepslate_chronovium_ore",
                    () -> new Block(BlockBehaviour.Properties.of()
                            .setId(BLOCKS.key("deepslate_chronovium_ore"))
                            .mapColor(MapColor.DEEPSLATE)
                            .strength(4.5F, 3.0F)
                            .sound(SoundType.DEEPSLATE)
                            .requiresCorrectToolForDrops()));

    /**
     * Framed pictures on the Authority's walls.
     *
     * <p>No item: these are part of the building.</p>
     */
    public static final RegistryObject<Block> TVA_PICTURE = BLOCKS.register("tva_picture",
            () -> new com.tvatech.block.TvaPictureBlock(BlockBehaviour.Properties.of()
                    .setId(BLOCKS.key("tva_picture"))
                    .mapColor(MapColor.COLOR_ORANGE)
                    .strength(2.0F, 5.0F)
                    .sound(SoundType.WOOD)
                    .lightLevel(state -> 7)));

    // ---------------------------------------------------------------------
    // Items
    // ---------------------------------------------------------------------

    /** The Temporal Access Device. Opens doors through time. */
    public static final RegistryObject<Item> TEMPAD = ITEMS.register("tempad",
            () -> new TvaGadgetItem(new Item.Properties()
                    .setId(ITEMS.key("tempad"))
                    .stacksTo(1)
                    .rarity(Rarity.RARE), TvaTooltips.TEMPAD));

    /** Mobius' sliding mobile: variant scanner, timeline log, chrono abilities. */
    public static final RegistryObject<Item> MOBIUS_MOBILE = ITEMS.register("mobius_mobile",
            () -> new TvaGadgetItem(new Item.Properties()
                    .setId(ITEMS.key("mobius_mobile"))
                    .stacksTo(1)
                    .rarity(Rarity.RARE), TvaTooltips.MOBILE));

    /** Handheld barcode reader that tags living things with a variant ID. */
    public static final RegistryObject<Item> VARIANT_SCANNER = ITEMS.register("variant_scanner",
            () -> new TvaGadgetItem(new Item.Properties()
                    .setId(ITEMS.key("variant_scanner"))
                    .stacksTo(1), TvaTooltips.SCANNER));

    /** A collar other timelines mind: clamps on a mob or a fellow agent. */
    public static final RegistryObject<Item> TIME_COLLAR = ITEMS.register("time_collar",
            () -> new com.tvatech.item.TimeCollarItem(new Item.Properties()
                    .setId(ITEMS.key("time_collar"))
                    .stacksTo(16)));

    /** Orders a collared creature's last five seconds rolled back. */
    public static final RegistryObject<Item> TIME_COLLAR_REMOTE =
            ITEMS.register("time_collar_remote",
                    () -> new com.tvatech.item.TimeCollarRemoteItem(new Item.Properties()
                            .setId(ITEMS.key("time_collar_remote"))
                            .stacksTo(1)
                            .rarity(Rarity.RARE)));

    /** Spendable charge cell used to power the TemPad. */
    public static final RegistryObject<Item> CHRONO_BATTERY = ITEMS.register("chrono_battery",
            () -> new TvaGadgetItem(new Item.Properties()
                    .setId(ITEMS.key("chrono_battery")), TvaTooltips.BATTERY));

    /** Says who you are at the Authority, and what is on today. */
    public static final RegistryObject<Item> TVA_BADGE = ITEMS.register("tva_badge",
            () -> new TvaGadgetItem(new Item.Properties()
                    .setId(ITEMS.key("tva_badge"))
                    .stacksTo(1)
                    .rarity(Rarity.UNCOMMON), TvaTooltips.BADGE));

    /** The one battery that never runs dry. There is only one way to get it. */
    public static final RegistryObject<Item> ENDLESS_BATTERY = ITEMS.register("endless_battery",
            () -> new TvaGadgetItem(new Item.Properties()
                    .setId(ITEMS.key("endless_battery"))
                    .stacksTo(1)
                    .rarity(Rarity.EPIC), TvaTooltips.ENDLESS));

    /** Raw chronovium ore chunks, smelted into ingots. */
    public static final RegistryObject<Item> RAW_CHRONOVIUM = ITEMS.register("raw_chronovium",
            () -> new Item(new Item.Properties()
                    .setId(ITEMS.key("raw_chronovium"))));

    /** The alloy everything TVA is built from. */
    public static final RegistryObject<Item> CHRONOVIUM_INGOT = ITEMS.register("chronovium_ingot",
            () -> new Item(new Item.Properties()
                    .setId(ITEMS.key("chronovium_ingot"))));

    /**
     * The Authority's own field manual.
     *
     * <p>A plain item. The pages are applied the moment it is right-clicked, so
     * carrying it around does not mean carrying thirty pages of lore in the
     * item's data.</p>
     */
    public static final RegistryObject<Item> TVA_MANUAL = ITEMS.register("tva_manual",
            () -> new com.tvatech.item.TvaManualItem(new Item.Properties()
                    .setId(ITEMS.key("tva_manual"))
                    .stacksTo(1)
                    .rarity(Rarity.UNCOMMON)));

    /** One grip, two verdicts: prune a variant, or slow its time. */
    public static final RegistryObject<Item> TIME_STICK = ITEMS.register("time_stick",
            () -> new com.tvatech.item.TimeStickItem(new Item.Properties()
                    .setId(ITEMS.key("time_stick"))
                    .stacksTo(1)
                    .rarity(Rarity.RARE)));

    // ---------------------------------------------------------------------
    // Block items
    // ---------------------------------------------------------------------
    public static final RegistryObject<Item> RESET_CHARGE_ITEM = ITEMS.register("reset_charge",
            () -> new com.tvatech.item.ResetChargeItem(RESET_CHARGE.get(),
                    new Item.Properties().setId(ITEMS.key("reset_charge")).stacksTo(16)));

    /** Its one and only block entity: the dial memory. */
    public static final RegistryObject<net.minecraft.world.level.block.entity.BlockEntityType<com.tvatech.block.ResetChargeBlockEntity>> RESET_CHARGE_BE_TYPE =
            BLOCK_ENTITIES.register("reset_charge",
                    () -> new net.minecraft.world.level.block.entity.BlockEntityType<>(
                            com.tvatech.block.ResetChargeBlockEntity::new,
                            java.util.Set.of(RESET_CHARGE.get())));
    // --- outfits ---
    public static final RegistryObject<Item> MINUTEMAN_HELMET = ITEMS.register("minuteman_helmet",
            () -> com.tvatech.item.TvaOutfits.minutemanHelmet(new Item.Properties().setId(ITEMS.key("minuteman_helmet"))));
    public static final RegistryObject<Item> HORNED_CROWN = ITEMS.register("horned_crown",
            () -> com.tvatech.item.TvaOutfits.hornedCrown(new Item.Properties().setId(ITEMS.key("horned_crown"))));
    public static final RegistryObject<Item> MINUTEMAN_CHESTPLATE = ITEMS.register("minuteman_chestplate",
            () -> com.tvatech.item.TvaOutfits.minutemanChestplate(new Item.Properties().setId(ITEMS.key("minuteman_chestplate"))));
    public static final RegistryObject<Item> MINUTEMAN_LEGGINGS = ITEMS.register("minuteman_leggings",
            () -> com.tvatech.item.TvaOutfits.minutemanLeggings(new Item.Properties().setId(ITEMS.key("minuteman_leggings"))));
    public static final RegistryObject<Item> MINUTEMAN_BOOTS = ITEMS.register("minuteman_boots",
            () -> com.tvatech.item.TvaOutfits.minutemanBoots(new Item.Properties().setId(ITEMS.key("minuteman_boots"))));
    public static final RegistryObject<Item> MOBIUS_JACKET = ITEMS.register("mobius_jacket",
            () -> com.tvatech.item.TvaOutfits.mobiusJacket(new Item.Properties().setId(ITEMS.key("mobius_jacket"))));
    public static final RegistryObject<Item> MOBIUS_TROUSERS = ITEMS.register("mobius_trousers",
            () -> com.tvatech.item.TvaOutfits.mobiusTrousers(new Item.Properties().setId(ITEMS.key("mobius_trousers"))));
    public static final RegistryObject<Item> MOBIUS_SHOES = ITEMS.register("mobius_shoes",
            () -> com.tvatech.item.TvaOutfits.mobiusShoes(new Item.Properties().setId(ITEMS.key("mobius_shoes"))));
    public static final RegistryObject<Item> VARIANT_JACKET = ITEMS.register("variant_jacket",
            () -> com.tvatech.item.TvaOutfits.variantJacket(new Item.Properties().setId(ITEMS.key("variant_jacket"))));

    public static final RegistryObject<Item> TEMPORAL_LOOM_ITEM = ITEMS.register("temporal_loom",
            () -> new BlockItem(TEMPORAL_LOOM.get(), new Item.Properties().setId(ITEMS.key("temporal_loom")).stacksTo(16).rarity(Rarity.RARE)));

    public static final RegistryObject<net.minecraft.world.level.block.entity.BlockEntityType<com.tvatech.block.TemporalLoomBlockEntity>> TEMPORAL_LOOM_BE_TYPE =
            BLOCK_ENTITIES.register("temporal_loom",
                    () -> new net.minecraft.world.level.block.entity.BlockEntityType<>(com.tvatech.block.TemporalLoomBlockEntity::new,
                            java.util.Set.of(TEMPORAL_LOOM.get())));

    public static final RegistryObject<Item> TIME_DOOR_ITEM = ITEMS.register("time_door",
            () -> new BlockItem(TIME_DOOR.get(), new Item.Properties().setId(ITEMS.key("time_door")).stacksTo(16)));

    public static final RegistryObject<Item> ARC_REACTOR_ITEM = ITEMS.register("arc_reactor",
            () -> new BlockItem(ARC_REACTOR.get(), new Item.Properties().setId(ITEMS.key("arc_reactor")).stacksTo(16)));

    public static final RegistryObject<Item> CHRONOVIUM_BLOCK_ITEM = ITEMS.register("chronovium_block",
            () -> new BlockItem(CHRONOVIUM_BLOCK.get(), new Item.Properties().setId(ITEMS.key("chronovium_block")).stacksTo(64)));

    public static final RegistryObject<Item> COMPUTER_ITEM = ITEMS.register("computer",
            () -> new BlockItem(COMPUTER.get(), new Item.Properties().setId(ITEMS.key("computer")).stacksTo(64)));

    public static final RegistryObject<Item> TERMINAL_ITEM = ITEMS.register("terminal",
            () -> new BlockItem(TERMINAL.get(), new Item.Properties().setId(ITEMS.key("terminal")).stacksTo(64)));

    public static final RegistryObject<Item> CHRONOVIUM_ORE_ITEM = ITEMS.register("chronovium_ore",
            () -> new BlockItem(CHRONOVIUM_ORE.get(),
                    new Item.Properties().setId(ITEMS.key("chronovium_ore"))));

    public static final RegistryObject<Item> DEEPSLATE_CHRONOVIUM_ORE_ITEM =
            ITEMS.register("deepslate_chronovium_ore",
                    () -> new BlockItem(DEEPSLATE_CHRONOVIUM_ORE.get(),
                            new Item.Properties().setId(ITEMS.key("deepslate_chronovium_ore"))));
    public static final RegistryObject<Item> CONSOLE_ITEM = ITEMS.register("console",
            () -> new BlockItem(CONSOLE.get(), new Item.Properties().setId(ITEMS.key("console")).stacksTo(64)));

    // ---------------------------------------------------------------------
    // Entities
    // ---------------------------------------------------------------------
    /** The animated TVA portal body. Never spawns naturally and never saves. */
    public static final RegistryObject<net.minecraft.world.entity.EntityType<com.tvatech.entity.TvaPortalEntity>> TVA_PORTAL =
            ENTITY_TYPES.register("tva_portal",
                    () -> com.tvatech.entity.TvaPortalEntity.buildType()
                            .build(com.tvatech.entity.TvaPortalEntity.key("tva_portal")));

    /** Miss Minutes, the body. Only her agent can see her. */
    public static final RegistryObject<net.minecraft.world.entity.EntityType<com.tvatech.entity.MinutesEntity>> MINUTES =
            ENTITY_TYPES.register("minutes",
                    () -> com.tvatech.entity.MinutesEntity.buildType()
                            .build(com.tvatech.entity.TvaPortalEntity.key("minutes")));

    /** The Authority's staff and the variants it hunts. */
    public static final RegistryObject<net.minecraft.world.entity.EntityType<com.tvatech.entity.TvaPerson>> PERSON =
            ENTITY_TYPES.register("person", () -> com.tvatech.entity.TvaPerson.buildType()
                    .build(com.tvatech.entity.TvaPortalEntity.key("person")));

    public static final RegistryObject<net.minecraft.world.entity.EntityType<com.tvatech.entity.LoomEntity>> LOOM =
            ENTITY_TYPES.register("loom",
                    () -> com.tvatech.entity.LoomEntity.buildType()
                            .build(com.tvatech.entity.TvaPortalEntity.key("loom")));

    public static final RegistryObject<net.minecraft.world.entity.EntityType<com.tvatech.entity.BranchEntity>> BRANCH =
            ENTITY_TYPES.register("branch",
                    () -> com.tvatech.entity.BranchEntity.buildType()
                            .build(com.tvatech.entity.TvaPortalEntity.key("branch")));

    public static final RegistryObject<net.minecraft.world.entity.EntityType<com.tvatech.entity.AliothEntity>> ALIOTH =
            ENTITY_TYPES.register("alioth",
                    () -> com.tvatech.entity.AliothEntity.buildType()
                            .build(com.tvatech.entity.TvaPortalEntity.key("alioth")));

    /** Stands in for a player who is being spaghettified. */
    public static final RegistryObject<net.minecraft.world.entity.EntityType<com.tvatech.entity.NoodleEntity>> NOODLE =
            ENTITY_TYPES.register("noodle",
                    () -> com.tvatech.entity.NoodleEntity.buildType()
                            .build(com.tvatech.entity.TvaPortalEntity.key("noodle")));

    // ---------------------------------------------------------------------
    // Creative tab
    // ---------------------------------------------------------------------
    public static final RegistryObject<CreativeModeTab> TAB = TABS.register("tva_tech",
            () -> CreativeModeTab.builder()
                    .title(net.minecraft.network.chat.Component.translatable("itemGroup.tvatech.tva_tech"))
                    .icon(() -> TEMPAD.get().getDefaultInstance())
                    .displayItems((params, output) -> {
                        output.accept(TEMPAD.get());
                        output.accept(MOBIUS_MOBILE.get());
                        output.accept(VARIANT_SCANNER.get());
                        output.accept(TIME_COLLAR.get());
                        output.accept(TIME_COLLAR_REMOTE.get());
                        output.accept(CHRONO_BATTERY.get());
                        output.accept(ENDLESS_BATTERY.get());
                        output.accept(TVA_BADGE.get());
                        output.accept(RAW_CHRONOVIUM.get());
                        output.accept(CHRONOVIUM_INGOT.get());
                        output.accept(ARC_REACTOR_ITEM.get());
                        output.accept(CHRONOVIUM_BLOCK_ITEM.get());
                        output.accept(CHRONOVIUM_ORE_ITEM.get());
                        output.accept(DEEPSLATE_CHRONOVIUM_ORE_ITEM.get());
                        output.accept(TIME_DOOR_ITEM.get());
                        output.accept(COMPUTER_ITEM.get());
                        output.accept(TERMINAL_ITEM.get());
                        output.accept(CONSOLE_ITEM.get());
                        output.accept(TVA_MANUAL.get());
                        output.accept(TIME_STICK.get());
                        output.accept(RESET_CHARGE_ITEM.get());
                        output.accept(TEMPORAL_LOOM_ITEM.get());
                        output.accept(MINUTEMAN_HELMET.get());
                        output.accept(HORNED_CROWN.get());
                        output.accept(MINUTEMAN_CHESTPLATE.get());
                        output.accept(MINUTEMAN_LEGGINGS.get());
                        output.accept(MINUTEMAN_BOOTS.get());
                        output.accept(MOBIUS_JACKET.get());
                        output.accept(MOBIUS_TROUSERS.get());
                        output.accept(MOBIUS_SHOES.get());
                        output.accept(VARIANT_JACKET.get());
                    })
                    .build());
}