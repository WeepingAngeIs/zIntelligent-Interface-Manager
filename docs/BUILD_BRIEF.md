# Intelligent Interface Manager — authorized build scope

Target: Minecraft 1.21.1, NeoForge, Cobblemon Unyielding. Repository: `WeepingAngeIs/zIntelligent-Interface-Manager`.

IIM is an original standalone item and recipe viewer. It must not require EMI, JEI or REI. The first deliverable is a test JAR from an isolated branch and a free standard hosted GitHub Actions run. Do not merge the default branch, release, publish, install in live/TEST, change a world, use paid runners, or build/test locally during this task.

## Required behavior

- Fast item search, categories, recipes, uses, favorites, and server-validated recipe filling for supported menus with missing-ingredient feedback.
- Recipes are derived from the actual server-authoritative recipe set. Disabled recipes must not be reintroduced by bundled data or an old cache.
- Cobblemon vitamin brewing and supported brewing use actual runtime inputs/outputs. Verify an affected vitamin in a real in-game brewing stand in hosted tests.
- Built-in integrations plus documented recipe-provider and screen-area extension points. Do not present unsupported special/dynamic types as completely supported.
- A small custom-colored original-icon Show Recipes button, collapsed initially, user-selectable preferred side, safe layout recomputation on click/menu/viewport/fullscreen/GUI-scale changes.
- Dock only in confirmed free space. Reposition an entire screen only through a coordinated adapter that preserves slots, widgets, tooltips and input. Storage Plus is a priority for audit. Use compact layout when possible and a dedicated recipe view retaining the player's menu context otherwise.
- Incremental metadata/catalog work and bounded rendering. Invalidate on relevant actual changes; preserve safe reusable metadata across rejoin. No render-all-items warmup.
- Audit viewer-dependent integrations, including CobbleDex and the new recipe/loot tools when available, before any removal recommendation. Do not remove viewers.

## Evidence and acceptance

Keep reference archive versions and hashes separate from current runtime claims. Report which checks ran and which did not: full-pack startup/rejoin/search responsiveness; Storage Plus and unknown screens; small viewport, GUI scale, fullscreen/resize and input alignment; vanilla/modded recipes; vitamin brewing; inventory-safe fill; reload/reconnect.

A compilation result is not proof of GUI behavior or full-pack compatibility. A minimal NeoForge/Cobblemon GameTest is not a full-pack client playtest.

## Approved addition: player Item Guide in the same JAR

Provide a searchable "How to get this item" view from item search and recipes/uses. Show active crafting, chest loot, and mob-drop sources derived from the effective server rules where discoverable and permitted. A disabled recipe must not be presented as craftable even when an active loot source still exists. Distinguish unknown/scripted/unsupported sources from no discovered sources. Enforce server visibility and permissions before transmitting data. Keep incremental indexing, safe responsive layout and bounded queries. The separate Loot and Recipe Manager stays the admin editor; IIM has no required dependency on it. Verify a real enabled source and a disabled recipe when reference data is available.
