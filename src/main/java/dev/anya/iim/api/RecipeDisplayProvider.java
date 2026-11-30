package dev.anya.iim.api;

import dev.anya.iim.recipe.DisplayRecipe;
import java.util.Optional;
import net.minecraft.core.HolderLookup;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.crafting.RecipeHolder;

/**
 * Register during common setup. Inspect a loaded runtime recipe and return an honest display.
 * Return empty for recipes you do not understand. This API cannot grant transfer privileges.
 * Implementations must finish promptly, avoid IO and never mutate the recipe or inventories.
 */
public interface RecipeDisplayProvider {
    ResourceLocation id();
    Optional<DisplayRecipe> describe(RecipeHolder<?> recipe, HolderLookup.Provider registries);
}
