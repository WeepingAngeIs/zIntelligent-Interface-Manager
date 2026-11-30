package dev.anya.iim.api;

import dev.anya.iim.recipe.DisplayRecipe;
import java.util.Iterator;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;

/** An incremental, read-only adapter for mechanics outside RecipeManager. */
public interface SupplementalRecipeProvider {
    ResourceLocation id();
    /** No inventory changes, IO, full-registry Cartesian scans or expensive eager generation. */
    Iterator<DisplayRecipe> open(MinecraftServer server);
}
