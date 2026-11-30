# Server recipes, brewing, and safe filling

## Runtime authority

IIM reads the active server `RecipeManager` after load conditions, datapacks and overrides have been applied. It does not ship a second recipe list. A single shared catalog is assembled at server start and after an actual datapack reload. Joining players reuse that catalog. Native Minecraft 1.21.1 already synchronizes its recipe manager to clients; when the optional IIM server channel is absent, the client can use that copy for read-only viewing.

The IIM protocol is optional. A client without IIM does not need to receive its pages. A server without IIM cannot accept IIM fill requests. Custom payload handlers use NeoForge's default main-thread dispatch. Dedicated-server classes do not import client rendering classes.

## Implemented displays

| Source | Display | Automatic fill |
| --- | --- | --- |
| Native shaped and shapeless crafting recipes | Exact declared ingredients, tags and result; large alternatives are labelled truncated | Supported under the checks below |
| Native smelting, blasting, smoking and campfire recipes | Loaded ingredient and result | Manual |
| Native stonecutting | Loaded ingredient and result | Manual |
| Native smithing transform and trim | Template/base/addition decoded with the recipe's own codec; component-dependent result labelled | Manual |
| Cobblemon 1.8.4 brewing stand recipes | Exact class/type adapter reads the loaded codec's `bottle` and `input`, plus the published result | Manual |
| NeoForge simple `BrewingRecipe` | Bounded known input examples, each checked against the active brewing registry | Manual |
| Vanilla potion and container mixes | Known registered mixes, actual bottle components and actual runtime output | Manual |
| Custom/special/dynamic recipes | Published examples only, explicitly marked unsupported or context-dependent | Manual |
| Opaque custom `IBrewingRecipe` | Unsupported implementation entry; no guessed ingredient combinations | Manual |

No EMI, JEI or REI classes or recipe registrations are required. The Cobblemon adapter is guarded by the actual registered type `cobblemon:brewing_stand` and implementation class. It does not import Cobblemon classes or hardcode vitamin ingredient lists. Datapack changes to the loaded bottle, reagent or output are therefore reflected.

Vanilla potion/container mixes are private fields in this Minecraft version. A small, version-specific access transformer exposes only those lists and their nested record type for reading. General NeoForge brewing recipes use the public `PotionBrewing.getRecipes()` API. Each displayed concrete mix is checked using `hasMix(bottle, reagent)` and `mix(reagent, bottle)` in the actual registry; the differing argument order is deliberate. IIM never calls a brewing operation on a real player's inventory while indexing.

## Fill behavior and limits

The client sends only the currently open menu ID, recipe ID and the catalog generation. It never supplies authoritative ingredients, item counts, output stacks or slot contents.

The server requires the following before invoking Minecraft's own recipe-book placement handler:

1. The player is alive, is not a spectator, and the catalog is ready with the exact requested generation.
2. The open menu is exactly the native `InventoryMenu` or `CraftingMenu`, has the requested ID, and remains valid for that player. Custom subclasses and other workstations are refused.
3. The cursor, result slot and crafting grid are empty. IIM does not clear or rearrange an existing grid.
4. The recipe still exists in the active manager, is an ordinary shaped/shapeless recipe, fits the grid, is complete, and is unlocked in the player's recipe book.
5. All ingredients use simple matching, and a bounded maximum matching finds sufficient real items in the player's 36 ordinary inventory slots. Overlapping tags do not incorrectly consume a uniquely required ingredient during this check.
6. No accepted ingredient stack has altered data components. If a named, damaged, enchanted, container-bearing or otherwise modified matching stack is present, the entire fill is refused, even if a plain alternative is also available. This avoids relying on the native recipe book's item-based selection to preserve arbitrary mod components.

Minecraft's `ServerGamePacketListenerImpl.handlePlaceRecipe` performs every actual move. IIM does not create inventory stacks, invoke give commands, extract the result, shift-craft, bypass recipe unlocks, or clear a full inventory. The normal result remains under the player's control. A successful fill tells the player to check that result before crafting, including when several recipes share an ingredient arrangement.

Requests are throttled to one attempted fill per eight server ticks. Rejected requests return a reason; missing inputs return a bounded list of ingredient names. The first implementation intentionally requires an empty grid and manual transfer for modified components or unsupported workstations.

## Bounds and invalidation

Catalog work runs for at most 32 iterator steps or approximately two milliseconds per server tick. The time limit is cooperative: an individual third-party ingredient/recipe method can still take longer than the budget. There is no item-registry Cartesian scan and no sprite generation. The brewing cursor advances one known candidate per call; it does not use a nested stream that buffers a whole product of alternatives.

The catalog stops at 32,768 descriptions, 32 MiB of encoded descriptions, or 250,000 examined candidates. A page holds at most 32 recipes and stays below 192 KiB including reserved overhead. At most four queued page replies are sent each server tick, with repeated requests from one player coalesced. Ingredient examples are capped at 128 and display inputs at 64; truncation and unsupported data are labelled. Standard brewing enumerates at most 128 container/ingredient examples and 1,024 known potion values.

Snapshots receive a monotonically increasing generation and a SHA-256 hash of encoded descriptions. Reload invalidates clients immediately. They receive a replacement first page when the incremental rebuild finishes; remaining pages are requested sequentially. Fill requests with the previous generation are rejected even when the same recipe ID still exists with changed inputs. Player queue/throttle entries are removed at logout and server state is discarded at shutdown.

## Extension API

`RecipeDisplayProviders.register(RecipeDisplayProvider)` accepts read-only adapters for loaded `RecipeHolder` objects. `registerSupplemental(SupplementalRecipeProvider)` accepts incremental iterators for mechanics outside `RecipeManager`. Register during common setup, use a unique namespaced provider ID, keep work bounded, avoid IO and never change inventories or recipes while describing them.

Display adapters do not grant inventory-transfer permission. Server fill has an independent exact-class allowlist. A supplemental iterator should produce one bounded display per call and may return `null` for a skipped candidate; skipped candidates still consume the per-tick work budget. An iterator that throws is dropped and the catalog status reports a provider failure.

## Verification in hosted CI

`IngredientAssignmentTest` exercises competing tags, actual counts, missing kinds and bounds. The game-test suite exercises the actual native player-grid/table placement handler, full inventories, untouched output, missing ingredients, modified stacks, occupied cursor/grid, unsupported menu subclasses, stale menu/catalog IDs and a load-condition-disabled recipe. The Cobblemon compatibility suite compares the real Protein recipe with an actual brewing-stand result. These tests are intended to run only in the repository's hosted workflow; their presence is not a claim of a passing run. Consult the exact workflow result delivered with the test JAR.

## Source references

- [NeoForge 1.21.1 recipe documentation](https://docs.neoforged.net/docs/1.21.1/resources/server/recipes/) establishes that the server owns recipe logic and the client has a display copy. Its example uses `byId`; the Minecraft 1.21.1 mapped method used in this source is `byKey`.
- [NeoForge PotionBrewing patch](https://github.com/neoforged/NeoForge/blob/1.21.1/patches/net/minecraft/world/item/alchemy/PotionBrewing.java.patch) defines `getRecipes`, runtime registration and the `mix` override order.
- [NeoForge BrewingRecipe source](https://github.com/neoforged/NeoForge/blob/1.21.1/src/main/java/net/neoforged/neoforge/common/brewing/BrewingRecipe.java) provides the public simple-recipe getters.
- [NeoForge ingredient patch](https://github.com/neoforged/NeoForge/blob/1.21.1/patches/net/minecraft/world/item/crafting/Ingredient.java.patch) defines custom/simple ingredient behavior, data-component examples and tag handling.
- [NeoForge datapack sync event](https://github.com/neoforged/NeoForge/blob/1.21.1/src/main/java/net/neoforged/neoforge/event/OnDatapackSyncEvent.java) distinguishes a joining player from an actual all-player reload.
- [NeoForge optional payload registrar](https://github.com/neoforged/NeoForge/blob/1.21.1/src/main/java/net/neoforged/neoforge/network/registration/PayloadRegistrar.java) and [payload context](https://github.com/neoforged/NeoForge/blob/1.21.1/src/main/java/net/neoforged/neoforge/network/handling/IPayloadContext.java) define the networking boundary.

The exact Cobblemon reference JAR and inspected recipe provenance are documented separately in the pack audit.
