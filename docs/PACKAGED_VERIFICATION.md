# Exact packaged IIM integration verification

The current candidate is pinned in `packaged-verification/candidate.json`: production commit, original build run, artifact names, filename, SHA-256 and byte size. Every packaged verification downloads that exact emitted JAR. It does not rebuild or replace it with source-set output.

The independent `packaged-verification` Gradle project compiles only a test probe. IIM is a compile-only dependency for that probe and is copied, unmodified, into disposable client/server `mods` directories. Runtime checks verify the actual owning file, hash, class code source and absence of duplicate IIM classes. The fixture uses a development launcher; this is separate from the packaged mod being tested and is not a complete production-launcher certification.

## Runtime and user entry point

The target is Minecraft 1.21.1, NeoForge 21.1.249 and Java 21. `packaged-verification/dependencies.json` pins public artifacts for actual Anya Storage Plus 0.3.0-beta.9-camera, EMI 1.1.24, JEI 19.56.0.441, Accessories/owo, Cobblemon 1.8.4 and KotlinForForge. Every dependency is checked by SHA-256 and size. Dependency binaries are used only for testing and are excluded from delivered evidence and the IIM JAR.

A standard free GitHub-hosted Ubuntu runner starts a real rendered client under Xvfb/software OpenGL and a fresh dedicated loopback server. Native OS keyboard/mouse input reaches Minecraft's GLFW callbacks. The probe uses IIM's unchanged Alt+R binding, actual item/search/guide/fill controls, and actual Storage and EMI widgets. Fixture commands create controlled inventory/menu state; they do not replace the UI under test or simulate the Protein result.

The test covers normal and compact Storage layouts, context preservation, actual EMI search input before/after IIM, native crafting fill, normal-click Protein brewing, and a visible enabled Item Guide source contrasted with the supplied disabled Pasture recipe reference. A vanilla mock is not Storage evidence. IIM uses its dedicated-view fallback with this Storage/viewer fixture; it does not reposition the complete Storage panel.

The Pasture restriction is a test-only copy of the supplied rule, not a claim about today's live server configuration. The fixture uses a fresh generated world and invented player identity. No private recordings, existing player data, live or Windows TEST files, or soundtrack assets are used.

## Observed failures and correction

The original candidate was built at `235d24915758adada01078f52fe79302629463ba`, filename `intelligent-interface-manager-1.21.1-0.1.0-test.235d24915758.jar`, SHA-256 `7215c25a776d0dc8f24f1fe0576a2297b69350ac4fcc93466cb8c3cb4a5a919d` (165,442 bytes), in [run 46523570591](https://github.com/WeepingAngeIs/zIntelligent-Interface-Manager/actions/runs/46523570591).

[Run 46809789741](https://github.com/WeepingAngeIs/zIntelligent-Interface-Manager/actions/runs/46809789741), verification commit `26d95ad1b013b9b77899e49c96c78f9f9ef4dbeb`, loaded that exact JAR and the pinned integrations. Storage normal/compact controls, EMI search, native fill and real Protein brewing checks passed, with ten original screenshots. The overall run remains partial/failed: a test-only sparse color-count heuristic rejected the enabled-source frame before saving it. The corrected helper saves original PNGs first and treats sparse palette size as diagnostic, not a rendering requirement.

The guide-only continuation [run 46811019464](https://github.com/WeepingAngeIs/zIntelligent-Interface-Manager/actions/runs/46811019464), verification commit `87427d2fa6c9e7e329ddb38240365c609e0a88e9`, exposed a real input conflict. With EMI's item list unfiltered, a physical click inside IIM's rendered Get control opened EMI's Birch Fence recipe screen. The original failure screenshot and input log are preserved. It was not a wrong test coordinate or a passed guide check.

The production correction at `76c2f1d480bf0196bf94b0f2f888e2486a9ee67a` handles IIM-owned mouse presses/releases through NeoForge's earlier `InputEvent.MouseButton.Pre` hook. EMI's mouse mixin runs before the later `ScreenEvent` dispatch, so a high-priority ScreenEvent listener alone was insufficient. The correction shares IIM's existing click logic, preserves normal controls outside IIM ownership, adds no EMI dependency, and does not replace/close the parent Storage screen.

The subsequent packaged regression explicitly clears EMI search through its real field before opening IIM, validates the Get click against the rendered hitbox, and checks that the native screen/menu/lifecycle and unfiltered EMI state remain intact throughout the guide scenarios. This changes the production candidate, so historical input successes cannot substitute for the new JAR's affected rendered checks.

## Evidence and acceptance

The workflow emits one `IIM-packaged-evidence-<verification commit>` artifact. It contains:

- `packaged/`: current original framebuffer captures, native input log, exact runtime identities, dependency pins, scenario results and client/server logs.
- `source-build-<production commit prefix>/`: results and separate baseline visual captures already produced when the pinned candidate was built. Headless results have no screenshots. Baseline vanilla/custom-fixture images are not Storage/EMI integration evidence.
- `historical-packaged-26d95ad1b013/` and `historical-packaged-87427d2fa6c9/`: the unchanged earlier evidence, including failed outcomes and the actual input-failure frame. These are historical, not current-candidate coverage.

The top-level manifest distinguishes production commit, verification commit, original build run, current rendered run and each historical run. It checks current client/server/dependency identities and all required current groups before reporting complete coverage. Capture records preserve original hash, dimensions, scenario and failure classification. Consult the emitted result before claiming success; this document records the procedure and observed earlier failures.

The general changed-candidate verification runs all targeted groups. `guide-only` remains a narrow diagnostic option; it cannot establish acceptance for a changed JAR. Completed jobs are not rerun merely to copy their evidence.

## Focused text and keyboard continuation

The `focus` scope addresses footer truncation and keyboard ownership without repeating the already green Protein brewing or recipe-fill checks. Its baseline pins the original `76c2f1d480bf` JAR. The subsequent candidate scope assembles a production JAR, uploads it, then downloads that exact artifact into the independent rendered fixture. Only the input probe is compiled in the fixture job.

`packaged-verification/focus.json` selects the baseline/candidate phase and pins the earlier evidence. The workflow permits this narrow continuation only when cumulative production changes are limited to the two client UI classes, their keyboard mixin and the client mixin list. The evidence collector compares every nonclient IIM class byte with the earlier green JAR before allowing unchanged server/recipe/fill/brewing evidence to be reused. A failed comparison prevents a green focused report. No existing UI screenshot is relabeled as a new candidate pass.

The actual native Storage search remains focused at compact scale before Alt+R. Physical typing inside IIM must leave that query intact; closing IIM must allow native typing without a new click. The same sequence exercises a pre-focused EMI search at normal scale. Separate R/U/G checks run over a known occupied EMI overlay position while IIM owns the view. The candidate adds full-text F1 navigation, a physical Details click, compact wrapping and End/Home/Escape navigation. Original frames and observations record query values, editor focus, native context, text bounds, complete text and scroll position.

The single `IIM-focus-evidence-<verification commit>` artifact contains current `packaged/` captures/logs, the baseline reproduction when configured, and unchanged earlier evidence under `reused-green-ad52b5bf4571/`. Earlier headless results retain their original run and have no screenshots. Focus runs do not execute headless, Protein, fill or source-validation scenarios; rendering an existing server guide is used to exercise its real long status text. Consult the manifest and original captures for pass/failure; merely defining these checks is not evidence that they passed.

[Baseline run 46833810415](https://github.com/WeepingAngeIs/zIntelligent-Interface-Manager/actions/runs/46833810415), harness commit `04df366d223f1a7de787142d3960080820639b85`, reproduced two failures against the unchanged `76c2f1d480bf` JAR: returning with Alt+R appended `r` to the focused Storage query (`ironr`), and a focused EMI search consumed the opener (`diamondr`, IIM still collapsed). Two original failure frames, the passing initial Storage-owned typing frame and R/U/G frame, and the native input trace are preserved. Inventory conservation passed; no Protein or fill scenario ran. The client correction claims keyboard dispatch earlier and consumes the pending character callback from an owned toggle even when that key has just collapsed IIM.

### Visual review of the focus pass

[Run 46836872011](https://github.com/WeepingAngeIs/zIntelligent-Interface-Manager/actions/runs/46836872011), candidate `a2621c48bafb00d5c7ed9789771baedaeea10ee8`, passed 33 recorded steps with nine original captures. Native Storage/EMI focus ownership, return typing, R/U/G, and fullscreen passed with the exact public fixture. All 46 nonclient production classes matched the earlier green recipe/fill/brewing candidate.

Image review found a narrower remaining text defect: the compact End capture contained a transient loading notice after the background guide refresh replaced the original notice. The green automated result is retained honestly with this limitation. The `text-only` continuation snapshots the completed notice for the reader, waits through an actual background guide revision for at least twelve seconds, checks that the exact complete text survives, reaches its end by keyboard, and rewraps it at normal scale. Earlier keyboard results are reused only after every IIM class outside RecipePanel matches byte-for-byte. Only the new text checks run; previous Protein/fill and focused-keyboard scenarios are not duplicated.

### Completed text continuation and pinned candidate

[Run 46838814107](https://github.com/WeepingAngeIs/zIntelligent-Interface-Manager/actions/runs/46838814107) passed all 13 steps in the rendered text-only continuation at production/verification commit `10b12be90d0bf7525a3990948fb8b8b7e136bb0a`. The exact tested JAR is `intelligent-interface-manager-1.21.1-0.1.0-test.10b12be90d0b.jar`, 170,418 bytes, SHA-256 `b73e302048bd27e99747cdc9d5a6bc4041e2f090c6da50754b8896681cfc5b4a`. Its immutable candidate is now pinned for reuse; no follow-up test run is required to record this result. Before any new production edit, restore `candidate_source` to `build` so the changed source cannot be mistaken for the pinned JAR.

The ready server notice stayed unchanged while the guide revision advanced from 7 to 19 over at least twelve seconds. At 1000 x 750 / GUI scale 3, Details wrapped to 24 lines and End reached scroll position 8 with 16 visible rows. At 1400 x 900 / scale 2, the same complete text rewrapped to 16 lines. The native Storage menu/session and inventory remained intact. All three original frames were visually reviewed. The reader sees "Status when opened" and can close/reopen Details for a newer status; background guide updates continue normally.

The single consolidated artifact is [IIM-focus-evidence-10b12be90d0bf7525a3990948fb8b8b7e136bb0a](https://github.com/WeepingAngeIs/zIntelligent-Interface-Manager/actions/runs/46838814107/artifacts/15582879395). It contains 60 original PNGs across this continuation and reused historical evidence, retaining every capture's original commit, JAR and run. The tested-JAR artifact is [IIM-focus-tested-46838814107](https://github.com/WeepingAngeIs/zIntelligent-Interface-Manager/actions/runs/46838814107/artifacts/15583429812).

| Original capture in the consolidated artifact | Tested production commit / run | Scope |
| --- | --- | --- |
| `packaged/text-01-compact-full-notice.png` | `10b12be90d0b` / `46838814107` | Ready notice opened with the physical Details button at compact scale. |
| `packaged/text-02-compact-end-after-refresh.png` | `10b12be90d0b` / `46838814107` | Final wrapped line remains accessible after a real background refresh. |
| `packaged/text-03-normal-snapshot-after-resize.png` | `10b12be90d0b` / `46838814107` | Same complete notice rewrapped after resize to normal scale. |
| `reused-focus-a2621c48bafb/packaged/focus-02-storage-focus-restored.png` | `a2621c48bafb` / `46836872011` | Native Storage search accepts `gold` after returning without another click. |
| `reused-focus-a2621c48bafb/packaged/focus-04-emi-focus-restored.png` | `a2621c48bafb` / `46836872011` | Native EMI query remains `diamond`; physical return typing produces the expected `diamondx`. |

All 63 IIM classes outside RecipePanel and its nested classes match the earlier green keyboard candidate byte-for-byte. All 46 nonclient classes match the earlier green `76c2f1d480bf` candidate. These comparisons support scoped reuse; they do not relabel earlier interactions as latest-JAR executions. The current run did not repeat keyboard scenarios, Protein brewing, fill, source validation or headless suites. Earlier headless results have logs/results and no screenshots; separate baseline visual captures retain their narrower scope.

### Completed rapid-search and edit continuation

The `search-input` scope preserves the exact `10b12be90d0bf` candidate and all previous passing evidence. It runs only the uncovered physical query-replacement and clipboard/edit sequence in the same approved Storage/EMI fixture. Production code is not rebuilt; a source-diff gate rejects any attempt to reuse the pin after a production change.

The test types four successive queries in each of eight native key streams and checks that the final query owns the displayed result. It also covers no-results recovery, Ctrl+A/C/X/V, Home/Delete/type/End, and clearing back to the whole catalog at compact scale. The retained Storage menu, inventory, Storage query and EMI query must remain unchanged. Read-only observations record index snapshot identity, bounded worker/queue state, actual search compute time and request-to-first-render time. The native batch duration includes typing and process/tick scheduling. Frame intervals include software rendering and the existing 30 FPS cap; these are warm fixture measurements, not full-pack startup, rejoin or hardware FPS results.

The current original images and `search-input-metrics.json` belong to the new harness run. The previous complete-notice images are retained under `reused-text-10b12be90d0b/`; existing focus and recipe evidence retains its prior directories and provenance. No CobbleDex artifact is added or substituted.

[Run 46848337901](https://github.com/WeepingAngeIs/zIntelligent-Interface-Manager/actions/runs/46848337901), harness commit `107051647ca235c1bd5c5cab9cd803618f4088ee`, passed all 25 scenario steps. The production candidate remains exactly `10b12be90d0bf7525a3990948fb8b8b7e136bb0a`, 170,418 bytes, SHA-256 `b73e302048bd27e99747cdc9d5a6bc4041e2f090c6da50754b8896681cfc5b4a`. The hosted job compiled only the test probe. No production build, headless suite, previous focus/Details scenario, Protein brewing, fill or source-validation scenario ran.

The eight four-query bursts issued 609 search requests over the existing 2,139-item index. Each ended with the correct single final result. No-results recovery showed zero matches; compact Ctrl+A/C/X returned all 2,139 entries, and Ctrl+V followed by Home/Delete/type/End restored the exact Iron Ingot query and result. Storage's `iron` query, EMI's `diamond` query, native menu/session and inventory remained intact. The complete item index retained its original snapshot object and revision throughout ordinary editing.

| Warm normal-scale burst metric (eight samples) | Median | Maximum |
| --- | ---: | ---: |
| Search computation | 0.109733 ms | 0.307285 ms |
| Production request to first render | 12.398955 ms | 41.966422 ms |
| Native batch start to observed final result, including typing and process/tick scheduling | 238.280729 ms | 304.719705 ms |

These small-sample measurements describe this 30 FPS software-rendered public fixture. The queue configuration was one worker and one pending query; frame-level samples saw no queued/active work because the searches completed between observations. They do not establish subframe occupancy peaks or full-pack stress performance. The natural startup log recorded item metadata construction across 4,719 ms wall time, 13 ms active time, and a maximum 1,362 microsecond slice; this is item-index telemetry, not total client startup or rejoin timing.

All four original captures were visually reviewed: `search-01-normal-latest-query.png`, `search-02-normal-no-results.png`, `search-03-compact-cut-empty-catalog.png`, and `search-04-compact-paste-and-edit.png`. The single [IIM-focus-evidence-107051647ca235c1bd5c5cab9cd803618f4088ee artifact](https://github.com/WeepingAngeIs/zIntelligent-Interface-Manager/actions/runs/46848337901/artifacts/15588026844) contains these four images plus 60 reused originals, preserving original run/JAR identities and historical failure classifications. [IIM-focus-tested-46848337901](https://github.com/WeepingAngeIs/zIntelligent-Interface-Manager/actions/runs/46848337901/artifacts/15588005938) contains the unchanged tested JAR and current verification manifest. This completed check should not be rerun without a concrete new gap or regression cause.

### Cursor-held fill refusal and recovery continuation

The `fill-recovery` scope adds the previously unverified player-facing recovery after a cursor-held fill refusal. The existing headless rejection check and ordinary successful fill remain preserved. This continuation uses the exact pinned production JAR at 1000 x 750 / GUI scale 3, with the same approved Storage, EMI/JEI and Cobblemon dependencies. Its new interaction is in the real vanilla crafting table; it does not claim automatic filling for Storage.

The player picks up the original sixteen-log stack with a physical native slot click, opens IIM, selects the active oak-planks recipe and clicks the actual rendered Fill control. The complete server cursor-refusal feedback must be visible. Both client observations and an independent server check require the original menu, all sixteen logs still on the cursor, empty grid/result, and unchanged item/component totals. Closing IIM and physically clicking the original slot must restore the original inventory. Reopening and retrying Fill in that same menu must move exactly one existing log, leave fifteen in inventory and leave the native four-plank result untaken.

The fixture does not grant ingredients, clear the cursor, write inventory after initial preparation, or invoke the production fill method directly. Its native input and observation records distinguish the failed request, physical recovery and successful retry. The existing focus, Details, rapid-search and Protein scenarios are not rerun. Earlier evidence retains its exact original identities, including the rapid-search captures under `reused-search-107051647ca2/`. This section defines the additional check; the emitted run manifest determines its outcome.

### Confirmed reopen defect and affected regression

[Run 46933639354](https://github.com/WeepingAngeIs/zIntelligent-Interface-Manager/actions/runs/46933639354), harness `5bf173016c9b5db0ab1c8722511c02919f066257`, exercised the unchanged `10b12be90d0bf` JAR. The physical occupied-cursor Fill click received the real server message, "Put down the item on your cursor before filling." Both client and server verified all sixteen original logs remained on the cursor, with unchanged inventory/component totals and an empty crafting grid/output. Returning to the original slot with a physical click restored the initial inventory.

Reopening then exposed a production input bug: Alt+R appended its `r` character to the saved IIM query, producing `minecraft:oak_planksr`, clearing the selected item and removing the Fill control. The original failure image and UI metadata agree. The retry was never clicked, so this run remains failed/partial. The initial probe readiness check only inspected the retained recipe list and did not detect the lost selected-item view; the continuation now requires exact query text, selected item and a currently rendered Fill hitbox.

The narrow correction tracks owned toggle keys separately from ordinary owned typing keys and consumes their paired character callbacks in both expanded and collapsed states. Key release clears that ownership. The changed production source is only `IimClient.java`; recipe, server, index and panel implementation remain unchanged. Hosted assembly produces a new candidate rather than claiming the old JAR contains the fix.

The affected rendered regression first opens real Storage with its search focused at 1400 x 900 / scale 2. It checks an initially empty IIM search, ordinary typing after the toggle release, selection of the active oak-planks recipe, and close/reopen without query or selection changes. It resizes the same native Storage screen to 1000 x 750 / scale 3, focuses actual EMI, reopens the retained recipe, then observes native `diamondx` typing and Backspace restoration after returning. Storage screen/menu/session, native queries, lifecycle and inventory must survive. The independent server checks Storage inventory before the cursor-refusal/retry chain runs in one native crafting menu. There is no Storage fill claim.

The collector preserves the failed run's four original frames under `partial-focus-46933639354/`. Prior focus, text, search, fill, source and Protein evidence retains its original JAR/run identity. All 46 nonclient classes must still match the earlier green recipe candidate. Comparing all production classes with the `10b12be90d0bf` JAR must show exactly `IimClient.class` and `IimClient$Session.class` changed. These checks explicitly distinguish historical results from the new seven-frame affected regression; they do not grant blanket keyboard parity or new performance coverage. The emitted run result determines whether this correction passes.

### Completed toggle and cursor-recovery verification

[Run 46934493853](https://github.com/WeepingAngeIs/zIntelligent-Interface-Manager/actions/runs/46934493853) passed all 35 rendered scenario steps and 33 evidence checks at production/verification commit `cc52059c8b1ba572fac3a55a7d9153e533efe59b`. The exact tested candidate is `intelligent-interface-manager-1.21.1-0.1.0-test.cc52059c8b1b.jar`, 170,495 bytes, SHA-256 `6a5ffa51ab80343a00e93c40c546c3e98292bbc4f57ab356ba5024927605dc2c`. Both real client and dedicated fixture server reported that exact packaged JAR, with no IIM production source output on the runtime classpath. The candidate is now pinned; recording the result does not require another test run.

The free standard Ubuntu 24.04 runner used Minecraft 1.21.1, NeoForge 21.1.249 and Java 21, plus the already approved Anya Storage Plus `0.3.0-beta.9-camera`, EMI `1.1.24+1.21.1+neoforge`, JEI `19.56.0.441`, Cobblemon `1.8.4+1.21.1` and existing support-library pins. Every downloaded dependency matched its existing SHA-256 pin. This remains the approved public disposable fixture, not a claim about undisclosed private pack configuration.

At both 1400 x 900 / GUI scale 2 and 1000 x 750 / scale 3, the selected oak-planks recipe and exact `minecraft:oak_planks` query survived Alt+R close/reopen. The original Storage menu/session, `iron` query, native inventory and EMI `diamond` query remained intact. Native EMI text changed visibly to `diamondx` after returning, then Backspace restored `diamond`; the completed input observations found no held toggle/owned keys. IIM used the separate-view fallback. The Storage recipe view correctly displayed **Manual transfer**, so no Storage recipe-fill support is inferred.

The compact native crafting recovery then passed end to end. A real Fill-button click while holding the original sixteen logs produced the complete cursor-refusal message and preserved all items/components, with empty grid/output. A physical click returned the stack to its original slot. Reopening retained the selected recipe and rendered Fill control. Retrying moved one existing log into the native grid, left fifteen in inventory and exposed four untaken output planks; the independent server verified the same original menu and exact conservation. There were no fixture inventory writes after preparation or direct calls to production fill from the probe.

All seven new original frames were visually reviewed:

| Capture under `packaged/` | Actual scenario |
| --- | --- |
| `toggle-01-normal-selected-recipe.png` | Selected recipe retained after reopening over real Storage at normal scale. |
| `toggle-02-compact-selected-recipe.png` | Same recipe/query retained after compact resize and reopening over focused EMI. |
| `toggle-03-compact-native-return.png` | Actual Storage and native EMI after returning and exercising text/Backspace. |
| `recovery-01-native-held-ingredient.png` | Sixteen original logs on the cursor above an empty native crafting grid. |
| `recovery-02-server-cursor-refusal.png` | Complete real server refusal, selected recipe and actual Fill control. |
| `recovery-03-successful-retry.png` | Complete server success feedback after physical recovery and retry. |
| `recovery-04-native-filled-grid.png` | One grid log, fifteen inventory logs and four untaken output planks in the original native menu. |

The single consolidated [IIM-focus-evidence-cc52059c8b1ba572fac3a55a7d9153e533efe59b artifact](https://github.com/WeepingAngeIs/zIntelligent-Interface-Manager/actions/runs/46934493853/artifacts/15636382115) contains 75 original PNG files: seven from this run and 68 retained earlier capture files, including the failed reopen reproduction. Original commit, JAR, run and failure classifications remain attached. Its ZIP SHA-256 is `9d65050bce7f41314a6b7cd550e6dfc02d3b9ac1c3a99fa972f4e98002d2c47b`. [IIM-focus-tested-46934493853](https://github.com/WeepingAngeIs/zIntelligent-Interface-Manager/actions/runs/46934493853/artifacts/15636367085) contains the tested JAR and verification manifest.

The byte comparison found exactly the two declared IimClient classes changed among 66 production classes compared with `10b12be90d0bf`; all 46 nonclient classes still match the earlier green recipe candidate. Prior focus, complete-notice, search performance, nominal fill, Protein and Item Guide source evidence was preserved under its original candidates and runs. No headless suite ran in this continuation, so it has no headless screenshots; earlier headless logs/results and separate visual evidence retain their original scope. This completed check must not be repeated without a concrete new gap or regression cause. Full-pack performance, broader input combinations, Storage fill, CobbleDex and viewer replacement remain outside this result.

## World-visible menu, Guide and configuration audit

The completed `cc52059c8b1b` images correctly establish their earlier input/recovery results, but their separate recipe view fills almost the whole screen with opaque backing. The shared menu/Guide/Details surface therefore does not satisfy the new world-visibility requirement. Source audit found no standalone IIM configuration screen: appearance preferences are existing toolbar controls; remaining settings are client/server files and the vanilla key-binding screen.

The `world-visible` continuation removes IIM's full-viewport fill and bounds the separate surface to a centered 392 x 360 GUI-pixel maximum with side gutters. Text and controls retain local opaque backing. The exact Storage screen remains alive and modal input ownership remains in effect outside the card. Only `IimClient` rendering and session geometry change. The collector requires all mouse/keyboard/character/release route source bytes to remain identical to the verified `cc52059c8b1b` fix, exactly its two client classes to differ among all production classes, and all 46 nonclient classes to match the earlier green recipe candidate.

The new hosted scope uses the same approved exact Storage/EMI/JEI/Cobblemon fixture and physical X11/GLFW input. It covers item search, recipe display, the searchable Evoker/Totem Guide, full Details and all appearance toolbar controls at 1400 x 900 / scale 2 and 1000 x 750 / scale 3. It also checks native toolbar hitboxes, compact Details wheel/End navigation, input isolation outside the card, resizing the open card while preserving Storage, saved recipe/query across Alt+R, and saved Guide filter across Alt+R. An independent server inventory check runs; fill, Protein, source-rule and performance suites do not repeat.

Thirteen current original frames are expected: two world references, ten IIM views (five at each size), and one compact native Storage return. The world references are actual framebuffers with a native empty chat field keeping the mouse released during resize; they are comparison references, not successful menu-interaction screenshots. Every IIM frame is saved before diagnostics, compared against unchanged world pixels in the clear bookmark-side margin at its exact size, and records the actual card and hitbox bounds. The probe never draws a backdrop or modifies captured pixels. At least 85 percent of sampled original-world pixels must match within eight levels per color channel, followed by human review of the original images; geometry alone is insufficient to claim world visibility.

The entire previous consolidated artifact is retained under `reused-recovery-cc52059c8b1b/`, including failed reproductions and older headless logs/results. Its opaque UI captures are explicitly historical and do not prove the new requirement. The emitted run/manifest determines whether this continuation passes; defining the checks is not a result.

#### Initial reference-measurement interruption

[Run 46940119351](https://github.com/WeepingAngeIs/zIntelligent-Interface-Manager/actions/runs/46940119351) built production `65ec65c120cff37ab159a57cb1269d93cd5403a9`, JAR SHA-256 `ae2c48a9d2fc1c3fc328ca8c9a1292fd78a1cd3d5099d9ac3af8383077e8da15`. The actual normal/compact item captures show live sky and floor around the card. However, native chat in the world-reference captures also exposes its history; that history overlapped the lower part of the originally chosen comparison region. The measured matches were 0.83323 and 0.66990, so both groups stopped at their first item image. Guide, toolbar, Details and retained-search checks did not complete and are not claimed as passing.

The continuation pins those exact built JAR bytes and changes only the verification reference band to the fixed middle-left region from one third to three fifths of viewport height. This region stays above native chat history and includes sky and floor at both fixture sizes; inspection of the saved original frames found 100 percent pixel agreement there at the original eight-level tolerance. No framebuffer is modified, no captured pixels are selected by their match result, and the 85 percent gate is unchanged. This is evidence-analysis of the interrupted run, not a new in-game pass. The complete seven original capture files and original manifests/logs remain under `partial-visibility-46940119351/`; the earlier consolidated history is retained only once. The remaining interactions were subsequently completed in the hosted result below.

### Completed bounded-world visibility verification

[Run 46942175348](https://github.com/WeepingAngeIs/zIntelligent-Interface-Manager/actions/runs/46942175348), verification commit `5659f319461a200e78e247ee4df0a1f4f430932c`, passed all **48 scenario steps and 34 evidence checks**, with no pending scenario or failure. It reused the exact production JAR from `65ec65c120cff37ab159a57cb1269d93cd5403a9`: `intelligent-interface-manager-1.21.1-0.1.0-test.65ec65c120cf.jar`, 170,712 bytes, SHA-256 `ae2c48a9d2fc1c3fc328ca8c9a1292fd78a1cd3d5099d9ac3af8383077e8da15`. The build and broader passing suites were skipped. Client/server runtime identity and the downloaded tested JAR matched the pinned bytes.

This was the real rendered Minecraft 1.21.1 / NeoForge 21.1.249 / Java 21 client with native X11/GLFW mouse and keyboard events on the standard free Ubuntu 24.04 GitHub runner, Xvfb and software OpenGL. The exact approved public Anya Storage Plus `0.3.0-beta.9-camera`, EMI `1.1.24+1.21.1+neoforge`, JEI `19.56.0.441`, Cobblemon `1.8.4+1.21.1` and existing support-library pins all matched their recorded hashes. No mock Storage screen or disabled overlay substituted for these dependencies.

All thirteen original captures were visually reviewed. Ten show actual IIM surfaces; two are separately labeled native-chat world references, and one shows the actual native Storage return. The ten IIM images visibly retain the live sky and stone platform around the card, with readable local text backing. Every fixed world sample matched its original reference at 100 percent within the unchanged eight-level channel tolerance. The original pixels were not edited.

| Fixture size | Actual GUI viewport | Centered IIM card | Viewport outside the IIM card |
| --- | --- | --- | --- |
| 1400 x 900, GUI scale 2 | 700 x 450 | 392 x 360 at (154, 45) | 55.2 percent |
| 1000 x 750, GUI scale 3 | 334 x 250 | 252 x 230 at (41, 10) | 30.59 percent |

The last column measures IIM card coverage; it is not a claim that no vanilla HUD or other overlay can occupy those margins. IIM adds no full-screen backing, dim pass or blur in the separate view.

| Current original capture under `packaged/` | Verified scenario |
| --- | --- |
| `world-normal-items.png`, `world-compact-items.png` | Native item search with live world margins. |
| `world-normal-recipes.png`, `world-compact-recipes.png` | Selected active oak-planks recipe, readable ingredients/output and honest **Manual transfer** on Storage. |
| `world-normal-guide.png`, `world-compact-guide.png` | Actual filtered Totem/Evoker Guide source, including the retained compact `evoker` filter after Alt+R. |
| `world-normal-preferences.png`, `world-compact-preferences.png` | Native clicks on the existing palette, side and separate-view controls; saved preferences and visible accent changes. |
| `world-normal-details.png`, `world-compact-details.png` | Full status/controls; normal shows all 23 lines, compact native wheel/End reaches line 32 of 32. |
| `world-00-normal-reference.png`, `world-00-compact-reference.png` | Original native-chat world comparison references only. |
| `world-compact-native-return.png` | Physical header Collapse returns to the original Storage screen with `iron` query, unchanged inventory and EMI `diamond` query. |

The native Get, Guide Back, Details, palette, side and separate-view hitboxes worked at both sizes. Physical clicks in visible world margins did not reach the hidden native menu. Resizing the open card preserved the same Storage screen, server menu/session, queries and inventory; only the expected resize reinitialized its layout. Alt+R retained the exact normal `minecraft:oak_planks` recipe query and compact Guide `evoker` filter without appending `r`, changing selection or leaving owned keys held. An independent server check confirmed item/component conservation. The native Storage view itself was not repositioned or modified.

The configuration audit is complete for IIM's actual surfaces: its in-game appearance settings are the existing toolbar buttons on this bounded card. IIM does not register a separate configuration screen. Client/server configuration files and Minecraft's own Controls screen remain outside this menu rendering change.

The named consolidated [IIM-focus-evidence-5659f319461a200e78e247ee4df0a1f4f430932c artifact](https://github.com/WeepingAngeIs/zIntelligent-Interface-Manager/actions/runs/46942175348/artifacts/15640039899) contains **95 original PNG files**: 13 current, seven from the interrupted reference check, and 75 from the prior consolidated batch. Their original JAR, commit, run and failure classifications are preserved. The evidence ZIP SHA-256 is `25aef5786f98ed74ae8673f4c5fb987f769225d741263e7736b63b48d20cacbb`. [IIM-focus-tested-46942175348](https://github.com/WeepingAngeIs/zIntelligent-Interface-Manager/actions/runs/46942175348/artifacts/15640229267) contains the exact tested JAR and verification manifest.

The hosted comparison confirmed all 46 nonclient classes are identical to the previous green recipe candidate. Only `IimClient.class` and `IimClient$Session.class` differ among all 66 production classes compared with the latest verified Alt+R/recovery JAR. The complete mouse, key, character and release source block is byte-identical to that fix. Prior fill recovery, Protein, source-rule and performance results retain their original identities; they were not executed again or relabeled as new-candidate performance results. No headless suite ran, so there is no new headless screenshot. Earlier headless logs/results and separate visual evidence remain clearly scoped in the batch. This completed visibility check should not repeat without a concrete new gap or regression.

## Same-item disabled-recipe and alternate-chest acquisition

The branch and Actions audit found no active or queued verification. The current exact `65ec65c120cf` JAR already has the compact world-visible UI, retained Alt+R, source, fill and Protein evidence described above. Those scopes stay preserved. The remaining gap is a single player-facing path for the same item: a disabled recipe must be excluded while an alternate chest source is visible and actually usable.

The existing synthetic `iim_test:disabled_recipe` is one stone to one emerald block under `neoforge:false`. The existing synthetic enabled/disabled chest tables output diamond, so those tables alone cannot prove a same-item emerald-block alternative. The `guide-chest` scope copies all four existing source-test JSON files byte for byte into the separate probe; none enters the product JAR. It requires the actual effective Minecraft 1.21.1 `minecraft:chests/trial_chambers/intersection` table and ordinary-player Item Guide response to identify emerald blocks as chest loot. No source recipe or loot table is rewritten.

The pinned packaged JAR is used in the existing free hosted rendered client with the approved exact Storage/EMI/JEI/Cobblemon dependencies. Native Alt+R, item search and the rendered Get button must show the legitimate nine-emerald recipe and the filtered same-item chest source in the compact world-visible card. The disabled one-stone recipe must remain absent from the actual server recipe manager, IIM catalog and Guide. Native stone placement must preserve the legitimate stone-button preview; that preview is not taken. The stone is returned normally, then a native right-click opens a fresh chest bound to the unchanged intersection loot table and native shift-click collects only its generated emerald blocks. Independent server observations verify the actual loot marker, target counts and complete item/component conservation.

The probe selects a deterministic seed within a bounded setup search so this one chest contains the target. A predicted seed roll is setup, not acquisition evidence. Only the actual client open and collection can pass. This does not test naturally generated Trial Chambers, drop probabilities, private pack rules, Storage transfer or viewer removal. It adds five original rendered captures with exact run, harness and JAR identity, and preserves the previous consolidated batch once under its original identities. No headless, fill, Protein or broader UI/performance matrix repeats. The completed hosted result and original-capture review are recorded below.

### Native acquisition and evidence collector recovery

[Run 47032515911](https://github.com/WeepingAngeIs/zIntelligent-Interface-Manager/actions/runs/47032515911), harness commit `c58037807c0c9fd80d3a3230702aa8506219fae2`, completed all 23 native scenario steps and saved five original screenshots. The current packaged JAR and approved dependencies loaded successfully. The ordinary player saw the disabled stone recipe excluded and the same-item intersection chest source, then collected two generated emerald blocks through native input. Seed 9 was selected during setup; the unchanged effective table generated two emerald blocks and four cakes on the actual chest open. The cakes remained untouched and all item/component totals were conserved. All five original images were visually reviewed; the compact recipe and Guide cards retain visible sky and platform margins.

The workflow is red because the subsequent Python collector has an unclosed parenthesis at its five-capture check. The game and server steps passed; this is not a gameplay failure. The original [IIM-focus-evidence-c58037807c0c9fd80d3a3230702aa8506219fae2 artifact](https://github.com/WeepingAngeIs/zIntelligent-Interface-Manager/actions/runs/47032515911/artifacts/15684601100) preserves the original captures, manifests, runtime identity, OS input and server/client console logs. ZIP SHA-256: `2aa9e966401da6938cad0823e5b46a7e1fa94aae425f4bbb94920dade0606769`.

The recovery fixes the collector syntax and enables an evidence-only hosted job. It verifies the original run and successful gameplay steps through the Actions API, checks the downloaded original ZIP hash, and consolidates those unchanged captures with the previous passing batch and exact JAR. It launches no game/server, uses no Gradle or new dependency resolution, and repeats no native input or gameplay. Capture/runtime identity remains `c58037807c0c` / run `47032515911`; the collector's separate commit/run will be recorded explicitly. The successful evidence-only collection is recorded below.

Evidence-only [run 47033507873](https://github.com/WeepingAngeIs/zIntelligent-Interface-Manager/actions/runs/47033507873) passed the collector syntax check and original run/ZIP verification, then GitHub CLI refused to return colored workflow log bytes without its explicit escape-sequence option. The narrow correction applies that documented option only when piping the original controlled CI log straight into an artifact file, never to the terminal. Gameplay remains preserved and is not rerun.

### Verified same-item acquisition and consolidated delivery

[Evidence-only run 47033686513](https://github.com/WeepingAngeIs/zIntelligent-Interface-Manager/actions/runs/47033686513), collection commit `031472e2b88c583ae058bada678af331e98f88f9`, passed all **32 evidence checks**. All build and client/gameplay jobs were skipped. It verified the original Actions step results, original artifact ZIP hash, all five original image hashes, both runtime JAR identities, exact dependency pins, source fixtures, native input, independent server observations and inventory/component totals. The original gameplay result remains **23 passed steps** from run `47032515911` / harness `c58037807c0c9fd80d3a3230702aa8506219fae2`; the red status of that earlier run records its collector syntax failure, not a failed gameplay step. Neither evidence-only recovery ran Minecraft or repeated gameplay.

The exact delivered candidate remains production commit `65ec65c120cff37ab159a57cb1269d93cd5403a9`, `intelligent-interface-manager-1.21.1-0.1.0-test.65ec65c120cf.jar`, 170,712 bytes, SHA-256 `ae2c48a9d2fc1c3fc328ca8c9a1292fd78a1cd3d5099d9ac3af8383077e8da15`. The returned JAR hash was independently checked after download. All 66 production classes are byte-identical to the previously verified world-visible candidate. There were no production source changes or product rebuilds in this continuation; the recent Alt+R fix remains unchanged.

The actual rendered client used Minecraft 1.21.1, NeoForge 21.1.249 and Java 21 on standard free GitHub-hosted Ubuntu 24.04 with native X11/GLFW input, Xvfb and software OpenGL. The existing exact Anya Storage Plus `0.3.0-beta.9-camera`, EMI `1.1.24+1.21.1+neoforge`, JEI `19.56.0.441`, Cobblemon `1.8.4+1.21.1` and support dependencies loaded with their approved hashes. This path used native crafting and chest menus with EMI populated; it did not repeat Storage UI/transfer, fill, Protein, the normal/compact visibility matrix or performance checks.

| Original screenshot in `packaged/` | Verified player-facing result |
| --- | --- |
| `guide-chest-01-active-only-recipes.png` | Alt+R and normal item search show the legitimate nine-emerald block recipe. The disabled `iim_test:disabled_recipe` is absent from the server recipe manager, IIM catalog, item recipe list and Guide. |
| `guide-chest-02-alternate-source.png` | The rendered Get button and source search show **Chest · Intersection · Trial Chambers**, explicitly labeled **Loot table · Conditional**, for the same emerald-block item. The compact card leaves sky and platform visible around it. |
| `guide-chest-03-disabled-native-craft.png` | Collapse returns to the same native crafting context. One stone gives only the legitimate stone-button preview; no emerald-block output is offered, no output is taken, and the original stone is recovered through native clicks. |
| `guide-chest-04-actual-loot.png` | Native right-click opens the fresh chest and consumes its actual loot-table marker. The unchanged loaded intersection table generates two emerald blocks and four cakes, matching the recorded seed-9 provenance. |
| `guide-chest-05-collected.png` | Native shift-click collects the two generated emerald blocks. Four cakes remain in the same chest, the cursor is empty, and the original inventory plus all generated items/components are conserved. |

All five original screenshots were visually reviewed and are byte-identical in the delivered artifact. Source-policy guards also retain the existing enabled diamond table, exclude its condition-disabled counterpart and exclude the synthetic private-namespace table. No actual private pack data or player data was used. The synthetic rule/resource bytes and server disclosure policy were unchanged.

The single named [IIM-focus-evidence-031472e2b88c583ae058bada678af331e98f88f9 artifact](https://github.com/WeepingAngeIs/zIntelligent-Interface-Manager/actions/runs/47033686513/artifacts/15684731512) contains **100 original PNG files**: five from this acquisition path and all 95 prior batch captures, retaining their original candidate/run and success/failure classifications. Current runtime identities, native input, server/client console logs, original Actions metadata/log and 32-check manifest are included. Its ZIP SHA-256 is `27ff27175c54048885bb4ea9bb1c6c85ca2e228174210d58072c59710b3cfd57`.

[IIM-focus-tested-47033686513](https://github.com/WeepingAngeIs/zIntelligent-Interface-Manager/actions/runs/47033686513/artifacts/15684931120) contains the exact unchanged JAR and verification manifest; its ZIP SHA-256 is `aac78287ed85bb86d748fe9cf2a4f6eafd25396770651c204863d221bbcbfe7f`. The manifest distinguishes the original gameplay run from the evidence-only collection run. No headless suite was executed here, so there is no new headless screenshot. Previously passing headless and visual evidence remains under its original scope.

This closes the specific same-item disabled-recipe versus usable chest-source gap in the approved disposable fixture. The bounded seed selection is setup, not proof of natural structure generation, general probabilities or effective private Unyielding rules. The fixture did not inject the acquired item. The original supported recipes remain craftable; only the disabled synthetic stone recipe was excluded. There is no new Storage-fill, CobbleDex, full-pack-performance or viewer-removal clearance. Do not repeat this completed path without a concrete new cause.

## Completed ordinary insufficient-ingredient fill check

[Hosted run 47047886174](https://github.com/WeepingAngeIs/zIntelligent-Interface-Manager/actions/runs/47047886174), harness commit `85a5f7556e8d4e0340b78581db59113f7deb0690`, passed **14 native steps and 26 evidence checks**. This closes the uncovered native-shortage path on unchanged production commit `65ec65c120cff37ab159a57cb1269d93cd5403a9`: `intelligent-interface-manager-1.21.1-0.1.0-test.65ec65c120cf.jar`, 170,712 bytes, SHA-256 `ae2c48a9d2fc1c3fc328ca8c9a1292fd78a1cd3d5099d9ac3af8383077e8da15`. The downloaded JAR's size and full hash were independently checked. There was no product change or rebuild.

The branch was idle before this check. Earlier positive-fill, cursor-refusal/recovery and headless-shortage evidence was reviewed and retained with its original candidate/run. The approved fixture used Minecraft 1.21.1, NeoForge 21.1.249 and Java 21, with the pinned Anya Storage Plus 0.3.0-beta.9-camera, EMI 1.1.24+1.21.1+neoforge, JEI 19.56.0.441 and Cobblemon 1.8.4+1.21.1 bytes. Exact dependency hashes and runtime identities are in the evidence.

One ordinary non-operator player opened the native crafting menu, used Alt+R/search/select, and physically clicked the rendered Fill button **once**. The actual unlocked hopper recipe required five iron ingots and one chest; the existing inventory had sixteen iron and no chest or hopper. At 1000 x 750 / GUI scale 3, the compact footer visibly reported the shortage. Native Details exposed the complete server response, including **Missing: 1 x Chest**, without leaving the compact card. The original captures show the world around the IIM card.

This matches `SafeRecipeFill`'s documented preflight refusal before native placement. Native Back/Collapse retained the same menu ID. An independent server observation compared all **41 inventory slots**, including every item's count and actual components: unchanged, with empty grid/result/cursor and no hopper. The fixture made no inventory writes after preparation and did not call production fill directly. These were plain inventory stacks; this check does not claim a new specially modified-component scenario.

All four original captures were visually reviewed and their hashes matched the manifest:

| Original capture in `packaged/` | Verified scene |
| --- | --- |
| `shortage-01-before-fill.png` | Active hopper recipe and rendered Fill control |
| `shortage-02-shortage-feedback.png` | Real shortage feedback after the single click |
| `shortage-03-complete-feedback.png` | Native Details visibly names the missing chest |
| `shortage-04-native-unchanged.png` | Original inventory, empty native grid/result, overlays present |

The consolidated [IIM-focus-evidence-85a5f7556e8d4e0340b78581db59113f7deb0690 artifact](https://github.com/WeepingAngeIs/zIntelligent-Interface-Manager/actions/runs/47047886174/artifacts/15691326807) contains **104 original PNGs**: these four plus 100 reused captures with their original provenance and classifications. It includes native input logs, server/client observations, runtime identity and the 26-check manifest. ZIP SHA-256: `775c8c6cae6be66d193586733d35da3a2cf2321fcbaa5ee923f5261b5a464749`.

[IIM-focus-tested-47047886174](https://github.com/WeepingAngeIs/zIntelligent-Interface-Manager/actions/runs/47047886174/artifacts/15692115483) contains the exact unchanged JAR and verification manifest. ZIP SHA-256: `173bdf7aa729968863e7eb380c974d7bb4cec7b8bfa2103297e95a3b3f73dc6e`.

No positive-fill retry, Storage transfer, Protein, Guide/source, performance or broader UI suite was repeated. No headless checks ran here, so there is no new headless screenshot. This result is for ordinary vanilla crafting in the approved disposable fixture; it supplies no additional Storage parity or viewer-removal clearance. Do not repeat this completed case without a concrete new cause.

## Completed partial-grid native Fill observation

**Automatic completion of an occupied compatible grid is unsupported on this exact JAR.** [Hosted run 47050417819](https://github.com/WeepingAngeIs/zIntelligent-Interface-Manager/actions/runs/47050417819), test commit `2cf14f2ac153bd2aa11ae4786cd0e61a34490e2d`, verified the documented native refusal and item/component preservation: **19 native steps and 32 evidence checks passed**. This records the actual limitation; it is not a successful partial-grid completion claim.

The production candidate remains `65ec65c120cff37ab159a57cb1269d93cd5403a9`: `intelligent-interface-manager-1.21.1-0.1.0-test.65ec65c120cf.jar`, 170,712 bytes, SHA-256 `ae2c48a9d2fc1c3fc328ca8c9a1292fd78a1cd3d5099d9ac3af8383077e8da15`. The returned JAR's full hash and size were independently verified. Only the test probe compiled on standard free GitHub-hosted Ubuntu; no production rebuild or source change occurred. Minecraft 1.21.1, NeoForge 21.1.249, Java 21 and the existing exact approved Storage/EMI/JEI/Cobblemon dependency hashes were retained and verified at runtime.

The branch and Actions were idle, with no assigned duplicate. Prior positive-fill, occupied-cursor and exact-JAR shortage evidence did not cover the partial-grid path and was reused. An ordinary non-operator used native clicks to put one iron ingot in each top corner of the active unlocked iron-pickaxe pattern. Fourteen iron and thirty-two sticks remained available. The effective recipe's pattern and remaining ingredients were verified, so this was a compatible partial grid with sufficient materials. A custom name on the existing twelve-diamond stack supplied a real non-default component sentinel; it was set during preparation only.

Native Alt+R/search/select displayed the intended pickaxe and actual Fill button. One physical Fill click returned **“Empty the crafting grid before filling. No items were moved.”** The entire instruction was readable in the compact footer and through the native Details button. Back/Collapse retained the same menu and original partial pattern. Independent server snapshots compared all **41 inventory and nine grid slots**, item counts and components. Every slot remained unchanged, including the named diamonds; original total items/components were conserved, the cursor/result stayed empty and no pickaxe or unintended ingredient appeared. There were no fixture inventory writes after preparation or direct calls to production fill.

All five original captures at 1000 x 750 / GUI scale 3 were visually reviewed and their hashes checked. IIM's compact card keeps sky/platform margins visible.

| Original capture in `packaged/` | Verified scene |
| --- | --- |
| `partial-01-native-before.png` | Two correctly positioned ingots, fourteen inventory ingots, empty result |
| `partial-02-before-fill.png` | Selected active pickaxe recipe and rendered Fill button |
| `partial-03-refusal-footer.png` | Complete occupied-grid refusal visible after the single click |
| `partial-04-complete-refusal.png` | Native Details repeats the complete server instruction |
| `partial-05-native-unchanged.png` | Original partial grid/inventory retained, no result/cursor |

The before/after native PNGs are byte-identical; each retains its own actual capture step and provenance. The consolidated [IIM-focus-evidence-2cf14f2ac153bd2aa11ae4786cd0e61a34490e2d artifact](https://github.com/WeepingAngeIs/zIntelligent-Interface-Manager/actions/runs/47050417819/artifacts/15693390710) contains **109 original PNG files**, including all 104 reused originals under their original identities and classifications. Native input logs, server pre/post slot/component snapshots, runtime identities and the 32-check manifest are included. ZIP SHA-256: `341a5fe93670cabeca1e0ebfb370dd3ce3a1a8bef93199afce5d9bf1c1a18ade`.

[IIM-focus-tested-47050417819](https://github.com/WeepingAngeIs/zIntelligent-Interface-Manager/actions/runs/47050417819/artifacts/15693281070) contains the unchanged exact JAR and verification manifest. ZIP SHA-256: `be9b75fb68b16dfee4e6cb7f515e8e93e2cecd57f2b5c46ffa5332ab0bc7c262`.

This completed safety observation must not be repeated without a concrete new cause. No successful-fill retry, prior shortage/cursor case, Storage transfer, Protein, Guide/source, full-pack performance or broad UI matrix ran. No headless checks ran, so there is no new headless screenshot. This result grants no viewer-removal clearance.

## Limits retained in the report

This is a public, pinned integration fixture, not the complete Cobblemon Unyielding pack or proof of the private installed profile's bytes/settings. It does not certify all Storage variants, universal repositioning, independent JEI-only mode, all viewer addons, CobbleDex, full-pack startup/rejoin/search performance, or removal of existing viewers.

EMI's development fixture reports duplicate recipe/untranslated-tag warnings and a post-JEI-teardown tooltip error. These logs remain visible; targeted interaction success is not an error-free parity claim. The focused continuation exercises specific pre-focused editor and R/U/G paths; it does not establish isolation for every custom shortcut, overlay or input device.

No release, deployment, live/Windows TEST installation, local game/build, paid runner or default-branch merge is part of this work.

