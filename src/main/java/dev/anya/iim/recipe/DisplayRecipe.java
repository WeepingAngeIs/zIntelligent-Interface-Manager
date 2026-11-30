package dev.anya.iim.recipe;

import java.util.List;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/** An immutable list structure with owned stack snapshots, never real inventory stacks. */
public record DisplayRecipe(ResourceLocation id, String category, List<DisplayIngredient> inputs,
                            ItemStack output, int width, int height, boolean transferable, String note) {
    public static final int MAX_INPUTS = 64;

    public DisplayRecipe {
        if (id == null || category == null) throw new IllegalArgumentException("Recipe identity is required");
        if (inputs.size() > MAX_INPUTS) throw new IllegalArgumentException("Too many display inputs");
        if (width < 0 || width > 8 || height < 0 || height > 8) throw new IllegalArgumentException("Invalid display dimensions");
        inputs = List.copyOf(inputs);
        output = output.copy();
        note = note == null ? "" : note.substring(0, Math.min(note.length(), 1024));
    }
}
