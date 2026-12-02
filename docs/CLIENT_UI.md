# Client interface and integration contract

## Opening and navigating

IIM starts collapsed on each newly opened container. Its original branching-card icon and **Show Recipes** button appear only where IIM can establish a free region. The default button color is pastel violet. The palette button cycles four colors; `config/iim-client.json` accepts any six-digit `#RRGGBB` value in `buttonColor`.

**Alt+R** opens or collapses IIM while a container is open. The binding can be changed in Minecraft's Controls menu. It is also the opener for an unknown custom screen, an extremely constrained layout, or a pack with another recipe viewer still installed.

| Control | Result |
| --- | --- |
| Search | Item names and registry IDs; `@cobblemon` filters the namespace. |
| Category row | Cycle All, Favorites, Blocks, Food, Equipment, Other. Right click cycles backward. |
| Left click an item | Recipes producing that item, from the current server data. |
| Right click an item | Recipes using that item. |
| Middle click / F | Toggle a favorite for that registry item ID. |
| R / U | Recipes / uses for the hovered or keyboard-selected item. |
| Get / G | **How to get this item**, the permission-filtered Item Guide. |
| Tab / Ctrl+F | Switch search/grid focus or focus search. |
| Arrows / Page Up / Page Down / Enter | Navigate the grid and open a keyboard-selected item. |
| Mouse wheel / footer arrows | Change item, recipe or guide pages. |
| Details / F1 | Read the full footer status and controls in a scrollable view. |
| Home / End / Page Up / Page Down in details | Navigate the complete text. Escape/F1 returns to the previous view. |
| `[]` | Toggle the larger dedicated recipe view and safe docking. |
| `<>` | Prefer the opposite side, where it fits safely. |
| `x` / Escape / Alt+R | Collapse and return to the same underlying menu. |

The Item Guide has its own source filter, including `@namespace`, source IDs, recipe/chest/mob kinds, source text and uncertainty labels. It does not assert that an item is unobtainable when the server exposes no known sources. Disabled, permission-denied, loading and unavailable states are distinct. Active guide responses are refreshed periodically and invalidated on recipe changes; the server also invalidates subscribed results on its reload/config change paths.

The item grid renders at most 80 visible icons, never every item model during indexing. A search result footer tooltip reports measured search-compute time and request-to-first-paint time. The runtime log records item-metadata wall time, active capture time and maximum observed slice; it never logs the search query.

The footer reserves two text lines beside its Details button, retaining the established pagination and recipe-fill hitboxes. Long labels and abbreviated footer text use a visible ellipsis. The full server notice remains available in Details without relying on an oversized hover tooltip. Wrapped footer/details lines are cached by content and width and invalidated on resource/language changes; only visible rows are drawn.

Details identifies its text as **Status when opened** and keeps that complete text stable while the underlying guide refreshes. Resizing rewraps the same notice. Close and reopen Details to read an updated status; returning to the guide uses its current server response.

A narrow client keyboard hook claims IIM-owned keys and characters at native callback entry before early overlay handlers. This complements the existing ScreenEvent and raw mouse handling without an EMI dependency. The native Storage/EMI editor is left intact, so returning can restore keyboard ownership without replacing the screen. Cancellation clears owned release bookkeeping to avoid leaving a key held. The hook explicitly leaves configurable global fullscreen/screenshot bindings and narrator/debug handling to vanilla. The recorded focused fixture establishes the tested paths, not arbitrary custom mappings or all overlay combinations.

The initial item browser indexes each registered item's default stack, not every creative-tab or component/NBT variant. Recipe cards retain the actual server-supplied ingredient/output stacks. Recipes and uses are grouped by registry item ID, so items such as potion variants share an item-level list; inspect the displayed stack tooltips and ingredient notes for the exact variant. Filling still relies on the server's exact ingredient rules.

## Layout guarantees and boundaries

The pure `LayoutPlanner` tries available full-width space, then compact space, then an explicitly permitted complete host move. It falls back to the dedicated view if it cannot establish a safe fit. Preferred side is a preference, not permission to cover a control. Geometry is reevaluated on open/click, screen initialization and viewport/layout changes, including resize and GUI-scale/fullscreen reinitialization.

The separate view is a centered card, capped at 392 x 360 GUI pixels. It reserves at least one eighth of the viewport on each side, plus top/bottom margins; at the verified compact target it is 252 x 230 inside a 334 x 250 GUI viewport. It draws no full-screen background, dim pass or blur. Item search, recipes/uses, How to get, full Details and the toolbar all use this same local opaque backing so their text remains readable while the actual live world stays visible around them. External viewers may still draw their own overlays in the margins. Those margins remain modal input space while IIM is open: seeing the world does not permit accidental clicks into the hidden native inventory.

IIM's own in-game configuration surfaces are its existing palette, safe-side preference and separate-view toolbar buttons. There is no registered standalone IIM configuration screen. Additional local preferences are stored in `config/iim-client.json`; the key binding uses Minecraft's Controls screen, and server disclosure settings use the server TOML configuration. The bounded-view change does not modify vanilla, Storage or other mods' screens, or server permissions.

Known vanilla backgrounds, visible out-of-panel widgets, the potential native recipe-book footprint and inventory-effect space are reserved. The default integration assumes **no free side region** when EMI, JEI or REI is installed. This permits the initial IIM test to coexist conservatively without removing those mods; it is not a claim that arbitrary third-party overlay/input hooks have been runtime-tested.

Complete host movement is implemented only for the exact vanilla `ContainerScreen`, `HopperScreen`, `ShulkerBoxScreen` and `DispenserScreen` classes when no foreign child controllers have been attached. Their native `leftPos` drives relative slots, labels, hover checks and click targets. Their background renderers independently calculate a centered origin, so a client-only mixin changes the background blit's X argument to the same certified placement. It applies only while that exact native adapter owns a placement; unknown subclasses and integration-supplied adapters receive no such transform. An unexpected background origin invalidates the placement and selects the dedicated view. Original placement is restored on collapse; native reinitialization is recognized so stale positions are not reapplied after resize.

The hosted visual harness compares empty chest-slot borders and opaque panel pixels at the moved origin with the actual collapsed chest framebuffer, in addition to clicking the moved native slot. This guards against the specific failure where slot/input alignment succeeds while the background texture remains centered.

The other known vanilla screens can dock in existing confirmed space but are not automatically repositioned. In particular, recipe-book screens are not moved by setting only their inventory origin.

### Anya Storage / Storage Plus

The inspected Storage Plus source has the exact screen class `dev.anya.storage.Client$Screen`. It reflows a private `StorageGrid.Layout` every render/tick/click and performs custom scaled hit testing. Its `removed()` method retires the screen/session and clears client interior state.

IIM therefore uses a bounded modal card **inside the existing screen instance**. It does not call `Minecraft.setScreen`, the parent screen's `removed()`, `onClose()`, or any menu-close packet to open/return from the recipe view. Search, scroll and the server menu remain owned by Storage Plus. IIM cancels the parent's drawing/input while its dedicated view is active and renders its local card after normal screen overlay handlers, leaving the live world outside it uncovered by IIM.

This is an explicit compatibility fallback, not a claim of Storage Plus automatic repositioning. A complete Storage Plus adapter remains a later opt-in integration that must coordinate its actual layout and hit testing.

Unknown screens use the same lifecycle-preserving fallback. If no safe opener region is known, they use the configurable key rather than receiving an arbitrary button over their controls. At extremely small view sizes, IIM keeps Back/collapse accessible and explains when a full recipe grid cannot fit. It does not rearrange a shaped recipe into a different pattern to fit a narrow drawer.

## Server authority and filling

Live recipes clear on disconnect and reload invalidation. Cached display snapshots are reused only after the current server confirms their generation and content hash; cache scope also includes server identity. Resource/language changes invalidate metadata caches. Registry item-name indexing remains reusable across ordinary rejoins in the same game process.

Filling sends only a recipe ID, menu ID and confirmed catalog generation. It never sends desired ItemStacks or client inventory deltas. The server verifies the current recipe and handles the native recipe-book placement. The client exposes filling only for supported exact vanilla player/table crafting menus and a current authoritative catalog. Result, cursor and crafting-grid contents must be empty and the recipe must be unlocked. Other workstations show Manual transfer. Clear server feedback includes missing ingredients or the reason filling was refused.

Without the IIM server protocol, the client incrementally describes the recipes Minecraft actually synced, with a read-only status. Extra server brewing and automatic fill require the server protocol. Examples for unsupported or dynamic recipes are labeled and are never offered as automatic fills.

## Built-in extension points

`dev.anya.iim.client.api.ScreenSpaces` is a client-side API shipped in the same JAR:

- `register(exactScreenClass, adapter)` supplies certified natural bounds and, optionally, a complete placement transaction.
- `reserve(screen -> rectangles)` reserves regions occupied by another integration.
- `Adapter.measure` must describe the natural unshifted bounds covering all controls.
- `Adapter.place` must move rendering, slots, widgets, tooltip coordinates and every input target together, without replacing or closing the menu.
- `Adapter.restore` must restore geometry while preserving the screen's search, focus and scroll context.

An integration should live in the owning mod where practical. Merely setting an unknown screen's `leftPos` or moving its texture is not a valid adapter. Failure to measure or place safely falls back to the dedicated view.

Recipe-display and Item Guide provider APIs are separate common/server APIs; their contracts are documented with their source. Loading the dedicated server does not load the client UI entry point.

## Verification boundaries

Pure geometry tests and hosted compilation cover the checks listed by the final Actions run. They do not establish full-pack screen compatibility, FPS, input alignment or live ingredient behavior.

The exact packaged `65ec65c120cf` candidate passed the focused world-visibility check in [run 46942175348](https://github.com/WeepingAngeIs/zIntelligent-Interface-Manager/actions/runs/46942175348): actual approved Storage Plus/EMI fixture, item/recipe/Guide/Details and appearance controls at normal and compact sizes, native input, retained Alt+R searches, open resize and native return. The complete scope and original captures are recorded in [PACKAGED_VERIFICATION.md](PACKAGED_VERIFICATION.md). Earlier fill, Protein, source-rule, focus and performance evidence retains its original candidate/run identity.

This does not complete the broader runtime matrix: other Storage Plus views (backpack/permissions), arbitrary custom menus and overlay combinations, every GUI scale/fullscreen transition, controller navigation, all cursor/drag cases, reconnect/resource/datapack combinations, or startup/rejoin/search measurements in the complete pack. No installed viewer or existing player world was changed.

## API evidence used

- NeoForge 1.21.1 [`ScreenEvent`](https://github.com/NeoForged/NeoForge/blob/1.21.1/src/main/java/net/neoforged/neoforge/client/event/ScreenEvent.java): cancellable input/render lifecycle.
- NeoForge 1.21.1 [`ClientHooks.drawScreenInternal`](https://github.com/NeoForged/NeoForge/blob/1.21.1/src/main/java/net/neoforged/neoforge/client/ClientHooks.java): Render.Post still fires when Render.Pre is cancelled.
- NeoForge 1.21.1 [`AbstractContainerScreen` patch](https://github.com/NeoForged/NeoForge/blob/1.21.1/patches/net/minecraft/client/gui/screens/inventory/AbstractContainerScreen.java.patch): public panel bounds/slot access and native coordinate usage.
- NeoForge 1.21.1 [`RecipesUpdatedEvent`](https://github.com/NeoForged/NeoForge/blob/1.21.1/src/main/java/net/neoforged/neoforge/client/event/RecipesUpdatedEvent.java): server recipe synchronization notification.
- NeoForge 1.21.1 [key-mapping documentation](https://docs.neoforged.net/docs/1.21.1/misc/keymappings/): GUI key handling through ScreenEvent.

