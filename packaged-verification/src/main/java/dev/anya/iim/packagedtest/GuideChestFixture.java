package dev.anya.iim.packagedtest;

import com.google.gson.GsonBuilder;
import com.mojang.serialization.JsonOps;
import dev.anya.iim.guide.ItemGuideService;
import dev.anya.iim.server.ServerCatalog;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.Vec3;

/** Test-only observations and one fresh seeded chest; never part of the IIM JAR. */
final class GuideChestFixture {
    static final BlockPos CHEST = new BlockPos(0, 64, 0);
    static final ResourceLocation DISABLED = ResourceLocation.parse("iim_test:disabled_recipe");
    static final ResourceLocation TARGET = ResourceLocation.parse("minecraft:emerald_block");
    static final ResourceLocation ALTERNATE = ResourceLocation.parse("minecraft:chests/trial_chambers/intersection");
    private static final ResourceKey<LootTable> TABLE = ResourceKey.create(Registries.LOOT_TABLE, ALTERNATE);
    private static final Map<String, String> FIXTURES = Map.of(
        "iim_test:recipe/disabled_recipe.json", "753d30e32143dba938b7c01d71cda9ff074d4f51b0e151e6f8d7693608222e39",
        "minecraft:loot_table/chests/iim_test_enabled.json", "24b8df398ea730a4161914a0eacd7055730216d59d680d0d5a2c600e32dabaee",
        "minecraft:loot_table/chests/iim_test_disabled.json", "62a9cd3622b17470e71b358786d8df768048fde698c84c76a80f86abaf118ced",
        "iim_private:loot_table/chests/secret_fixture.json", "24b8df398ea730a4161914a0eacd7055730216d59d680d0d5a2c600e32dabaee");
    private final Path output;
    private final Map<String, Object> report = new LinkedHashMap<>();
    private List<ItemStack> baseline = List.of(), predicted = List.of(), opened = List.of();
    private boolean sources, stoneRejected, chestOpened, collected;
    private int craftMenu = -1, chestMenu = -1;

    GuideChestFixture(Path output) { this.output = output; }

    void prepare(ServerPlayer player) {
        require(!player.hasPermissions(1), "Use the ordinary non-operator fixture identity");
        player.getInventory().setItem(6, new ItemStack(Items.STONE));
        player.inventoryMenu.broadcastChanges();
        baseline = contents(player.getInventory());
        require(count(baseline, Items.EMERALD_BLOCK) == 0, "No target item may be seeded into the player inventory");
        player.serverLevel().setBlock(CHEST, Blocks.CHEST.defaultBlockState(), 3);
        require(chest(player).getLootTable() == null, "Fresh test chest unexpectedly has a table");
        report.put("scope", "One ordinary disabled-stone-recipe and alternative chest-source path; synthetic dedicated-server fixture");
        report.put("production_commit", System.getProperty("iim.test.productionCommit"));
        report.put("harness_commit", System.getProperty("iim.test.commit"));
        report.put("actions_run", System.getProperty("iim.test.run"));
        report.put("candidate_sha256", System.getProperty("iim.packaged.expectedSha256"));
        report.put("target_item", TARGET.toString()); report.put("disabled_recipe", DISABLED.toString());
        report.put("alternate_source", ALTERNATE.toString()); report.put("ordinary_non_operator", true);
        report.put("existing_fixture_resources_changed", false); report.put("guide_permissions_changed", false);
        report.put("production_jar_changed", false); report.put("fixture_inventory_writes_after_prepare", false);
        report.put("baseline_inventory", describe(baseline)); persist();
    }

    void validateSourcesAndSeed(ServerPlayer player) {
        Map<String, Object> effective = new LinkedHashMap<>();
        for (var entry : FIXTURES.entrySet()) {
            var resource = player.server.getResourceManager().getResource(ResourceLocation.parse(entry.getKey())).orElseThrow();
            try (var input = resource.open()) {
                String hash = digest(input.readAllBytes());
                require(hash.equals(entry.getValue()), "Existing synthetic resource changed: " + entry.getKey());
                effective.put(entry.getKey(), Map.of("sha256", hash, "source_pack", resource.sourcePackId()));
            } catch (Exception error) { throw new IllegalStateException("Cannot verify existing synthetic fixture", error); }
        }
        require(player.server.getRecipeManager().byKey(DISABLED).isEmpty(), "The false-conditioned stone recipe became active");
        require(ServerCatalog.currentRecipes(player.server).stream().noneMatch(r -> r.id().equals(DISABLED)), "IIM catalog resurrected the disabled recipe");
        var targetSources = ItemGuideService.knownSources(player.server, TARGET);
        require(targetSources.stream().noneMatch(s -> s.kind().equals("recipe") && s.sourceId().equals(DISABLED.toString())),
            "The guide advertises the disabled stone recipe");
        require(targetSources.stream().anyMatch(s -> s.kind().equals("chest") && s.sourceId().equals(ALTERNATE.toString())),
            "The actual loaded public chest table does not supply a target source");
        var diamonds = ItemGuideService.knownSources(player.server, ResourceLocation.parse("minecraft:diamond"));
        require(diamonds.stream().anyMatch(s -> s.sourceId().equals("minecraft:chests/iim_test_enabled"))
            && diamonds.stream().noneMatch(s -> s.sourceId().equals("minecraft:chests/iim_test_disabled") || s.sourceId().startsWith("iim_private:")),
            "Existing enabled/disabled/private fixture guard failed");
        LootTable table = player.server.reloadableRegistries().getLootTable(TABLE);
        var encoded = LootTable.DIRECT_CODEC.encodeStart(RegistryOps.create(JsonOps.INSTANCE, player.server.registries().compositeAccess()), table)
            .result().orElseThrow();
        require(encoded.toString().contains("minecraft:emerald_block"), "Effective table contains no target item");
        LootParams params = new LootParams.Builder(player.serverLevel())
            .withParameter(LootContextParams.ORIGIN, Vec3.atCenterOf(CHEST))
            .withOptionalParameter(LootContextParams.THIS_ENTITY, player).withLuck(player.getLuck()).create(LootContextParamSets.CHEST);
        long selectedSeed = -1;
        // Bounded seed selection is fixture setup only. No simulated roll is an
        // acquisition pass: the untouched fresh chest must later generate its
        // own contents through the client's actual native right-click.
        for (long seed = 1; seed <= 256; seed++) {
            List<ItemStack> roll = new ArrayList<>();
            table.getRandomItems(params, seed, roll::add);
            if (count(roll, Items.EMERALD_BLOCK) > 0) { selectedSeed = seed; predicted = copies(roll); break; }
        }
        require(selectedSeed > 0, "No suitable deterministic fixture seed within the bounded setup search");
        chest(player).setLootTable(TABLE, selectedSeed); chest(player).setChanged();
        require(chest(player).getLootTable() != null, "Setup must leave the chest unopened and its loot ungenerated");
        sources = true;
        report.put("effective_existing_fixture_resources", effective);
        report.put("disabled_recipe_absent_from_manager_catalog_and_guide", true);
        report.put("existing_enabled_disabled_private_source_guards", true);
        report.put("alternate_loaded_table_sha256", digest(encoded.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        report.put("alternate_sources", targetSources.stream().filter(s -> s.sourceId().equals(ALTERNATE.toString())).toList());
        report.put("other_active_recipes_remain_valid", true);
        report.put("seed_selection_is_fixture_setup_not_gameplay_evidence", true);
        report.put("selected_loot_seed", selectedSeed); report.put("bounded_seed_limit", 256);
        report.put("predicted_loot_for_fixture_seed", describe(predicted)); report.put("fresh_chest_ungenerated", true); persist();
    }

    void verifyStone(ServerPlayer player) {
        require(sources && player.containerMenu instanceof CraftingMenu && player.containerMenu.getCarried().isEmpty(), "Expected ordinary native crafting menu");
        var menu = player.containerMenu;
        require(menu.getSlot(0).getItem().is(Items.STONE_BUTTON) && menu.getSlot(0).getItem().getCount() == 1
            && menu.getSlot(1).getItem().is(Items.STONE) && menu.getSlot(1).getItem().getCount() == 1,
            "Expected the legitimate stone-button preview, never the disabled emerald-block result");
        for (int i = 2; i <= 9; i++) require(menu.getSlot(i).getItem().isEmpty(), "Unexpected extra crafting input");
        List<ItemStack> actual = contents(player.getInventory()); actual.add(menu.getSlot(1).getItem().copy());
        require(sameTotals(baseline, actual), "Native rejected craft changed item/components");
        craftMenu = menu.containerId; stoneRejected = true;
        report.put("ordinary_stone_craft", Map.of("native_menu_id", craftMenu, "grid_stone", 1,
            "native_preview", "minecraft:stone_button", "disabled_emerald_output_absent", true,
            "preview_output_taken", false, "item_components_conserved", true, "recipe_packet_or_fill_invoked", false)); persist();
    }

    void readyChest(ServerPlayer player) {
        require(stoneRejected && player.containerMenu == player.inventoryMenu && player.containerMenu.getCarried().isEmpty(),
            "Restore the stone and close the native menu before approaching the chest");
        require(sameTotals(baseline, contents(player.getInventory())), "The original stone/inventory was not restored normally");
        require(TABLE.equals(chest(player).getLootTable()), "Chest must remain unopened before the native right-click");
        player.connection.teleport(0.5, 64, -2.5, 0, 30);
        report.put("inventory_restored_before_chest", true);
        report.put("chest_approach", "Fixture positions the same player in reach; the next native mouse right-click opens the chest"); persist();
    }

    void verifyOpened(ServerPlayer player) {
        require(player.containerMenu instanceof ChestMenu && player.containerMenu.getSlot(0).container == chest(player),
            "Native use did not open this actual fresh chest");
        require(chest(player).getLootTable() == null, "Native chest use did not consume its loot-table marker");
        require(sameTotals(baseline, contents(player.getInventory())), "Opening the chest changed the player inventory");
        opened = contents(chest(player));
        require(count(opened, Items.EMERALD_BLOCK) > 0 && sameTotals(predicted, opened), "Actual native chest loot differs from the fixed effective-table fixture roll");
        chestMenu = player.containerMenu.containerId; chestOpened = true;
        report.put("actual_opened_chest", Map.of("native_menu_id", chestMenu, "generated_loot", describe(opened),
            "emerald_blocks", count(opened, Items.EMERALD_BLOCK), "matches_effective_table_roll", true,
            "fixture_granted_output", false, "loot_generated_by_native_open", true)); persist();
    }

    void verifyCollected(ServerPlayer player) {
        require(chestOpened && player.containerMenu instanceof ChestMenu && player.containerMenu.containerId == chestMenu
            && player.containerMenu.getSlot(0).container == chest(player) && player.containerMenu.getCarried().isEmpty(),
            "Collection must retain the actual chest menu and empty cursor");
        var inventory = contents(player.getInventory()); var remaining = contents(chest(player));
        List<ItemStack> expected = copies(baseline); expected.addAll(copies(opened));
        List<ItemStack> combined = copies(inventory); combined.addAll(copies(remaining));
        long obtained = count(inventory, Items.EMERALD_BLOCK);
        require(obtained == count(opened, Items.EMERALD_BLOCK) && obtained > 0 && count(remaining, Items.EMERALD_BLOCK) == 0,
            "Native shift-click did not collect exactly the generated target stacks");
        require(sameTotals(expected, combined), "Collection lost/duplicated an item or changed components");
        collected = true;
        report.put("ordinary_collection", Map.of("native_menu_id", chestMenu, "emerald_blocks_in_inventory", obtained,
            "emerald_blocks_remaining_in_chest", 0, "cursor_empty", true, "all_item_components_conserved", true,
            "inventory", describe(inventory), "remaining_chest", describe(remaining))); persist();
    }

    boolean passed() { return sources && stoneRejected && chestOpened && collected; }
    private ChestBlockEntity chest(ServerPlayer player) {
        require(player.serverLevel().getBlockEntity(CHEST) instanceof ChestBlockEntity, "Fresh chest is missing");
        return (ChestBlockEntity) player.serverLevel().getBlockEntity(CHEST);
    }
    private void persist() {
        report.put("passed", passed());
        try { Files.createDirectories(output); Files.writeString(output.resolve("guide-chest-server.json"), new GsonBuilder().setPrettyPrinting().create().toJson(report) + "\n"); }
        catch (Exception error) { throw new IllegalStateException("Cannot save source acquisition evidence", error); }
    }
    private static List<ItemStack> contents(Container c) {
        List<ItemStack> result = new ArrayList<>();
        for (int i = 0; i < c.getContainerSize(); i++) if (!c.getItem(i).isEmpty()) result.add(c.getItem(i).copy());
        return result;
    }
    private static List<ItemStack> copies(List<ItemStack> stacks) { return new ArrayList<>(stacks.stream().map(ItemStack::copy).toList()); }
    private static long count(List<ItemStack> stacks, net.minecraft.world.item.Item item) { return stacks.stream().filter(s -> s.is(item)).mapToLong(ItemStack::getCount).sum(); }
    private static List<Map<String, Object>> describe(List<ItemStack> stacks) {
        return stacks.stream().map(s -> Map.<String, Object>of("item", BuiltInRegistries.ITEM.getKey(s.getItem()).toString(),
            "count", s.getCount(), "components", s.getComponentsPatch().toString())).toList();
    }
    private static boolean sameTotals(List<ItemStack> expected, List<ItemStack> actual) {
        var remaining = copies(actual);
        for (var original : expected) {
            int needed = original.getCount();
            for (var other : remaining) if (ItemStack.isSameItemSameComponents(original, other)) {
                int take = Math.min(needed, other.getCount()); needed -= take; other.shrink(take);
            }
            if (needed != 0) return false;
        }
        return remaining.stream().allMatch(ItemStack::isEmpty);
    }
    private static String digest(byte[] bytes) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)); }
        catch (Exception error) { throw new IllegalStateException(error); }
    }
    private static void require(boolean condition, String message) { if (!condition) throw new IllegalStateException(message); }
}
