package dev.anya.iim.recipe;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.NoSuchElementException;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.alchemy.PotionBrewing;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potion;
import net.neoforged.neoforge.common.brewing.BrewingRecipe;

/** Lazy enumeration of registered mixes, never the item registry's Cartesian product. */
public final class BrewingCatalog {
    private BrewingCatalog() {}

    /** A null element means an overridden or inactive mix; it still consumes one build-budget step. */
    public static Iterator<DisplayRecipe> iterator(MinecraftServer server) {
        return new Cursor(server);
    }

    /** Explicit indices guarantee one candidate per next(), including empty/unsupported sources. */
    private static final class Cursor implements Iterator<DisplayRecipe> {
        final PotionBrewing brewing;
        final List<ItemStack> containers = new ArrayList<>();
        final List<Holder.Reference<Potion>> potions;
        int family, source, inputIndex, reagentIndex;
        ItemStack[] inputs, reagents;

        Cursor(MinecraftServer server) {
            brewing = server.potionBrewing();
            outer: for (var ingredient : brewing.containers) for (ItemStack stack : ingredient.getItems()) {
                if (containers.size() >= 128) break outer;
                containers.add(stack.copyWithCount(1));
            }
            potions = server.registryAccess().registryOrThrow(Registries.POTION).holders().limit(1024).toList();
        }

        @Override public boolean hasNext() { return family < 3; }
        @Override public DisplayRecipe next() {
            if (!hasNext()) throw new NoSuchElementException();
            if (family == 0) return general();
            if (family == 1) return potion();
            return container();
        }

        DisplayRecipe general() {
            if (source >= Math.min(16_384, brewing.getRecipes().size())) { nextFamily(); return null; }
            var recipe = brewing.getRecipes().get(source);
            if (recipe.getClass() != BrewingRecipe.class) {
                DisplayRecipe unsupported = new DisplayRecipe(id("unsupported", source, 0, 0), "minecraft:brewing",
                    List.of(), ItemStack.EMPTY, 0, 0, false,
                    "Read-only: custom IBrewingRecipe " + recipe.getClass().getName() + " has no enumerable input contract. Provider required.");
                nextSource(); return unsupported;
            }
            BrewingRecipe simple = (BrewingRecipe) recipe;
            if (inputs == null) { inputs = simple.getInput().getItems(); reagents = simple.getIngredient().getItems(); }
            if (inputs.length == 0 || reagents.length == 0) { nextSource(); return null; }
            DisplayRecipe result = describe(brewing, inputs[inputIndex], reagents[reagentIndex], id("registered", source, inputIndex, reagentIndex),
                "Registered NeoForge brewing mix; active output checked at runtime. Enumeration uses up to 128 examples per ingredient; custom predicates may have additional inputs. Manual transfer.");
            advance(Math.min(inputs.length, 128), Math.min(reagents.length, 128));
            return result;
        }

        DisplayRecipe potion() {
            if (source >= Math.min(16_384, brewing.potionMixes.size())) { nextFamily(); return null; }
            var mix = brewing.potionMixes.get(source);
            if (reagents == null) reagents = mix.ingredient().getItems();
            if (containers.isEmpty() || reagents.length == 0) { nextSource(); return null; }
            ItemStack input = containers.get(inputIndex).copyWithCount(1);
            input.set(DataComponents.POTION_CONTENTS, new PotionContents(mix.from()));
            DisplayRecipe result = describe(brewing, input, reagents[reagentIndex], id("potion", source, inputIndex, reagentIndex),
                "Runtime potion mix. Bottle components and actual active output preserved. Manual transfer.");
            advance(containers.size(), Math.min(reagents.length, 128));
            return result;
        }

        DisplayRecipe container() {
            if (source >= Math.min(16_384, brewing.containerMixes.size())) { nextFamily(); return null; }
            var mix = brewing.containerMixes.get(source);
            if (reagents == null) reagents = mix.ingredient().getItems();
            if (potions.isEmpty() || reagents.length == 0) { nextSource(); return null; }
            ItemStack input = new ItemStack(mix.from());
            input.set(DataComponents.POTION_CONTENTS, new PotionContents(potions.get(inputIndex)));
            DisplayRecipe result = describe(brewing, input, reagents[reagentIndex], id("container", source, inputIndex, reagentIndex),
                "Runtime brewing-container conversion for this potion. Manual transfer.");
            advance(potions.size(), Math.min(reagents.length, 128));
            return result;
        }

        void advance(int inputCount, int reagentCount) {
            if (++reagentIndex >= reagentCount) { reagentIndex = 0; inputIndex++; }
            if (inputIndex >= inputCount) nextSource();
        }
        void nextSource() { source++; inputIndex = reagentIndex = 0; inputs = reagents = null; }
        void nextFamily() { family++; source = inputIndex = reagentIndex = 0; inputs = reagents = null; }
    }

    private static DisplayRecipe describe(PotionBrewing brewing, ItemStack bottle, ItemStack reagent,
                                          ResourceLocation id, String note) {
        ItemStack input = bottle.copyWithCount(1), ingredient = reagent.copyWithCount(1);
        if (!brewing.isInput(input) || !brewing.hasMix(input, ingredient)) return null;
        // Vanilla's mix method takes reagent first; hasMix takes bottle first.
        ItemStack output = brewing.mix(ingredient.copy(), input.copy());
        if (output.isEmpty()) return null;
        return new DisplayRecipe(id, "minecraft:brewing", List.of(
            new DisplayIngredient(List.of(input), "Bottle slot"),
            new DisplayIngredient(List.of(ingredient), "Top reagent slot")), output, 0, 0, false, note);
    }

    private static ResourceLocation id(String family, int source, int input, int reagent) {
        return ResourceLocation.fromNamespaceAndPath("iim", "brewing/" + family + "/" + source + "/" + input + "/" + reagent);
    }
}
