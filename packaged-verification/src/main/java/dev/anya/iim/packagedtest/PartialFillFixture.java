package dev.anya.iim.packagedtest;

import com.google.gson.GsonBuilder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.ShapedRecipe;

/** Read-only observations after setup; native mouse clicks create the partial grid. */
final class PartialFillFixture {
    static final ResourceLocation RECIPE = ResourceLocation.parse("minecraft:iron_pickaxe");
    static final String SENTINEL = "IIM component sentinel";
    private final Path output;
    private List<ItemStack> initialInventory, beforeInventory, beforeGrid;
    private int menuId = -1;
    private boolean passed;

    PartialFillFixture(Path output) { this.output = output; }

    void prepare(ServerPlayer player) {
        require(!player.hasPermissions(1), "Partial-grid fixture requires an ordinary non-operator");
        var holder = player.server.getRecipeManager().byKey(RECIPE).orElseThrow();
        require(holder.value().getClass() == ShapedRecipe.class, "The actual iron-pickaxe recipe must be a supported shaped recipe");
        ShapedRecipe recipe = (ShapedRecipe) holder.value();
        require(recipe.getWidth() == 3 && recipe.getHeight() == 3 && recipe.getIngredients().size() == 9,
            "Unexpected effective iron-pickaxe pattern");
        var ingredients = recipe.getIngredients().stream().filter(i -> !i.isEmpty()).toList();
        require(ingredients.size() == 5
            && ingredients.stream().filter(i -> i.test(Items.IRON_INGOT.getDefaultInstance())).count() == 3
            && ingredients.stream().filter(i -> i.test(Items.STICK.getDefaultInstance())).count() == 2,
            "Expected three iron and two sticks in the effective recipe");
        List<ItemStack> completed = List.of(new ItemStack(Items.IRON_INGOT), new ItemStack(Items.IRON_INGOT), new ItemStack(Items.IRON_INGOT),
            ItemStack.EMPTY, new ItemStack(Items.STICK), ItemStack.EMPTY, ItemStack.EMPTY, new ItemStack(Items.STICK), ItemStack.EMPTY);
        require(recipe.matches(CraftingInput.of(3, 3, completed), player.serverLevel()), "The partial pattern's intended completion is not valid");
        require(count(inventory(player), Items.IRON_INGOT) == 16 && count(inventory(player), Items.STICK) == 32
            && count(inventory(player), Items.IRON_PICKAXE) == 0, "The existing controlled inventory cannot isolate partial-grid behavior");
        ItemStack sentinel = player.getInventory().getItem(4);
        require(sentinel.is(Items.DIAMOND) && sentinel.getCount() == 12, "Existing sentinel inventory slot differs");
        sentinel.set(DataComponents.CUSTOM_NAME, Component.literal(SENTINEL)); // Setup only; all later observations are read-only.
        player.awardRecipes(List.of(holder));
        initialInventory = inventory(player);
    }

    void opened(ServerPlayer player) {
        require(menuId == -1 && player.containerMenu.getClass() == CraftingMenu.class, "Use one original native crafting menu");
        menuId = player.containerMenu.containerId;
        require(sameSlots(initialInventory, inventory(player)), "Opening the native menu changed original items/components");
        for (int i = 0; i <= 9; i++) require(player.containerMenu.getSlot(i).getItem().isEmpty(), "Crafting menu must initially be empty");
    }

    void observeBefore(ServerPlayer player) {
        require(beforeInventory == null, "Capture the pre-fill partial state only once");
        requirePartial(player);
        beforeInventory = inventory(player);
        beforeGrid = grid(player);
        require(sameTotals(initialInventory, combined(player)), "Native partial placement changed total items/components");
        write(player);
    }

    void verifyAfter(ServerPlayer player) {
        require(beforeInventory != null && !passed, "Partial-fill verification requires its unrepeated pre-fill observation");
        requirePartial(player);
        require(sameSlots(beforeInventory, inventory(player)) && sameSlots(beforeGrid, grid(player)),
            "The rejected Fill changed an inventory/grid item, count or component");
        require(sameTotals(initialInventory, combined(player)), "The partial-grid attempt lost or duplicated an item/component");
        passed = true;
        write(player);
        System.out.println("IIM_PACKAGED_PARTIAL_GRID_SAFETY_PASS: native Fill refuses an occupied compatible grid; all 41 inventory and nine grid slots/components unchanged; automatic partial-grid completion unsupported");
    }

    private void requirePartial(ServerPlayer player) {
        require(player.containerMenu.getClass() == CraftingMenu.class && player.containerMenu.containerId == menuId
            && player.containerMenu.stillValid(player), "Original valid native crafting context was lost");
        require(!player.hasPermissions(1) && player.getRecipeBook().contains(player.server.getRecipeManager().byKey(RECIPE).orElseThrow()),
            "Ordinary player and unlocked recipe preconditions changed");
        require(player.containerMenu.getCarried().isEmpty() && player.containerMenu.getSlot(0).getItem().isEmpty(),
            "The partial pattern has a carried item or unexpected output");
        ShapedRecipe recipe = (ShapedRecipe) player.server.getRecipeManager().byKey(RECIPE).orElseThrow().value();
        for (int i = 1; i <= 9; i++) {
            ItemStack stack = player.containerMenu.getSlot(i).getItem();
            if (i == 1 || i == 3) require(stack.is(Items.IRON_INGOT) && stack.getCount() == 1
                && recipe.getIngredients().get(i - 1).test(stack)
                && ItemStack.isSameItemSameComponents(stack, Items.IRON_INGOT.getDefaultInstance()),
                "Expected one original ordinary iron ingot in a compatible pickaxe position: " + i);
            else require(stack.isEmpty(), "An unintended ingredient appeared in grid slot " + i);
        }
        require(count(inventory(player), Items.IRON_INGOT) == 14 && count(inventory(player), Items.STICK) == 32
            && count(inventory(player), Items.IRON_PICKAXE) == 0, "Available ingredients changed or an output was granted");
        ItemStack sentinel = player.getInventory().getItem(4);
        require(sentinel.is(Items.DIAMOND) && sentinel.getCount() == 12
            && Component.literal(SENTINEL).equals(sentinel.get(DataComponents.CUSTOM_NAME)), "The actual custom-name component was lost");
    }

    private void write(ServerPlayer player) {
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("passed", passed); r.put("required_scope", "fill-partial");
        r.put("production_commit", System.getProperty("iim.test.productionCommit"));
        r.put("harness_commit", System.getProperty("iim.test.commit"));
        r.put("actions_run", System.getProperty("iim.test.run"));
        r.put("candidate_sha256", System.getProperty("iim.packaged.expectedSha256"));
        r.put("recipe", RECIPE.toString()); r.put("ordinary_non_operator", !player.hasPermissions(1));
        r.put("recipe_unlocked", true); r.put("effective_completed_pattern_verified", true);
        r.put("compatible_partial_slots", List.of(1, 3)); r.put("sufficient_total_ingredients", true);
        r.put("required_iron_ingots", 3); r.put("required_sticks", 2);
        r.put("inventory_iron_ingots", count(inventory(player), Items.IRON_INGOT)); r.put("grid_iron_ingots", 2);
        r.put("inventory_sticks", count(inventory(player), Items.STICK)); r.put("pickaxes", count(inventory(player), Items.IRON_PICKAXE));
        r.put("original_menu_id", menuId); r.put("menu_id", player.containerMenu.containerId);
        r.put("inventory_slots_checked", beforeInventory.size()); r.put("grid_slots_checked", beforeGrid.size());
        r.put("initial_inventory", describe(initialInventory)); r.put("before_inventory", describe(beforeInventory));
        r.put("after_inventory", describe(inventory(player))); r.put("before_grid", describe(beforeGrid)); r.put("after_grid", describe(grid(player)));
        r.put("sentinel_custom_name", SENTINEL); r.put("named_diamonds", 12);
        r.put("all_inventory_and_grid_slots_unchanged", passed); r.put("initial_item_component_totals_conserved", sameTotals(initialInventory, combined(player)));
        r.put("output_and_cursor_empty", true); r.put("no_unintended_ingredient_or_result", true);
        r.put("fixture_inventory_writes_after_prepare", false); r.put("production_fill_method_called_directly_by_probe", false);
        r.put("automatic_partial_grid_completion_supported", false);
        r.put("documented_rule", "Empty the crafting grid before filling. No items were moved.");
        try { Files.createDirectories(output); Files.writeString(output.resolve("partial-fill-server.json"), new GsonBuilder().setPrettyPrinting().create().toJson(r)); }
        catch (Exception e) { throw new IllegalStateException("Cannot save partial-grid observations", e); }
    }

    boolean passed() { return passed; }

    private static List<ItemStack> inventory(ServerPlayer p) {
        List<ItemStack> r = new ArrayList<>();
        for (int i = 0; i < p.getInventory().getContainerSize(); i++) r.add(p.getInventory().getItem(i).copy());
        return r;
    }
    private static List<ItemStack> grid(ServerPlayer p) {
        List<ItemStack> r = new ArrayList<>();
        for (int i = 1; i <= 9; i++) r.add(p.containerMenu.getSlot(i).getItem().copy());
        return r;
    }
    private static List<ItemStack> combined(ServerPlayer p) { List<ItemStack> r = inventory(p); r.addAll(grid(p)); return r; }
    private static long count(List<ItemStack> stacks, net.minecraft.world.item.Item item) {
        return stacks.stream().filter(s -> s.is(item)).mapToLong(ItemStack::getCount).sum();
    }
    private static boolean sameSlots(List<ItemStack> a, List<ItemStack> b) {
        if (a.size() != b.size()) return false;
        for (int i = 0; i < a.size(); i++) if (a.get(i).getCount() != b.get(i).getCount()
            || !ItemStack.isSameItemSameComponents(a.get(i), b.get(i))) return false;
        return true;
    }
    private static boolean sameTotals(List<ItemStack> expected, List<ItemStack> actual) {
        List<ItemStack> left = new ArrayList<>(actual.stream().map(ItemStack::copy).toList());
        for (ItemStack original : expected) {
            int needed = original.getCount();
            for (ItemStack candidate : left) if (ItemStack.isSameItemSameComponents(original, candidate)) {
                int take = Math.min(needed, candidate.getCount()); needed -= take; candidate.shrink(take);
                if (needed == 0) break;
            }
            if (needed != 0) return false;
        }
        return left.stream().allMatch(ItemStack::isEmpty);
    }
    private static List<Map<String, Object>> describe(List<ItemStack> stacks) {
        List<Map<String, Object>> r = new ArrayList<>();
        for (int i = 0; i < stacks.size(); i++) {
            ItemStack s = stacks.get(i);
            r.add(Map.of("slot", i, "item", BuiltInRegistries.ITEM.getKey(s.getItem()).toString(), "count", s.getCount(), "components", s.getComponentsPatch().toString()));
        }
        return r;
    }
    private static void require(boolean b, String message) { if (!b) throw new IllegalStateException(message); }
}
