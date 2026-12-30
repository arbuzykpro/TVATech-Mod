package com.tvatech.item;

import com.tvatech.TVATech;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.equipment.ArmorMaterial;
import net.minecraft.world.item.equipment.ArmorType;
import net.minecraft.world.item.equipment.EquipmentAssets;

import java.util.Map;

/** What people wear at the Authority: real armour for Minutemen, good looks for everyone else. */
public final class TvaOutfits {

    private TvaOutfits() {}

    private static final TagKey<Item> REPAIRS = TagKey.create(Registries.ITEM, id("repairs_outfits"));

    private static final ArmorMaterial MINUTEMAN = material("minuteman", 22, 2, 5, 6, 2, 14, 1.0F);
    private static final ArmorMaterial HORNED = material("horned", 60, 3, 6, 8, 4, 25, 2.0F);
    private static final ArmorMaterial MOBIUS = material("mobius", 10, 1, 2, 3, 1, 15, 0.0F);
    private static final ArmorMaterial VARIANT = material("variant", 12, 1, 2, 4, 1, 15, 0.0F);

    private static Identifier id(String name) {
        return Identifier.fromNamespaceAndPath(TVATech.MODID, name);
    }

    private static ArmorMaterial material(String name, int durability, int boots, int legs, int chest, int helmet,
                                          int enchanting, float toughness) {
        return new ArmorMaterial(durability,
                Map.of(ArmorType.BOOTS, boots, ArmorType.LEGGINGS, legs, ArmorType.CHESTPLATE, chest,
                        ArmorType.HELMET, helmet, ArmorType.BODY, chest),
                enchanting, SoundEvents.ARMOR_EQUIP_LEATHER, toughness, 0.0F, REPAIRS,
                ResourceKey.create(EquipmentAssets.ROOT_ID, id(name)));
    }

    private static Item piece(Item.Properties properties, ArmorMaterial material, ArmorType type) {
        return new Item(properties.humanoidArmor(material, type).rarity(Rarity.UNCOMMON));
    }

    public static Item minutemanHelmet(Item.Properties properties) {
        return piece(properties, MINUTEMAN, ArmorType.HELMET);
    }

    public static Item hornedCrown(Item.Properties properties) {
        return piece(properties, HORNED, ArmorType.HELMET);
    }

    public static Item minutemanChestplate(Item.Properties properties) {
        return piece(properties, MINUTEMAN, ArmorType.CHESTPLATE);
    }

    public static Item minutemanLeggings(Item.Properties properties) {
        return piece(properties, MINUTEMAN, ArmorType.LEGGINGS);
    }

    public static Item minutemanBoots(Item.Properties properties) {
        return piece(properties, MINUTEMAN, ArmorType.BOOTS);
    }

    public static Item mobiusJacket(Item.Properties properties) {
        return piece(properties, MOBIUS, ArmorType.CHESTPLATE);
    }

    public static Item mobiusTrousers(Item.Properties properties) {
        return piece(properties, MOBIUS, ArmorType.LEGGINGS);
    }

    public static Item mobiusShoes(Item.Properties properties) {
        return piece(properties, MOBIUS, ArmorType.BOOTS);
    }

    public static Item variantJacket(Item.Properties properties) {
        return piece(properties, VARIANT, ArmorType.CHESTPLATE);
    }
}
