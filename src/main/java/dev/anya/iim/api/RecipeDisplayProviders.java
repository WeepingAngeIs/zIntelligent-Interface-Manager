package dev.anya.iim.api;

import dev.anya.iim.recipe.DisplayRecipe;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import net.minecraft.core.HolderLookup;
import net.minecraft.world.item.crafting.RecipeHolder;

public final class RecipeDisplayProviders {
    private static final List<RecipeDisplayProvider> PROVIDERS = new CopyOnWriteArrayList<>();
    private static final List<SupplementalRecipeProvider> SUPPLEMENTAL = new CopyOnWriteArrayList<>();
    private RecipeDisplayProviders() {}

    public static synchronized void register(RecipeDisplayProvider provider) {
        if (PROVIDERS.stream().anyMatch(p -> p.id().equals(provider.id())))
            throw new IllegalArgumentException("Duplicate IIM recipe display provider: " + provider.id());
        if (PROVIDERS.size() >= 64) throw new IllegalStateException("IIM provider limit reached");
        PROVIDERS.add(provider);
    }

    public static Optional<DisplayRecipe> describe(RecipeHolder<?> recipe, HolderLookup.Provider registries) {
        for (var provider : PROVIDERS) {
            Optional<DisplayRecipe> view = provider.describe(recipe, registries);
            if (view.isPresent()) {
                DisplayRecipe value = view.get();
                // A third-party display adapter never grants permission to move inventory items.
                return Optional.of(new DisplayRecipe(value.id(), value.category(), value.inputs(), value.output(),
                    value.width(), value.height(), false, value.note()));
            }
        }
        return Optional.empty();
    }

    public static synchronized void registerSupplemental(SupplementalRecipeProvider provider) {
        if (SUPPLEMENTAL.stream().anyMatch(p -> p.id().equals(provider.id())))
            throw new IllegalArgumentException("Duplicate IIM supplemental provider: " + provider.id());
        if (SUPPLEMENTAL.size() >= 32) throw new IllegalStateException("IIM supplemental provider limit reached");
        SUPPLEMENTAL.add(provider);
    }

    public static List<SupplementalRecipeProvider> supplemental() { return List.copyOf(SUPPLEMENTAL); }
}
