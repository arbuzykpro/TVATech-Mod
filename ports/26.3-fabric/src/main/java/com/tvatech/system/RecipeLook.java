package com.tvatech.system;

import com.tvatech.TVATech;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.context.ContextMap;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SmithingTransformRecipe;
import net.minecraft.world.item.crafting.display.FurnaceRecipeDisplay;
import net.minecraft.world.item.crafting.display.RecipeDisplay;
import net.minecraft.world.item.crafting.display.ShapedCraftingRecipeDisplay;
import net.minecraft.world.item.crafting.display.ShapelessCraftingRecipeDisplay;
import net.minecraft.world.item.crafting.display.SlotDisplay;
import net.minecraft.world.item.crafting.display.SlotDisplayContext;
import net.minecraft.world.item.crafting.display.SmithingRecipeDisplay;
import net.minecraft.world.item.crafting.display.StonecutterRecipeDisplay;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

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
        ContextMap context = SlotDisplayContext.fromLevel(level);
        Set<Item> out = new HashSet<>();
        for (RecipeHolder<?> holder : level.getServer().getRecipeManager().getRecipes()) {
            if (place(holder.value()) != null) {
                out.add(result(context, holder).getItem());
            }
        }
        return out;
    }

    static List<Found> of(ServerLevel level, Item item) {
        ContextMap context = SlotDisplayContext.fromLevel(level);
        List<Found> out = new ArrayList<>();
        for (RecipeHolder<?> holder : level.getServer().getRecipeManager().getRecipes()) {
            Place place = place(holder.value());
            ItemStack result = place == null ? ItemStack.EMPTY : result(context, holder);
            if (result.isEmpty() || !result.is(item)) {
                continue;
            }
            RecipeDisplay display = holder.value().display().get(0);
            List<List<ItemStack>> slots = new ArrayList<>();
            for (SlotDisplay slot : slots(display)) {
                slots.add(slot.resolveForStacks(context));
            }
            if (slots.stream().anyMatch(s -> !s.isEmpty())) {
                out.add(new Found(result, place, slots, display instanceof ShapedCraftingRecipeDisplay s ? s.width() : 0,
                        holder.id().identifier().getNamespace(), holder.id().identifier().getPath()));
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
                // Armor trims show some piece of armor as their result.
                : recipe instanceof SmithingTransformRecipe ? Place.SMITHING : null;
    }

    private static ItemStack result(ContextMap context, RecipeHolder<?> holder) {
        try {
            List<RecipeDisplay> displays = holder.value().display();
            return displays.isEmpty() ? ItemStack.EMPTY : displays.get(0).result().resolveForFirstStack(context);
        } catch (RuntimeException e) {
            TVATech.LOG.debug("TVA: recipe {} will not say what it makes", holder.id(), e);
            return ItemStack.EMPTY;
        }
    }

    private static List<SlotDisplay> slots(RecipeDisplay display) {
        return switch (display) {
            case ShapedCraftingRecipeDisplay shaped -> shaped.ingredients();
            case ShapelessCraftingRecipeDisplay shapeless -> shapeless.ingredients();
            case FurnaceRecipeDisplay furnace -> List.of(furnace.ingredient());
            case StonecutterRecipeDisplay stonecutter -> List.of(stonecutter.input());
            case SmithingRecipeDisplay smithing -> List.of(smithing.template(), smithing.base(), smithing.addition());
            default -> List.of();
        };
    }
}
