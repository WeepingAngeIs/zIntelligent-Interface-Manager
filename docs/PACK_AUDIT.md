# Cobblemon Unyielding compatibility audit

Audit date: 2026-11-30. This is a read-only audit of the supplied reference files, observed log snapshots, and accessible source. It is **not** an inspection of a running live/TEST instance. No existing viewer, mod, configuration or world was changed.

## Evidence and version boundaries

| Evidence | What it establishes | SHA-256 |
|---|---|---|
| `Cobblemon Unyielding-1.0.15.zip` | Export manifest/configuration reference; Minecraft 1.21.1, NeoForge 21.1.249, 391 CurseForge file references | `a8675046c89baef05428269218160e121f1452e7bf6c7ce07f1cb1b171dcc27e` |
| `instance_audit(2).txt` | Supplied instance inventory/reference | `43df7b7a7474a3607eb9b1b926942baa87fd5f5859be0334ea296fa8f0253979` |
| `latest(4).log` | Available November 28 runtime log snapshot; stronger evidence for then-loaded versions than a leftover config file | `c2dc32dcb549c868de5bab01eb3a93ad5ba535c5cce733964b3e9db1e68e3816` |
| `StoragePlus-fieldkit-current-source.zip` | Available November 20 source reference; not asserted identical to the later installed beta.9-camera binary | `23b6e03cbfad91514349b8d26036ba65593fa91d3f792f5399f74ab325a601b6` |
| `cobbledex-rei-emi-jei-neoforge-2.32.18.jar` | Exact supplied CobbleDex artifact metadata and viewer plugin classes | `14e2c8ad4ad6b4e27110cbf1300a4fefd782b923df02ca5ef81e7ffd67867a1b` |
| `cobbledex-sprite-optimizer-0.1.0-beta.2-source.zip` | Supplied optimizer source and dependency boundary | `bb3b4eee4bbb6b6d014efa990b84fa185947e729cb2e5a2b8fdc5a2355a37c74` |
| Cobblemon NeoForge 1.8.4 artifact, CurseForge file 9341850 | Exact manifest-selected brewing recipe data, class signatures and required loader metadata | `89306baca7b4332fc4dcc448507b45ca0133254c70f77990a63c500ed9a7b863` |

The 391 manifest entries include downloadable assets such as resource packs; they are **not** proof of 391 simultaneously loaded mods. The export does not bundle its mod JARs. The reference files are not included in IIM or redistributed by its build.

The available log identifies Cobblemon **1.8.4+1.21.1**, KotlinForForge **5.12.0**, NeoForge **21.1.249**, and Anya Storage **0.3.0-beta.9-camera**. The source archive for Storage Plus predates that log, so its findings justify a conservative adapter boundary rather than a claim that the exact installed screen was tested.

The minimal hosted integration fixture uses the exact manifest-selected [Cobblemon file 9341850](https://www.curseforge.com/minecraft/mc-mods/cobblemon/files/9341850) and [KotlinForForge file 8335665](https://www.curseforge.com/minecraft/mc-mods/kotlin-for-forge/files/8335665). It does not recreate the whole exported pack.

## Vitamin brewing: verified input/output data

The audited Cobblemon artifact contains **27** recipe resources with type `cobblemon:brewing_stand`. The actual runtime class is `com.cobblemon.mod.common.item.crafting.brewingstand.BrewingStandRecipe`. Its public `getBottle()`, `getInput()` and `getResult()` describe the bottle, top reagent and result; it does not override the ordinary `getIngredients()` list used by many general recipe viewers.

The registered recipe codec uses these fields:

```json
{
  "bottle": {"item": "cobblemon:pp_up"},
  "input": {"item": "cobblemon:kelpsy_berry"},
  "result": {"id": "cobblemon:protein"},
  "type": "cobblemon:brewing_stand"
}
```

That example is `data/cobblemon/recipe/brewing_stand/protein_in_brewing_stand.json`, SHA-256 `a56364335a207f2c5924aabe64ad201e6c1cfba8e66cac3668f900a05a019966` in the audited JAR. The six stat vitamins are:

| Bottle | Top reagent | Result |
|---|---|---|
| PP Up | Pomeg Berry | HP Up |
| PP Up | Kelpsy Berry | Protein |
| PP Up | Qualot Berry | Iron |
| PP Up | Hondew Berry | Calcium |
| PP Up | Grepa Berry | Zinc |
| PP Up | Tamato Berry | Carbos |

The precursor recipe is Medicinal Brew + Vivichoke → PP Up. The other registered recipes include recovery items, Ability Capsule, PP Max and Throat Spray. Some ingredients use tags, including `cobblemon:full_heal_bottles` and `cobblemon:super_potion_ingredients`; the viewer must retain the loaded tag/ingredient semantics. The Medicinal Brew recipe's bottle is the item ingredient `minecraft:potion`; the data does not justify hardcoding a water-potion-only restriction.

No overriding vitamin brewing recipe was found in the scanned export resources or nested datapack archives. This negative file search does **not** prove what the current server has loaded. IIM therefore reads each actual loaded recipe through its registered codec and result API, rather than shipping the above table as authority. A removed or false-conditioned recipe is absent from that server catalog.

The hosted `proteinBrewsAndMatchesCatalog` GameTest compares IIM's actual active recipe with PP Up, Kelpsy Berry and Protein, then places a real brewing stand, adds blaze powder, and waits for the real block entity to consume the reagent and produce Protein. The workflow requires the Cobblemon fixture and the `IIM_VITAMIN_CHECK_PASS` marker. A JSON inspection, compilation, or missing-fixture skip is not a vitamin test pass. Consult the delivered Actions run for the observed outcome.

## Viewer-dependent integrations

**This audit does not recommend removing EMI, JEI, REI, or their addons.** IIM has no required dependency on them, but their current pack functions are broader than the first IIM implementation. Metadata availability and UI replacement are distinct questions.

| Observed integration | Evidence and functionality | IIM replacement status |
|---|---|---|
| EMI 1.1.24 and JEI 19.56.0.441 | Both viewer artifacts appear in the available log snapshot | IIM is independently loadable; coexistence and removal consequences still need a full-pack client check |
| CobbleDex 2.32.18 | Supplied JAR contains independent EMI, JEI and REI plugin classes. Its metadata requires Cobblemon/Kotlin/NeoForge; REI is optional. No IIM adapter is present | Pokémon entry/spawn/evolution/drop/fossil/type/job/riding/herd/TM pages are not replaced by IIM |
| CobbleDex Sprite Optimizer 0.1.0-beta.2 | Source requires the exact CobbleDex version and modifies its `PokemonSpriteAtlas`; the log's filename/version labels differ | Separate optimization concern; no removal or rewrite performed |
| Cobblemon EMI Compat 1.1.0 | Export config enables brewing-stand, cooking-pot and berry-mutation categories | Audited brewing-stand type is built in. Cooking-pot and berry-mutation mechanics are not fully represented |
| JustEnoughCobblemon 1.5.1 | Viewer integration appears in the loaded inventory | No claim to replace all its Pokémon-specific information |
| EMI++ 2.1.0, EMIffect 2.1.5, EMI Professions 1.0.3, EMI Ores 1.3, EMI Enchanting 0.1.2 | Viewer-oriented utilities appear in the inventory | No general replacement for profession trades, worldgen/ore distributions, effect and enchanting explanations |
| Extra Mod Integrations 1.0.3 | Logged modules include PneumaticCraft, Reliquary, Chipped, Industrial Foregoing Souls, Actually Additions, Rechiseled and Farmer's Delight | No blanket replacement for their custom categories or transfer handlers |
| JEIWorldgen 1.4.5; Just Enough Effect Descriptions 2.3.4 | Logged viewer-oriented information tools | Worldgen and effect-specific pages are outside current IIM coverage |
| Reliable EMI 4.7.12; Distraction Free Recipes 1.2.2 | Observed in the available inventory | Their particular behavior and interaction need a coexistence/removal audit in the real client |
| Polymorph 1.1.0+1.21.1 | Present in the available log | IIM filling validates the actual chosen recipe; it does not replace the pack's conflict-selection policy |

Except for the directly inspected artifacts/source listed above, this table records observed integrations and capability gaps; it does not claim every listed mod has a hard metadata dependency on EMI. No addon has been removed to probe its dependency behavior.

IIM's item index currently enumerates **registry default ItemStacks**, not every creative-tab component variant or a viewer plugin's generated Pokémon/species entries. CobbleDex's viewer plugin classes and sprite atlas are therefore not made equivalent merely by IIM displaying ordinary Cobblemon items. There is no claimed CobbleDex species-browser or sprite integration in this build.

The exact JAR provides direct binary evidence: `CobbleDexEMIPlugin` implements `dev.emi.emi.api.EmiPlugin` and references `EmiRegistry.addEmiStack`, `addIngredientSerializer`, `getAllSpeciesNames`, `getRegisterFormEntries` and CobbleDex's own `PokemonEmiStack`. Its REI plugin registers custom `PokemonEntryType`/`MoveEntryType` definitions and calls `EntryRegistry.addEntry`. These are viewer-specific species/form/ingredient contributions, not a set of ordinary registered Minecraft item types. This is a functional integration dependency, even though the loader metadata does not declare EMI mandatory.

A retained EMI Accelerator timing config is historical evidence only. The later log says the accelerator was removed. Its recorded timings must not be presented as IIM measurements or as proof the accelerator is currently installed.

## Anya Storage / Storage Plus screen safety

The available source's screen class is `dev.anya.storage.Client$Screen`. It owns a `StorageGrid.Layout` with its own `left`, `top`, `height`, row count and scale; its design width is 382. It reflows during screen ticking, mouse handling and rendering. Drawing and hit tests use this separate transform.

Changing only inherited `leftPos`/`topPos` would leave custom grid drawing and click targets disagreeing. The source's `removed()` also retires and cleans its client session; replacing the screen with an ordinary standalone `Screen` and later reusing the old object can therefore lose working context.

IIM consequently uses its dedicated modal recipe layer on the existing installed screen. It does not call that screen's removal/close lifecycle to open the recipe view. A future whole-panel movement adapter needs explicit cooperation covering the grid, inventory slots, widgets, tooltip origins, scrolling and pointer coordinates. The public `ScreenSpaces` API permits that cooperation, but **universal repositioning and tested Storage Plus shifting are not claimed**.

The exact later beta.9-camera JAR was not available for code-level comparison. Actual Storage Plus input alignment, fullscreen/resize, all GUI scales and coexistence with its other overlays remain client acceptance checks.

## New recipe/loot tools

The accessible [`zLoot-and-Recipe-Manager`](https://github.com/WeepingAngeIs/zLoot-and-Recipe-Manager) repository, including its inspected `codex/loot-recipe-manager-20261130` branch, was README-only at commit `5816347e9524b6d4a358ccd3b1819b4a90a39b82`. No callable runtime integration was available to inspect. IIM's Item Guide remains a player information view in the same JAR; the separate tool remains the admin editor. There is no required dependency on it.

The [`zSame-Recipe-Conflict-Fixer`](https://github.com/WeepingAngeIs/zSame-Recipe-Conflict-Fixer) `codex/menu-scoped-chooser` branch was rechecked at `a6253107c507151b25e42be0626caee0692a0695`. Its metadata does not require EMI. `ClientRecipePicker.layout()` and `view()` expose the chooser state; the choice row is inside the vanilla GUI background. It has its own late drawing and high-priority input handlers and suppresses itself when Polymorph is loaded. The refreshed source adds an exact FastBench 9.1.3 result bridge after accepted server recipe choices, stale-menu checks and focus refinements; it adds no IIM or Item Guide visibility integration. Its equal-priority input listeners still require a real coexistence check or explicit coordination with IIM. These source findings do not establish an installed pack version or completed integration test.

## Item Guide coverage boundary

The generic guide consumes effective loaded recipe outputs and loaded chest/entity tables, under a server disclosure policy. It recognizes vanilla item/tag/nested/composite loot entries conservatively; conditions, transformations and global modifiers can make final availability unknown. It does not evaluate a fake loot context or infer percentages by rolling tables.

The audited Cobblemon JAR contains **no** `data/cobblemon/loot_table/chests/` or `data/cobblemon/loot_table/entities/` JSON entries. Pokémon battle/species drops and spawn-derived acquisition are separate runtime systems and are currently reported as requiring a source provider. Generic Minecraft entity-table support is not equivalent to complete Cobblemon drop support. The guide also does not turn an empty, hidden, unsupported or incomplete result into a claim that an item is unobtainable.

## Verification still requiring the actual pack client

Hosted minimal NeoForge/Cobblemon checks can establish compilation, real server recipe authority, one affected vitamin, inventory-safe native crafting fill, generic active loot evidence and disabled-rule exclusion. They cannot establish full-pack startup/rejoin/search latency or graphical correctness. Those measurements and the actual Storage Plus/unknown-screen/small-viewport/GUI-scale/fullscreen/input/reload/reconnect matrix remain unverified unless separately recorded with an actual pack run. No local or live/TEST launch was performed during this task.

Primary API references: [NeoForge brewing patch](https://github.com/neoforged/NeoForge/blob/1.21.1/patches/net/minecraft/world/item/alchemy/PotionBrewing.java.patch), [standard brewing implementation](https://github.com/neoforged/NeoForge/blob/1.21.1/src/main/java/net/neoforged/neoforge/common/brewing/BrewingRecipe.java), [loot tables](https://docs.neoforged.net/docs/1.21.1/resources/server/loottables/), [effective global modifier manager](https://github.com/neoforged/NeoForge/blob/1.21.1/src/main/java/net/neoforged/neoforge/common/loot/LootModifierManager.java), [load conditions](https://docs.neoforged.net/docs/1.21.1/resources/server/conditions/), and [GameTests](https://docs.neoforged.net/docs/1.21.1/misc/gametest/).
