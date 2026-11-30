package dev.anya.iim.recipe;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;
import dev.anya.iim.api.RecipeDisplayProviders;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.RegistryOps;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.*;

/** Converts the actual loaded recipes; no bundled recipe lists and no guesses about custom logic. */
public final class RecipeCatalog {
    private RecipeCatalog() {}

    /** Call incrementally: one recipe per invocation, on the owning game thread. */
    public static Optional<DisplayRecipe> describe(RecipeHolder<?> holder, HolderLookup.Provider registries) {
        Recipe<?> recipe = holder.value();
        String category = "iim:unsupported";
        try {
            category = BuiltInRegistries.RECIPE_TYPE.getKey(recipe.getType()).toString();
            Optional<DisplayRecipe> custom = RecipeDisplayProviders.describe(holder, registries);
            if (custom.isPresent()) return custom;

            List<Ingredient> ingredients = new ArrayList<>(recipe.getIngredients());
            boolean standardCrafting = recipe.getClass() == ShapedRecipe.class || recipe.getClass() == ShapelessRecipe.class;
            boolean standardCooking = recipe.getClass() == SmeltingRecipe.class || recipe.getClass() == BlastingRecipe.class
                || recipe.getClass() == SmokingRecipe.class || recipe.getClass() == CampfireCookingRecipe.class;
            boolean stonecutting = recipe.getClass() == StonecutterRecipe.class;
            boolean smithing = recipe.getClass() == SmithingTransformRecipe.class || recipe.getClass() == SmithingTrimRecipe.class;
            boolean cobblemonBrewing = category.equals("cobblemon:brewing_stand")
                && recipe.getClass().getName().equals("com.cobblemon.mod.common.item.crafting.brewingstand.BrewingStandRecipe");
            boolean supported = standardCrafting || standardCooking || stonecutting || smithing || cobblemonBrewing;
            String note = "";
            int width = 0, height = 0;
            if (recipe instanceof ShapedRecipe shaped) {
                width = shaped.getWidth();
                height = shaped.getHeight();
            } else if (standardCrafting) {
                width = Math.min(3, ingredients.size());
                height = (ingredients.size() + 2) / 3;
                note = "Shapeless: ingredient order does not matter.";
            }
            if (smithing) {
                // Native smithing does not expose a general getIngredients list. Its own registered
                // codec exposes the exact template/base/addition without reflecting private fields.
                var ops = RegistryOps.create(JsonOps.INSTANCE, registries);
                JsonElement encoded = Recipe.CODEC.encodeStart(ops, recipe).result().orElseThrow();
                JsonObject json = encoded.getAsJsonObject();
                ingredients.clear();
                for (String key : List.of("template", "base", "addition"))
                    ingredients.add(Ingredient.CODEC.parse(ops, json.get(key)).result().orElseThrow());
                note = "Template, base, addition. Output components depend on the actual base item; manual transfer.";
            }
            if (cobblemonBrewing) {
                // Version adapter verified against Cobblemon 1.8.4. Read the loaded recipe's
                // registered codec, so datapack overrides and component-sensitive ingredients survive.
                var ops = RegistryOps.create(JsonOps.INSTANCE, registries);
                JsonObject json = Recipe.CODEC.encodeStart(ops, recipe).result().orElseThrow().getAsJsonObject();
                ingredients.clear();
                for (String key : List.of("bottle", "input"))
                    ingredients.add(Ingredient.CODEC.parse(ops, json.get(key)).result().orElseThrow());
                note = "Cobblemon brewing stand: bottle input, then top reagent. Read from the loaded server recipe; manual transfer.";
            }

            ItemStack output = recipe.getResultItem(registries).copy();
            if (!supported || recipe.isSpecial()) {
                note = "Read-only example: special, dynamic or unsupported recipe logic; ingredients/output may depend on context. Provider required for full coverage.";
            }
            if (output.isEmpty()) note = append(note, "No fixed output is published by this recipe.");
            if (ingredients.size() > DisplayRecipe.MAX_INPUTS || width > 8 || height > 8) {
                return Optional.of(new DisplayRecipe(holder.id(), category, List.of(), output, 0, 0, false,
                    "Read-only: recipe exceeds the bounded display size; use its workstation."));
            }
            boolean simple = ingredients.stream().allMatch(i -> i.isEmpty() || i.isSimple());
            if (!simple) note = append(note, "Custom ingredient predicates: shown stacks are examples, not an exhaustive rule.");
            if (ingredients.stream().anyMatch(i -> !i.isEmpty() && i.hasNoItems()))
                note = append(note, "An ingredient has no matching items in the current registry/tags.");
            List<DisplayIngredient> inputs = ingredients.stream().map(RecipeCatalog::ingredient).toList();
            if (inputs.stream().anyMatch(i -> i.note().contains("truncated")))
                note = append(note, "Large ingredient alternatives are truncated for display; server rules are unchanged.");
            boolean transferable = standardCrafting && simple && !recipe.isSpecial() && width <= 3 && height <= 3;
            return Optional.of(new DisplayRecipe(holder.id(), category, inputs, output, width, height, transferable, note));
        } catch (RuntimeException ex) {
            return Optional.of(new DisplayRecipe(holder.id(), category, List.of(), ItemStack.EMPTY, 0, 0, false,
                "Read-only: this recipe could not be described safely (" + ex.getClass().getSimpleName() + "). A provider is needed."));
        }
    }

    public static List<DisplayRecipe> fromRecipes(RecipeManager manager, HolderLookup.Provider registries) {
        return manager.getRecipes().stream().map(r -> describe(r, registries)).flatMap(Optional::stream).toList();
    }

    public static DisplayIngredient ingredient(Ingredient ingredient) {
        if (ingredient.isEmpty()) return new DisplayIngredient(List.of(), "Empty slot");
        ItemStack[] examples = ingredient.getItems();
        String note = "";
        if (ingredient.isCustom()) {
            note = ingredient.isSimple() ? "Custom ingredient alternatives" : "Custom predicate; display examples only";
        } else {
            note = Arrays.stream(ingredient.getValues())
                .filter(v -> v instanceof Ingredient.TagValue)
                .map(v -> "#" + ((Ingredient.TagValue) v).tag().location())
                .collect(Collectors.joining(", "));
        }
        if (examples.length > DisplayIngredient.MAX_ALTERNATIVES)
            note = append(note, "Alternatives truncated: " + DisplayIngredient.MAX_ALTERNATIVES + " of " + examples.length);
        return new DisplayIngredient(Arrays.stream(examples).limit(DisplayIngredient.MAX_ALTERNATIVES).toList(), note);
    }

    private static String append(String a, String b) { return a.isEmpty() ? b : a + " " + b; }
}
