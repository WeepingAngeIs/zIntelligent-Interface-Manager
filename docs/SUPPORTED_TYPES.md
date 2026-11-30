# Supported types and honest boundaries

This describes the implementation's intended scope. The exact hosted Actions run is the source of truth for compilation and executed test results. It is not a statement that every row has been exercised in the full pack.

## Recipe displays

The item search index contains registry default stacks. Creative-tab variants, component variants and viewer-added Pokémon/species entries are not exhaustively enumerated. Recipe displays can retain component-bearing input/output examples without implying those variants all appear as separate search-grid entries.

| Type or family | Source of authority | Display | Automatic fill |
|---|---|---|---|
| Ordinary shaped and shapeless crafting | Loaded server `RecipeManager` | Actual ingredients, alternatives, shape and fixed result | Exact vanilla player 2×2 and crafting-table 3×3 menus, subject to server validation |
| Smelting, blasting, smoking, campfire cooking | Loaded server `RecipeManager` | Ingredient/result | Manual |
| Stonecutting | Loaded server `RecipeManager` | Ingredient/result | Manual |
| Smithing transform and trim | Loaded recipe codec (`template`, `base`, `addition`) and result API | Read-only examples; result components can depend on the actual base | Manual |
| Vanilla potion and container brewing | Active `server.potionBrewing()` lists; each candidate checked with runtime `isInput`/`hasMix`/`mix` | Bottle components and active resulting stack | Manual |
| Exact NeoForge `BrewingRecipe` | Registered input/reagent examples and active runtime mix result | Bounded input enumeration | Manual |
| Cobblemon 1.8.4 `cobblemon:brewing_stand` | Actual loaded registered codec's `bottle` and `input`, plus `getResultItem` | Built in, including the audited vitamin family | Manual |
| Other custom `IBrewingRecipe` implementations | Registered object, but no general enumerable input contract | Explicit unsupported placeholder unless a provider exists | Unsupported |
| Special/dynamic/custom recipe types | Loaded recipe's public example data | Read-only, incomplete-context warning; no fixed output where none is available | Unsupported unless a future menu adapter is independently validated |
| Cobblemon cooking pot, berry mutation, Pokémon-specific mechanics | Requires dedicated runtime providers | No complete built-in representation claimed | Unsupported |
| Trading, worldgen, ore distribution, effects/enchanting explanations, addon-only categories | Requires dedicated data/API | Not a replacement for the audited viewer integrations | Unsupported |

Ingredient examples and registry enumeration have limits; truncation is described. An example stack is not a replacement for a custom ingredient predicate. Server crafting matching remains native and authoritative.

Unknown types are not discarded silently into an apparently complete catalog. A read-only/example entry may remain where its public data is useful, but its note explicitly identifies incomplete or unsupported logic. The Item Guide repeats those limitations for recipe examples.

## Item Guide evidence

| Source/rule | Treatment |
|---|---|
| Active fixed-output recipes | Indexed from the shared server catalog; disabled/removed resources are not independently loaded |
| Public chest/entity tables | Loaded runtime `LootTable` encoded through its codec; namespace, path, type and server policy checked |
| Item entries | Indexed as conditional table evidence; final outcome is not guaranteed |
| Item tags | Current loaded tag membership, bounded expansion |
| Nested table references | Followed within the disclosure policy; cycles, missing/private references and depth/size limits mark incomplete coverage |
| Alternatives, group and sequence entries | Candidate membership, with selection-rule caveat |
| Contextual conditions | Described, not evaluated against an invented player/world context |
| Certainly zero rolls/weight or supported certainly false conditions | Do not advertise the impossible path; certainly successful alternatives stop unreachable fallback entries |
| Known identity-preserving loot functions | Retain the candidate with function/context caveats |
| Supported unconditional `set_item` | Track replacement item identity in function order |
| Conditional/mixed identity changes, enchanting plain books, ambiguous zero-count function composition, unknown/custom item-changing functions and dynamic entries | Omit unsupported identity guesses and mark incomplete coverage |
| Active global loot modifiers | Inspect the effective registered modifier collection. Presence or inspection failure labels final availability unknown; no random execution or guessed output |
| Pokémon battle/species drops, scripts, quests, custom loot engines, world placement, fishing, trades | Need source providers; absence from the guide is not proof of unobtainability |

By default only `minecraft` and `cobblemon` loot/provider namespaces are allowed. Root tables must use the `chests/` or `entities/` path and matching chest/entity context type. The config may further restrict source IDs or all access. Integrations may apply additional per-player visibility; those checks run on every page. Users cannot widen server disclosure by changing a client setting.

## Screen behavior

| Screen case | Behavior |
|---|---|
| Exact simple vanilla chest/hopper/shulker/dispenser and confirmed empty side space | Full or compact dock; exact conservative adapter plus scoped background-blit origin hook; native slots/labels/input share that origin |
| Other known screen with certified occupied areas | Dock only when those reservations leave a confirmed fit |
| Recipe-book screens or uncertain overlays | Conservative reservations/fallback, no arbitrary whole-screen movement |
| Anya Storage / Storage Plus | Dedicated view preserving installed screen lifecycle; no unverified grid translation |
| Unknown/custom menus, conflicting viewers, insufficient viewport | Dedicated recipe layer and return to the same underlying menu; no universal repositioning claim |
| Extremely small viewport | Explain insufficient room rather than create overlapping click targets |

The safe-area/provider API allows an existing integration to cooperate directly. It is not permission to assume an unfamiliar screen obeys vanilla positioning fields. Actual graphical acceptance checks remain separate from pure layout calculations and headless server tests.
