# Intelligent Interface Manager (IIM)

An original standalone item/recipe viewer and player Item Guide for **Minecraft 1.21.1 NeoForge**. IIM has **no required EMI, JEI, REI, Cobblemon, or Loot and Recipe Manager dependency**. This branch is a test implementation, not a release or a recommendation to remove existing viewers.

Reference target: Cobblemon Unyielding 1.0.15, NeoForge 21.1.249, Cobblemon 1.8.4. See the pack audit for exact source provenance and the limits of what was available.

## Opening and using IIM

Open a supported container and click the small **Show Recipes** button. It starts collapsed. **Alt+R** is the default configurable keybinding and also opens IIM when no safe button position is available. Escape collapses the recipe view and returns to the same menu/session.

- Search by item name or registry ID. `@cobblemon` filters by namespace; combine it with words such as `@cobblemon protein`.
- Cycle the category control through All, Favorites, Blocks, Food, Equipment and Other.
- Left-click an item for recipes; right-click for uses. Middle-click or `F` toggles a favorite.
- In the item grid, Tab changes search/grid focus; arrows and Enter select an item. `R` and `U` open recipes/uses; `G` opens **How to get this item**. The **Get** button provides the same guide from a recipe/uses page.
- In the guide, search the permitted source list. Recipes, chest tables, and mob-drop tables retain their source identities and evidence labels. An empty list is not a declaration that the item is unobtainable.
- Footer messages wrap into two reserved lines. **Details / F1** opens the full status and controls; scroll, Page Up/Down, Home or End reads the remaining text. Escape returns to the previous IIM view. Ellipses identify shortened labels.
- The header offers collapse, preferred side, and color controls. Preferences and favorites are saved in `config/iim-client.json`; the accent also accepts a custom hex color there.

Only a bounded page of item icons is rendered. There is no all-model rendering or sprite-generation pass.

## Safe layout behavior

IIM measures the current GUI-scaled viewport and known occupied rectangles again when the layout changes. It uses a full or compact side panel only when the space is certified. It can coordinate movement of the entire panel for the exact simple vanilla chest, hopper, shulker-box and dispenser screen classes, with conservative widget checks. Recipe-book screens and unknown custom screens are not blindly translated.

Those four vanilla renderers independently center their background texture. A narrow client-only hook aligns their background blits with the native slot/label/input origin during an owned placement. An unexpected origin disables docking for that screen instance. Unknown subclasses receive no transform.

The dedicated recipe view is an opaque IIM layer over the **same installed container screen**. It does not call the parent screen's `removed()`, close the menu, reopen it, or reset its context. Escape restores the original view. At extremely small sizes IIM explains that a larger viewport is needed instead of stacking conflicting hit targets.

The inspected Storage Plus source owns a separate layout/grid and retires its session during screen cleanup. IIM therefore uses the dedicated view there. Storage Plus is recognized for this conservative fallback; its whole-panel shifting and the actual installed client have not been claimed as verified.

When EMI, JEI or REI is also installed, IIM defaults to the dedicated view and Alt+R because its side space cannot be certified without cooperation. Existing viewers are not removed or reconfigured. The exact public Storage/EMI fixture has its own [packaged verification record](docs/PACKAGED_VERIFICATION.md); this does not establish compatibility for every overlay combination.

## Recipe authority and coverage

IIM builds its catalog from the loaded server recipe manager, plus supported runtime brewing registries. It does not repopulate a disabled recipe from packaged JSON or a persistent recipe list. Snapshots have a generation and content hash; a reconnect must confirm authority before cached recipe metadata becomes live. Reload invalidates old generations, including pending fill requests.

The built-in representations include ordinary crafting, furnace/blast-furnace/smoker/campfire recipes, stonecutting, smithing examples, vanilla potion/container brewing, simple NeoForge brewing recipes, and the audited **Cobblemon 1.8.4 `cobblemon:brewing_stand`** type. Dynamic/special outputs and unrecognized mechanics are labeled read-only or unsupported. Ingredient alternatives can be capped for display without changing server matching rules.

Cobblemon vitamins are read from that custom type's actual loaded bottle, input and result data. The hosted integration fixture checks **PP Up + Kelpsy Berry → Protein** in an actual ticking brewing stand and against the IIM catalog. The test is a required assertion when the exact Cobblemon fixture is enabled; merely reading JSON is not considered a pass.

Without IIM on the server, the client can show supported Minecraft-synchronized recipes in read-only mode. Server filling, additional authoritative brewing data, and the Item Guide need IIM server support.

## Inventory-safe filling

Initial automatic fill support is deliberately limited to exact vanilla **2×2 player crafting and 3×3 crafting-table menus**, using ordinary shaped/shapeless recipes. The server validates the current menu ID, catalog generation, recipe presence/unlock, ingredient matching, dimensions and player state. It requires an empty crafting grid, result and cursor, and refuses ambiguous modified ingredient stacks. Missing ingredients are reported.

Minecraft's native recipe-placement handler performs the actual movement. IIM does not create ingredients, take the output, implement a give command, or mutate arbitrary modded slots. Brewing and other workstations remain manual transfer. See [server recipe details](docs/SERVER_RECIPES.md) for the precise limits.

## Player Item Guide

The Item Guide is part of this JAR. It reads active recipe outputs and discoverable chest/entity loot data from the running server. It has no rule-editing controls and no required connection to the separate admin Loot and Recipe Manager.

Server configuration is under `[itemGuide]` in the generated IIM SERVER config. It controls enablement, minimum permission level, public namespaces, denied source IDs and index limits. Vanilla and Cobblemon namespaces are the initial loot allow list; other namespaces require server opt-in. Nested references are subject to the same disclosure checks. Optional integrations can supply additional known sources and per-player visibility decisions.

Conditions, functions, nested tables, tags and active global loot modifiers affect what can be established. A table containing an item is not a guarantee that a chest or mob will give it. Unknown/custom modifiers and scripted systems are explicitly reported as incomplete or uncertain; IIM does not invent drop probabilities. A disabled crafting recipe stays out even if a loot source remains. A hidden source is not reclassified as proof of no source.

## Extension points

Ordinary integrations can call the public APIs from their existing mod; a separate IIM addon is not required:

- `RecipeDisplayProviders`: convert supported custom recipe types or enumerate supplemental runtime recipe data. Providers must honor active server rules and perform bounded work.
- `client.api.ScreenSpaces`: reserve screen areas or register an exact screen adapter. Repositioning is opt-in and must move rendering, widgets, slots, tooltips and input together, with restoration.
- `guide.ItemGuideProviders`: contribute discoverable item sources and enforce extra per-player source visibility. This is a read-only information API, not a rule editor.

## Build and verification

The authorized build/test path is the **IIM test build** GitHub Actions workflow on `iim/**`, using the repository's free standard Ubuntu hosted runner, Java 21 and Gradle 9.2.1. The workflow is restricted to a public repository and has read-only repository permissions. There is no publish/release/deploy task.

It runs Java compilation, JUnit geometry/ingredient-assignment checks, and a real Minecraft GameTest server with the exact reference Cobblemon/KotlinForForge runtime. A separate test-only visual harness runs an actual Minecraft client under software OpenGL against a temporary loopback server on the same hosted runner. That baseline includes NeoForge and IIM, not the full Unyielding pack. It captures original framebuffer screenshots of named UI scenarios and records their actual dimensions, GUI scale, commit, run and candidate JAR identity.

Native chest background pixels are compared against the original collapsed capture at shifted positions and at the changed GUI scale; a real slot click checks input alignment separately. The same baseline client then checks actual server/client reload and disconnect/reconnect behavior without adding screenshots. See [visual evidence and its boundaries](docs/VISUAL_EVIDENCE.md), including the earlier green run whose automated assertions missed a background-alignment defect found during image inspection.

Both fixture source sets are **excluded from the IIM JAR**. A successful run uploads the exact test JAR, SHA-256, commit ID and run URL. The single named `IIM-evidence-<commit>` artifact consolidates original visual captures, their scenario manifest, renderer details, JUnit results and headless logs. The vitamin, fill and pack-rule GameTests are headless and have **no screenshots**; images from the separate baseline visual harness are not proof of those tests or of full-pack compatibility. Artifacts expire after seven days.

No local compilation, tests, game launch, live/TEST installation, default-branch merge or release is part of this work. Consult the specific Actions run before claiming tests passed. Full-pack client startup/rejoin/search measurements, actual Storage Plus interaction, fullscreen/resize/GUI scales and viewer coexistence require client runtime verification and must not be inferred from compilation or headless GameTests.

## Ownership

The implementation and geometric UI icon are original. No other viewer's code, art or assets are bundled. The repository had no license; this test implementation retains **All Rights Reserved** pending Anya's chosen license. Third-party fixtures are fetched as test dependencies only and are not distributed in the IIM artifact.
