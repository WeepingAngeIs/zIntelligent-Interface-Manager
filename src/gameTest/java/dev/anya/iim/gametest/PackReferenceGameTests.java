package dev.anya.iim.gametest;

import dev.anya.iim.guide.ItemGuideService;
import dev.anya.iim.server.ServerCatalog;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Tests an exact user-supplied restriction in an isolated hosted test world. */
@GameTestHolder(IimTestMod.ID)
@PrefixGameTestTemplate(false)
public final class PackReferenceGameTests {
    private PackReferenceGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 2000)
    public static void originalPastureRestrictionIsRespected(GameTestHelper helper) {
        if (!ModList.get().isLoaded("cobblemon")) {
            helper.assertTrue(!Boolean.getBoolean("iim.tests.requireCobblemon"),
                "The actual pack-rule check requires the Cobblemon fixture");
            System.out.println("IIM_PACK_RULE_CHECK_NOT_RUN: Cobblemon fixture absent");
            helper.succeed();
            return;
        }
        ResourceLocation pasture = ResourceLocation.parse("cobblemon:pasture");
        var server = helper.getLevel().getServer();
        helper.succeedWhen(() -> {
            helper.assertTrue(ServerCatalog.isReady(server) && ItemGuideService.isReady(server),
                "Both effective runtime indexes are ready");
            var effectiveRule = server.getResourceManager()
                .getResource(ResourceLocation.parse("cobblemon:recipe/pasture.json"));
            helper.assertTrue(effectiveRule.isPresent()
                    && effectiveRule.get().sourcePackId().equals(IimTestMod.REFERENCE_PACK_ID),
                "The original reference datapack has priority over Cobblemon's bundled recipe");
            helper.assertTrue(BuiltInRegistries.ITEM.containsKey(pasture),
                "The actual Cobblemon Pasture item remains registered");
            helper.assertTrue(server.getRecipeManager().byKey(pasture).isEmpty(),
                "The original user-provided neoforge:false override removed the actual pasture recipe");
            helper.assertTrue(ServerCatalog.currentRecipes(server).stream().noneMatch(recipe -> recipe.id().equals(pasture)),
                "The transmitted catalog does not reconstruct the disabled recipe");
            helper.assertTrue(ItemGuideService.knownSources(server, pasture).stream().noneMatch(source ->
                    source.kind().equals("recipe") && source.sourceId().equals(pasture.toString())),
                "The Item Guide does not advertise the disabled pasture recipe");
            helper.assertTrue(ItemGuideService.knownSources(server, ResourceLocation.parse("minecraft:totem_of_undying"))
                    .stream().anyMatch(source -> source.kind().equals("mob") && source.sourceId().equals("minecraft:entities/evoker")),
                "The real enabled evoker loot-table source remains discoverable");
            System.out.println("IIM_PACK_RULE_CHECK_PASS: original November11 RestrictedRecipes pasture override"
                + " | actual Cobblemon item present; recipe absent from manager/catalog/guide"
                + " | enabled runtime evoker source present; reference fixture only, not a live-pack claim");
        });
    }
}
