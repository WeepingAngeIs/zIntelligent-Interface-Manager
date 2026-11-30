package dev.anya.iim.gametest;

import dev.anya.iim.recipe.DisplayRecipe;
import dev.anya.iim.recipe.RecipeCatalog;
import dev.anya.iim.server.ServerCatalog;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BrewingStandBlockEntity;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Uses the actual registered server recipes and an actual ticking brewing stand. */
@GameTestHolder(IimTestMod.ID)
@PrefixGameTestTemplate(false)
public final class RecipeGameTests {
    private static final ResourceLocation PROTEIN_RECIPE =
        ResourceLocation.parse("cobblemon:brewing_stand/protein_in_brewing_stand");

    private RecipeGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 30)
    public static void vanillaRecipeComesFromServer(GameTestHelper helper) {
        var manager = helper.getLevel().getServer().getRecipeManager();
        var holder = manager.byKey(ResourceLocation.parse("minecraft:oak_planks")).orElseThrow();
        DisplayRecipe display = RecipeCatalog.describe(holder, helper.getLevel().registryAccess()).orElseThrow();
        helper.assertTrue(display.id().equals(holder.id()), "Display keeps the active server recipe identity");
        helper.assertTrue(display.output().is(Items.OAK_PLANKS) && display.output().getCount() == 4,
            "Display publishes the current server's actual output and count");
        helper.assertTrue(!display.inputs().isEmpty(), "Crafting recipe publishes real ingredients");
        helper.assertTrue(display.transferable(), "Ordinary vanilla crafting is eligible for validated filling");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 1000)
    public static void disabledRecipeIsNotAdvertised(GameTestHelper helper) {
        var manager = helper.getLevel().getServer().getRecipeManager();
        ResourceLocation disabled = ResourceLocation.parse("iim_test:disabled_recipe");
        helper.assertTrue(manager.byKey(disabled).isEmpty(),
            "NeoForge's false condition removed the fixture from the authoritative recipe set");
        helper.succeedWhen(() -> {
            var server = helper.getLevel().getServer();
            helper.assertTrue(ServerCatalog.isReady(server), "Shared server recipe snapshot finished indexing");
            helper.assertTrue(ServerCatalog.currentRecipes(server).stream().noneMatch(display -> display.id().equals(disabled)),
                "IIM does not resurrect a disabled recipe from data resources");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 520)
    public static void proteinBrewsAndMatchesCatalog(GameTestHelper helper) {
        if (!ModList.get().isLoaded("cobblemon")) {
            helper.assertTrue(!Boolean.getBoolean("iim.tests.requireCobblemon"),
                "Required Cobblemon fixture did not load; this is not a vitamin verification pass");
            System.out.println("IIM_VITAMIN_CHECK_NOT_RUN: Cobblemon fixture absent");
            helper.succeed();
            return;
        }

        Item ppUp = requiredItem(helper, "cobblemon:pp_up");
        Item kelpsy = requiredItem(helper, "cobblemon:kelpsy_berry");
        Item protein = requiredItem(helper, "cobblemon:protein");
        var holder = helper.getLevel().getServer().getRecipeManager().byKey(PROTEIN_RECIPE).orElseThrow();
        DisplayRecipe display = RecipeCatalog.describe(holder, helper.getLevel().registryAccess()).orElseThrow();
        helper.assertTrue(display.category().equals("cobblemon:brewing_stand"),
            "Vitamin retains its actual custom recipe type");
        helper.assertTrue(display.inputs().size() == 2, "Bottle and reagent are both described");
        helper.assertTrue(display.inputs().get(0).alternatives().stream().anyMatch(s -> s.is(ppUp)),
            "The displayed bottle input includes the actual PP Up");
        helper.assertTrue(display.inputs().get(1).alternatives().stream().anyMatch(s -> s.is(kelpsy)),
            "The displayed top reagent includes the actual Kelpsy Berry");
        helper.assertTrue(display.output().is(protein) && display.output().getCount() == 1,
            "The displayed output is one Protein");
        helper.assertTrue(!display.transferable(), "Unsupported brewing auto-fill is not advertised");

        BlockPos relative = new BlockPos(2, 1, 2);
        helper.setBlock(relative.below(), Blocks.STONE);
        helper.setBlock(relative, Blocks.BREWING_STAND);
        BrewingStandBlockEntity stand = (BrewingStandBlockEntity) helper.getLevel()
            .getBlockEntity(helper.absolutePos(relative));
        helper.assertTrue(stand != null, "Actual brewing stand block entity exists");
        stand.setItem(0, new ItemStack(ppUp));
        stand.setItem(3, new ItemStack(kelpsy));
        stand.setItem(4, new ItemStack(Items.BLAZE_POWDER));
        stand.setChanged();

        helper.succeedWhen(() -> {
            helper.assertTrue(stand.getItem(0).is(protein), "The real stand produced Protein after brewing");
            helper.assertTrue(stand.getItem(0).getCount() == 1, "One input bottle gives exactly one output");
            helper.assertTrue(stand.getItem(1).isEmpty() && stand.getItem(2).isEmpty(),
                "Empty bottle positions remain empty");
            helper.assertTrue(stand.getItem(3).isEmpty(), "The real stand consumed its reagent");
            System.out.println("IIM_VITAMIN_CHECK_PASS: " + PROTEIN_RECIPE
                + " | cobblemon:pp_up + cobblemon:kelpsy_berry -> cobblemon:protein"
                + " | runtime recipe catalog and real brewing stand agree");
        });
    }

    private static Item requiredItem(GameTestHelper helper, String name) {
        ResourceLocation id = ResourceLocation.parse(name);
        helper.assertTrue(BuiltInRegistries.ITEM.containsKey(id), "Required fixture item exists: " + id);
        return BuiltInRegistries.ITEM.get(id);
    }
}
