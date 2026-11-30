# Exact pack-rule verification references

## Disabled recipe: the user-provided Pasture restriction

The isolated hosted test fixture includes one byte-for-byte rule from the user-provided **Cobblemon-Unyielding-Restricted-Recipes(1).zip**, a November 11 reference. This is a separate artifact from the inspected **Cobblemon Unyielding-1.0.15.zip** export; it is not evidence that this restriction is currently enabled in the live server or included in that export.

| Reference | SHA-256 |
| --- | --- |
| `Cobblemon-Unyielding-Restricted-Recipes(1).zip`, 4,981 bytes | `a7d08c4080dbbaf035c02f6d432ba216dc9536fff233617fe2e3bef5a5705cff` |
| Exact member `data/cobblemon/recipe/pasture.json` | `21b11674b18c3fb0d8292095cf7c12bca82ef4054ec3f1cd8d1e0222d1655629` |
| Cobblemon 1.8.4 reference JAR | `89306baca7b4332fc4dcc448507b45ca0133254c70f77990a63c500ed9a7b863` |
| Cobblemon 1.8.4 original `data/cobblemon/recipe/pasture.json` | `d69c65b24637d106690aaac8976067fb536fb7c6bef15688cfa496a08629f4ba` |

The original restriction contains `neoforge:conditions` with `type: neoforge:false`. The exact bytes are copied to `src/gameTest/resources/pack_reference/data/cobblemon/recipe/pasture.json`. The source Cobblemon JAR has a real shaped `cobblemon:pasture` recipe using planks, a PC, wheat and a hopper. This is therefore a test of an actual supplied restriction against an actual mod recipe, rather than merely a newly invented disabled test ID.

The reference is registered as a separate, always-active test datapack at `Pack.Position.TOP` through NeoForge's `AddPackFindersEvent`. This models an installed override pack and avoids dependence on the relative ordering of Cobblemon and the test mod's ordinary bundled data. The test also checks the winning resource's `sourcePackId` before checking RecipeManager, so a pack-priority error cannot be mistaken for a condition or catalog error. NeoForge [adds mod packs before this event](https://github.com/neoforged/NeoForge/blob/1.21.1/src/main/java/net/neoforged/neoforge/resource/ResourcePackLoader.java), and [documents `TOP` as high priority and supports forced activation](https://github.com/neoforged/NeoForge/blob/1.21.1/src/main/java/net/neoforged/neoforge/event/AddPackFindersEvent.java).

`PackReferenceGameTests.originalPastureRestrictionIsRespected` requires the real Cobblemon fixture when `iim.tests.requireCobblemon=true`. It waits for both runtime indexes, checks that the Pasture item remains registered, and checks that its recipe is absent from the effective recipe manager, the IIM catalog and the Item Guide. It also checks the real enabled `minecraft:entities/evoker` source for `minecraft:totem_of_undying` remains visible as conditional loot-table evidence. The pass marker is `IIM_PACK_RULE_CHECK_PASS`.

The fixture lives only in the game-test source set. It is **not packaged in the production IIM JAR**, installed in an existing world, or proposed as a change to the user's pack. A passing workflow verifies this isolated reference scenario; it does not prove the complete live pack's current rules.

## What was present in the 1.0.15 export

The inspected export is `Cobblemon Unyielding-1.0.15.zip`, SHA-256 `a8675046c89baef05428269218160e121f1452e7bf6c7ce07f1cb1b171dcc27e`. Its nested datapacks contained 152 recipe JSON files. None of those files carried a NeoForge, Forge or generic recipe condition block; 80 carried Fabric-specific load conditions, which are not sufficient evidence of an active NeoForge restriction. The separate RestrictedRecipes and CU-Balance ZIPs were not present in this export's shipped override archive list. This inspection does not establish what is installed separately on a live server or what an installed mod changes at runtime.

The export's manifest and corresponding mod list identify Unyielding project `1766517`, file `9807756`. The available November 28 `Unyielding-1.2.1.jar` reference is a different supplied artifact and was not silently substituted for that manifest file. Its identity is therefore kept separate from this verification.

## Additional real loot data found in the export

The export contains `overrides/datapacks/wda_loot_balance_1_21_1.zip`, SHA-256 `9d0666aa090f931ea54e70a121db75534d6e8f040289730e51c8c0727dabcde5`. Its member `data/dungeons_arise/loot_table/chests/foundry/foundry_treasure.json` has SHA-256 `eecf4a5d9977a2db8f420b758ee87eb53f84c572c5724713b299af467878cffc`.

That table's first pool declares two to four rolls and contains a `minecraft:diamond` entry with a count function of eight to thirty-two. Those are declared table parameters, not a final drop probability or proof of the current world's effective loot: actual table priority, installed modifiers and context can change the result. The table is a provenance example from the real export; the hosted enabled-source assertion uses the actual loaded evoker table described above. IIM obtains effective tables from the running server and labels modifier-dependent availability as unknown.
