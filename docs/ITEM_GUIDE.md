# Item Guide: runtime data, disclosure and extension contract

The player **How to get this item** view is part of IIM. It queries a shared server index of active recipe outputs and discoverable public loot-table candidates. It does not edit recipes, execute give commands or depend on the separate Loot and Recipe Manager.

## Evidence language

The guide distinguishes these facts:

- **Loaded recipe:** this server currently registered the recipe. A custom recipe's published result may still be an example; the source detail retains the catalog's limitation and workstation instructions.
- **Conditional table entry:** the loaded table contains a candidate path for the item. Contextual conditions, rolls, functions and selection rules still apply.
- **Final availability unknown:** a table candidate exists, but active global modifiers may remove or rewrite it, or the effective modifier manager could not be inspected.
- **No known visible sources:** the permitted, supported index found none. Hidden rules, scripts, unsupported mechanics and index limits may still provide a source. It never says the item is unobtainable.

Relative entry weights are presented as relative weights, not a percent chance. The index never rolls a table to estimate probabilities and never invents a player or loot context.

## Authority and caching

Recipe evidence comes from `ServerCatalog.currentRecipes` only after that shared catalog is ready. Loot comes from `server.reloadableRegistries()` and `LootTable.DIRECT_CODEC`; raw disabled datapack files are not read to populate the view. This respects the current loaded table object, including changes applied before it becomes the effective runtime table.

The service creates one snapshot per server recipe/datapack/config generation, shared by all players. It yields between tables, caps table/association counts, caches tag membership during the build, and maintains a direct item-to-sources index for requests. It does not traverse every loot table for every selected item or every login. Reconnecting to an unchanged server reuses the server snapshot.

The cooperative scan budget is two milliseconds and at most 32 small steps per server tick, with at most one table serialization or table traversal in a tick. All traversals, including conditions, functions, number providers and tag emissions, share a 2,048-node and 12-level limit. A table emits at most 1,024 candidates and item tags expose at most 256 members. Retained encoded table data has a conservative 128 KiB per-table and 8 MiB total JSON size bound. A third-party codec call cannot be preempted, so this is not a hard maximum on a pathological serializer's execution time or its temporary allocations. The implementation reports incomplete coverage when a limit, unsupported rule or codec failure prevents discovery. Full-pack timing has to be measured independently.

Global modifiers are inspected once per rebuild through the exact NeoForge 1.21.1 `NeoForgeEventHandler.getLootModifierManager` accessor and `LootModifierManager.getAllLootMods()`. The first method is package-private, so the pinned-version adapter uses a guarded read-only reflective lookup. Failure returns an unknown status. It does not disable, run, mutate, reconstruct or guess the modifiers.

Actual datapack synchronization invalidates the guide; player-only sync does not rebuild it. Recipe generation changes also invalidate it. Server config changes are detected within 20 ticks. Known viewers are sent an empty loading generation so they cannot retain old evidence as current. The client clears recipe/guide state on disconnect and recipe sync, and refreshes an open guide periodically to pick up per-player visibility changes.

## Server disclosure controls

The generated IIM SERVER config contains `[itemGuide]`:

| Setting | Default | Meaning |
|---|---|---|
| `enabled` | `true` | Allow the service |
| `minimumPermissionLevel` | `0` | Vanilla permission level required on every page |
| `publicNamespaces` | `minecraft`, `cobblemon` | Allowed loot-table and optional source-provider namespaces |
| `deniedSourceIds` | Empty | Recipe/table/source identities never disclosed, including dependencies |
| `maximumTables` | `16384` | Bound the shared loaded-table inspection |
| `maximumSources` | `100000` | Bound retained item/source associations |

Built-in loot roots are additionally restricted to `chests/` and `entities/` paths and the corresponding chest/entity table type. Nested references must remain within the built-in public-table rule and deny list. A matching namespace alone is not a claim that all custom content is public; server owners should deny sensitive IDs and can narrow or disable the service.

Recipes already synchronized through the server recipe catalog are listed regardless of the loot namespace allow list, while still respecting source denials and added visibility rules. Custom source providers are trusted server code and must only describe discoverable information; their source and dependency namespaces remain subject to the server allow list.

Every request and later page rechecks enablement, minimum permission, source/dependency denials, namespace policy and all registered per-player visibility rules. A failing visibility callback denies disclosure. The server never trusts a client-supplied namespace or cached permission decision.

Network requests contain an item registry ID, page and generation. Lists are bounded to 12 sources per response and 512 sources per item; strings have explicit lengths. Requests coalesce to one pending request per player and response work is bounded per tick. Visibility callbacks must be bounded and side-effect-free. Invalid/stale generations return the current first page. No stack inventory or world edit is part of this protocol.

## Public provider API

An existing mod can integrate directly through `dev.anya.iim.guide.ItemGuideProviders`:

```java
ItemGuideProviders.register(server -> lazyEffectiveSources(server));
ItemGuideProviders.registerVisibility((player, item, source) ->
    serverPolicyAllows(player, item, source));
```

`Provider.open(MinecraftServer)` returns a lazy `Iterator<Contribution>` once per rebuild. A contribution contains the target item ID, `GuideSource`, and source dependency IDs. `GuideSource` has `kind`, `sourceId`, `title`, `detail` and `certainty` strings. Prefer the standard `recipe`, `chest` and `mob` kinds when appropriate. Each iterator step must be bounded, must reflect effective server rules, and must label conditional/example evidence honestly. Do not scan all items against every possible recipe, evaluate random drops, read private data merely because it exists, or return resource files that a disabling rule removed.

`Visibility.mayView(ServerPlayer, ResourceLocation, GuideSource)` is a restriction: **all** registered callbacks must approve. It runs per response. Providers changing effective rules without a normal datapack/recipe reload must call `ItemGuideService.invalidate(server)`.

`ItemGuideService.knownSources` is a server-only diagnostic method used by hosted GameTests; it does not perform player authorization and is not the network response API. Player-facing integrations must retain the authorized request path.

## Hosted checks and remaining limitations

The dedicated `iim_test` source set includes an enabled chest table, a false-conditioned chest table, a private-namespace chest table and a false-conditioned recipe. `GuideGameTests` waits for the real shared index, then checks the enabled source, vanilla evoker/totem table evidence, and the absence of disabled/private entries. The fixtures are not packaged into the production JAR. These assertions are only marked passed by the actual Actions result.

Additional hosted parser regressions cover unreachable alternatives, failed sequences, ambiguous function order/counts, large condition arrays and bounded tag expansion. Unsupported function composition produces incomplete coverage instead of a guessed item identity.

This verifies generic effective-table discovery and the specified exclusions. It does not verify final drop chances under every pack modifier, per-player permission integrations, all custom rule types, Pokémon battle drops, or graphical behavior in the installed pack. Unsupported transformations, nested private references and custom engines remain explicit coverage gaps until their runtime adapters are implemented and checked.
