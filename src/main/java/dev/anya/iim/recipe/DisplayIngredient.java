package dev.anya.iim.recipe;

import java.util.List;
import net.minecraft.world.item.ItemStack;

/** Display examples only. Never used as server-side ingredient authority. */
public record DisplayIngredient(List<ItemStack> alternatives, String note) {
    public static final int MAX_ALTERNATIVES = 128;

    public DisplayIngredient {
        alternatives = alternatives.stream().limit(MAX_ALTERNATIVES).map(ItemStack::copy).toList();
        note = note == null ? "" : note.substring(0, Math.min(note.length(), 512));
    }
}
