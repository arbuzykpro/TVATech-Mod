package com.tvatech.item;

import com.tvatech.ModContent;
import com.tvatech.TVATech;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ArmorMaterial;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.crafting.Ingredient;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.List;
import java.util.Map;

/** What people wear at the Authority: real armour for Minutemen, good looks for everyone else. */
public final class TvaOutfits {

    private TvaOutfits() {}

    public static final DeferredRegister<ArmorMaterial> MATERIALS =
            DeferredRegister.create(Registries.ARMOR_MATERIAL, TVATech.MODID);

    private static final Holder<ArmorMaterial> MINUTEMAN = material("minuteman", 2, 5, 6, 2, 14, 1.0F);
    private static final Holder<ArmorMaterial> HORNED = material("horned", 3, 6, 8, 4, 25, 2.0F);
    private static final Holder<ArmorMaterial> MOBIUS = material("mobius", 1, 2, 3, 1, 15, 0.0F);
    private static final Holder<ArmorMaterial> VARIANT = material("variant", 1, 2, 4, 1, 15, 0.0F);

    private static Holder<ArmorMaterial> material(String name, int boots, int legs, int chest, int helmet,
                                                  int enchanting, float toughness) {
        return MATERIALS.register(name, () -> new ArmorMaterial(
                Map.of(ArmorItem.Type.BOOTS, boots, ArmorItem.Type.LEGGINGS, legs,
                        ArmorItem.Type.CHESTPLATE, chest, ArmorItem.Type.HELMET, helmet, ArmorItem.Type.BODY, chest),
                enchanting, SoundEvents.ARMOR_EQUIP_LEATHER,
                () -> Ingredient.of(ModContent.CHRONOVIUM_INGOT.get()),
                List.of(new ArmorMaterial.Layer(ResourceLocation.fromNamespaceAndPath(TVATech.MODID, name))),
                toughness, 0.0F));
    }

    private static Item piece(Holder<ArmorMaterial> material, ArmorItem.Type type, int durability) {
        return new ArmorItem(material, type, new Item.Properties()
                .durability(type.getDurability(durability)).rarity(Rarity.UNCOMMON));
    }

    public static Item minutemanHelmet() {
        return piece(MINUTEMAN, ArmorItem.Type.HELMET, 22);
    }

    public static Item hornedCrown() {
        return piece(HORNED, ArmorItem.Type.HELMET, 60);
    }

    public static Item minutemanChestplate() {
        return piece(MINUTEMAN, ArmorItem.Type.CHESTPLATE, 22);
    }

    public static Item minutemanLeggings() {
        return piece(MINUTEMAN, ArmorItem.Type.LEGGINGS, 22);
    }

    public static Item minutemanBoots() {
        return piece(MINUTEMAN, ArmorItem.Type.BOOTS, 22);
    }

    public static Item mobiusJacket() {
        return piece(MOBIUS, ArmorItem.Type.CHESTPLATE, 10);
    }

    public static Item mobiusTrousers() {
        return piece(MOBIUS, ArmorItem.Type.LEGGINGS, 10);
    }

    public static Item mobiusShoes() {
        return piece(MOBIUS, ArmorItem.Type.BOOTS, 10);
    }

    public static Item variantJacket() {
        return piece(VARIANT, ArmorItem.Type.CHESTPLATE, 12);
    }
}
