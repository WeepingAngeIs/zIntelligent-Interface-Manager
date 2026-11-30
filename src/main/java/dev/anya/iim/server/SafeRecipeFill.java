package dev.anya.iim.server;

import dev.anya.iim.network.IimNetwork;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.network.protocol.game.ServerboundPlaceRecipePacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.item.crafting.ShapelessRecipe;

/** Validates an ordinary recipe-book placement. The native handler performs every inventory mutation. */
public final class SafeRecipeFill {
    private static final Map<UUID, Long> LAST_FILL = new HashMap<>();
    private SafeRecipeFill() {}

    public static IimNetwork.FillResult fill(ServerPlayer player, IimNetwork.FillRequest request) {
        long tick = player.serverLevel().getGameTime();
        Long previous = LAST_FILL.put(player.getUUID(), tick);
        if (previous != null && tick - previous < 8) return fail("Please wait a moment before filling again.");
        if (player.isSpectator() || !player.isAlive()) return fail("You cannot fill recipes in your current state.");
        if (!ServerCatalog.isReady(player.server)) return fail("Recipe data is refreshing; try again when it is ready.");
        if (request.generation() != ServerCatalog.generation(player.server)) return fail("The recipe catalog changed. Refresh it before filling.");

        AbstractContainerMenu menu = player.containerMenu;
        boolean table = menu.getClass() == CraftingMenu.class;
        boolean inventory = menu.getClass() == InventoryMenu.class && menu == player.inventoryMenu;
        if (!table && !inventory) return fail("Open the vanilla crafting table or player crafting grid. Other workstations are read-only.");
        if (menu.containerId != request.containerId() || !menu.stillValid(player)) return fail("That crafting menu is no longer open or valid.");
        if (!menu.getCarried().isEmpty()) return fail("Put down the item on your cursor before filling.");
        if (!menu.getSlot(0).getItem().isEmpty()) return fail("Take or clear the existing crafting result before filling.");
        int side = table ? 3 : 2;
        for (int slot = 1; slot <= side * side; slot++)
            if (!menu.getSlot(slot).getItem().isEmpty()) return fail("Empty the crafting grid before filling. No items were moved.");

        RecipeHolder<?> holder = player.server.getRecipeManager().byKey(request.recipeId()).orElse(null);
        if (holder == null) return fail("This recipe no longer exists on the server. Refresh the viewer.");
        if (holder.value().getClass() != ShapedRecipe.class && holder.value().getClass() != ShapelessRecipe.class)
            return fail("This recipe requires manual transfer; its inventory behavior is not supported.");
        CraftingRecipe recipe = (CraftingRecipe) holder.value();
        if (!recipe.canCraftInDimensions(side, side)) return fail("This recipe needs a larger crafting grid.");
        if (recipe.isSpecial() || recipe.isIncomplete()) return fail("This recipe cannot be filled automatically.");
        if (!player.getRecipeBook().contains(holder)) return fail("Unlock this recipe in your recipe book before filling it.");
        List<Ingredient> requirements = recipe.getIngredients().stream().filter(i -> !i.isEmpty()).toList();
        if (requirements.isEmpty() || requirements.size() > 9 || requirements.stream().anyMatch(i -> !i.isSimple()))
            return fail("This recipe uses custom ingredient rules. Place those ingredients manually.");

        // Only unmodified component stacks enter the native stacked-contents placement path.
        // Named, damaged, enchanted, container-bearing and otherwise changed stacks are preserved.
        int[] counts = new int[36];
        boolean[][] accepts = new boolean[requirements.size()][36];
        for (int slot = 0; slot < 36; slot++) {
            ItemStack stack = player.getInventory().getItem(slot);
            if (stack.isEmpty()) continue;
            if (!ItemStack.isSameItemSameComponents(stack, stack.getItem().getDefaultInstance())) {
                // Native recipe-book selection is item-based. Even with sufficient plain stacks,
                // it may choose an earlier modified stack, so refuse rather than risk stripping data.
                if (requirements.stream().anyMatch(i -> i.test(stack)))
                    return fail("An accepted ingredient has modified components. Place this recipe manually to preserve those items.");
                continue;
            }
            counts[slot] = stack.getCount();
            for (int i = 0; i < requirements.size(); i++) accepts[i][slot] = requirements.get(i).test(stack);
        }
        IngredientAssignment.Result plan = IngredientAssignment.assign(accepts, counts);
        if (!plan.complete()) {
            List<String> missing = plan.missingRequirements().stream().map(i -> describe(requirements.get(i))).toList();
            return new IimNetwork.FillResult(false,
                "Missing ordinary ingredients. Modified item components are preserved; place those items manually.", missing);
        }

        // No give command, synthetic inventory stacks, result extraction, shift crafting or custom
        // slot writes. Recipe-book checks and all actual moves stay inside Minecraft's own handler.
        player.connection.handlePlaceRecipe(new ServerboundPlaceRecipePacket(menu.containerId, holder, false));
        List<ItemStack> grid = new ArrayList<>(side * side);
        for (int slot = 1; slot <= side * side; slot++) grid.add(menu.getSlot(slot).getItem());
        boolean filled = recipe.matches(CraftingInput.of(side, side, grid), player.serverLevel());
        menu.broadcastChanges();
        return filled ? new IimNetwork.FillResult(true, "Ingredients placed. Check the normal result before crafting.", List.of())
            : fail("The server's recipe book declined placement. No output was taken; check the grid and inventory.");
    }

    private static String describe(Ingredient ingredient) {
        ItemStack[] items = ingredient.getItems();
        if (items.length == 0) return "Ingredient has no matching items";
        String text = "1 × " + items[0].getHoverName().getString() + (items.length > 1 ? " (or an accepted alternative)" : "");
        return text.substring(0, Math.min(512, text.length()));
    }

    private static IimNetwork.FillResult fail(String message) { return new IimNetwork.FillResult(false, message, List.of()); }
    public static void forget(UUID id) { LAST_FILL.remove(id); }
    public static void clear() { LAST_FILL.clear(); }
}
