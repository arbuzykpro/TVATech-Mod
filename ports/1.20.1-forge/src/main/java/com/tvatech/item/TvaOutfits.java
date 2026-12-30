package com.tvatech.item;

import com.tvatech.ModContent;
import com.tvatech.TVATech;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ArmorMaterial;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.crafting.Ingredient;

import java.util.Map;

/** What people wear at the Authority: real armour for Minutemen, good looks for everyone else. */
public final class TvaOutfits {

    private TvaOutfits() {}

    private static final ArmorMaterial MINUTEMAN = material("minuteman", 2, 5, 6, 2, 14, 1.0F);
    private static final ArmorMaterial HORNED = material("horned", 3, 6, 8, 4, 25, 2.0F);
    private static final ArmorMaterial MOBIUS = material("mobius", 1, 2, 3, 1, 15, 0.0F);
    private static final ArmorMaterial VARIANT = material("variant", 1, 2, 4, 1, 15, 0.0F);

    private static ArmorMaterial material(String name, int boots, int legs, int chest, int helmet,
                                          int enchanting, float toughness) {
        return new Cloth(TVATech.MODID + ":" + name, name.equals("horned") ? 60 : name.equals("minuteman") ? 22 : name.equals("mobius") ? 10 : 12,
                Map.of(ArmorItem.Type.BOOTS, boots, ArmorItem.Type.LEGGINGS, legs,
                        ArmorItem.Type.CHESTPLATE, chest, ArmorItem.Type.HELMET, helmet), enchanting, toughness);
    }

    private static final Map<ArmorItem.Type, Integer> HEALTH = Map.of(ArmorItem.Type.BOOTS, 13,
            ArmorItem.Type.LEGGINGS, 15, ArmorItem.Type.CHESTPLATE, 16, ArmorItem.Type.HELMET, 11);

    /** 1.20.1 still wants an implementation instead of a registry entry. */
    private record Cloth(String name, int durability, Map<ArmorItem.Type, Integer> defense, int enchanting,
                         float toughness) implements ArmorMaterial {

        @Override
        public int getDurabilityForType(ArmorItem.Type type) {
            return HEALTH.get(type) * durability;
        }

        @Override
        public int getDefenseForType(ArmorItem.Type type) {
            return defense.get(type);
        }

        @Override
        public int getEnchantmentValue() {
            return enchanting;
        }

        @Override
        public SoundEvent getEquipSound() {
            return SoundEvents.ARMOR_EQUIP_LEATHER;
        }

        @Override
        public Ingredient getRepairIngredient() {
            return Ingredient.of(ModContent.CHRONOVIUM_INGOT.get());
        }

        @Override
        public String getName() {
            return name;
        }

        @Override
        public float getToughness() {
            return toughness;
        }

        @Override
        public float getKnockbackResistance() {
            return 0.0F;
        }
    }

    private static Item piece(ArmorMaterial material, ArmorItem.Type type) {
        return new ArmorItem(material, type, new Item.Properties().rarity(Rarity.UNCOMMON));
    }

    public static Item minutemanHelmet() {
        return piece(MINUTEMAN, ArmorItem.Type.HELMET);
    }

    public static Item hornedCrown() {
        return piece(HORNED, ArmorItem.Type.HELMET);
    }

    public static Item minutemanChestplate() {
        return piece(MINUTEMAN, ArmorItem.Type.CHESTPLATE);
    }

    public static Item minutemanLeggings() {
        return piece(MINUTEMAN, ArmorItem.Type.LEGGINGS);
    }

    public static Item minutemanBoots() {
        return piece(MINUTEMAN, ArmorItem.Type.BOOTS);
    }

    public static Item mobiusJacket() {
        return piece(MOBIUS, ArmorItem.Type.CHESTPLATE);
    }

    public static Item mobiusTrousers() {
        return piece(MOBIUS, ArmorItem.Type.LEGGINGS);
    }

    public static Item mobiusShoes() {
        return piece(MOBIUS, ArmorItem.Type.BOOTS);
    }

    public static Item variantJacket() {
        return piece(VARIANT, ArmorItem.Type.CHESTPLATE);
    }
}
