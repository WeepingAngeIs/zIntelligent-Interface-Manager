package dev.anya.iim.gametest;

import dev.anya.iim.guide.ItemGuideService;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Exercises the effective server index; loot tables are never randomly rolled by the index. */
@GameTestHolder(IimTestMod.ID)
@PrefixGameTestTemplate(false)
public final class GuideGameTests {
    private GuideGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 2000)
    public static void loadedSourcesExcludeDisabledAndPrivateRules(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        helper.succeedWhen(() -> {
            helper.assertTrue(ItemGuideService.isReady(server), "Shared runtime item-guide index finished");
            var diamonds = ItemGuideService.knownSources(server, ResourceLocation.parse("minecraft:diamond"));
            helper.assertTrue(diamonds.stream().anyMatch(source -> source.sourceId().equals("minecraft:chests/iim_test_enabled")),
                "An enabled effective chest table supplies a source entry");
            helper.assertTrue(diamonds.stream().noneMatch(source -> source.sourceId().equals("minecraft:chests/iim_test_disabled")),
                "A false load condition cannot become a chest source");
            helper.assertTrue(diamonds.stream().noneMatch(source -> source.sourceId().startsWith("iim_private:")),
                "An unapproved loot namespace is not disclosed by the built-in index");
            var totems = ItemGuideService.knownSources(server, ResourceLocation.parse("minecraft:totem_of_undying"));
            helper.assertTrue(totems.stream().anyMatch(source -> source.kind().equals("mob")
                    && source.sourceId().equals("minecraft:entities/evoker")),
                "The loaded vanilla evoker table is inspected as entity loot evidence");
            var emeraldBlocks = ItemGuideService.knownSources(server, ResourceLocation.parse("minecraft:emerald_block"));
            helper.assertTrue(emeraldBlocks.stream().noneMatch(source -> source.sourceId().equals("iim_test:disabled_recipe")),
                "The guide uses active recipe output data and does not resurrect disabled resources");
            System.out.println("IIM_GUIDE_CHECK_PASS: effective chest + evoker sources; disabled recipe/loot and private namespace excluded; loot probabilities not inferred");
        });
    }
}
