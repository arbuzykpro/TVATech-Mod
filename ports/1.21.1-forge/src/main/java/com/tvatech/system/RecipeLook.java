package com.tvatech.system;

import com.tvatech.TVATech;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.item.crafting.SmithingRecipe;
import net.minecraft.world.item.crafting.SmithingTransformRecipe;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/** Reads the server's recipes in one plain shape, whatever this Minecraft version calls things. */
final class RecipeLook {

    private RecipeLook() {}

    enum Place { TABLE, FURNACE, SMITHING, STONECUTTER }

    /**
     * @param slots what fits each slot; an empty list is an empty slot
     * @param width slots per row, or 0 when the order does not matter
     */
    record Found(ItemStack result, Place place, List<List<ItemStack>> slots, int width, String mod, String name) {}

    static Set<Item> craftable(ServerLevel level) {
        Set<Item> out = new HashSet<>();
        for (RecipeHolder<?> holder : level.getRecipeManager().getRecipes()) {
            if (place(holder.value()) != null) {
                out.add(result(level, holder).getItem());
            }
        }
        return out;
    }

    static List<Found> of(ServerLevel level, Item item) {
        List<Found> out = new ArrayList<>();
        for (RecipeHolder<?> holder : level.getRecipeManager().getRecipes()) {
            Place place = place(holder.value());
            ItemStack result = place == null ? ItemStack.EMPTY : result(level, holder);
            if (result.isEmpty() || !result.is(item)) {
                continue;
            }
            List<List<ItemStack>> slots = slots(holder.value());
            if (slots.stream().anyMatch(s -> !s.isEmpty())) {
                out.add(new Found(result, place, slots, holder.value() instanceof ShapedRecipe s ? s.getWidth() : 0,
                        holder.id().getNamespace(), holder.id().getPath()));
            }
        }
        return out;
    }

    private static Place place(Recipe<?> recipe) {
        RecipeType<?> type = recipe.getType();
        if (recipe.isSpecial()) {
            return null;
        }
        return type == RecipeType.CRAFTING ? Place.TABLE
                : type == RecipeType.SMELTING ? Place.FURNACE
                : type == RecipeType.STONECUTTING ? Place.STONECUTTER
                // Armor trims pretend to make an iron chestplate.
                : recipe instanceof SmithingTransformRecipe ? Place.SMITHING : null;
    }

    private static ItemStack result(ServerLevel level, RecipeHolder<?> holder) {
        try {
            return holder.value().getResultItem(level.registryAccess());
        } catch (RuntimeException e) {
            TVATech.LOG.debug("TVA: recipe {} will not say what it makes", holder.id(), e);
            return ItemStack.EMPTY;
        }
    }

    private static List<List<ItemStack>> slots(Recipe<?> recipe) {
        List<List<ItemStack>> out = new ArrayList<>();
        if (recipe instanceof SmithingRecipe smithing) {
            out.add(fitting(smithing::isTemplateIngredient));
            out.add(fitting(smithing::isBaseIngredient));
            out.add(fitting(smithing::isAdditionIngredient));
        } else {
            for (Ingredient ingredient : recipe.getIngredients()) {
                out.add(List.of(ingredient.getItems()));
            }
        }
        return out;
    }

    /** Smithing recipes keep their ingredients to themselves, but will say what they accept. */
    private static List<ItemStack> fitting(Predicate<ItemStack> slot) {
        List<ItemStack> out = new ArrayList<>();
        for (Item item : BuiltInRegistries.ITEM) {
            ItemStack stack = new ItemStack(item);
            if (slot.test(stack)) {
                out.add(stack);
            }
        }
        return out;
    }
}
