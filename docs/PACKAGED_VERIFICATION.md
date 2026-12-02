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

## Limits retained in the report

### Visual review of the focus pass

[Run 46836872011](https://github.com/WeepingAngeIs/zIntelligent-Interface-Manager/actions/runs/46836872011), candidate `a2621c48bafb00d5c7ed9789771baedaeea10ee8`, passed 33 recorded steps with nine original captures. Native Storage/EMI focus ownership, return typing, R/U/G, and fullscreen passed with the exact public fixture. All 46 nonclient production classes matched the earlier green recipe/fill/brewing candidate.

Image review found a narrower remaining text defect: the compact End capture contained a transient loading notice after the background guide refresh replaced the original notice. The green automated result is retained honestly with this limitation. The `text-only` continuation snapshots the completed notice for the reader, waits through an actual background guide revision for at least twelve seconds, checks that the exact complete text survives, reaches its end by keyboard, and rewraps it at normal scale. Earlier keyboard results are reused only after every IIM class outside RecipePanel matches byte-for-byte. Only the new text checks run; previous Protein/fill and focused-keyboard scenarios are not duplicated.

This is a public, pinned integration fixture, not the complete Cobblemon Unyielding pack or proof of the private installed profile's bytes/settings. It does not certify all Storage variants, universal repositioning, independent JEI-only mode, all viewer addons, CobbleDex, full-pack startup/rejoin/search performance, or removal of existing viewers.

EMI's development fixture reports duplicate recipe/untranslated-tag warnings and a post-JEI-teardown tooltip error. These logs remain visible; targeted interaction success is not an error-free parity claim. The focused continuation exercises specific pre-focused editor and R/U/G paths; it does not establish isolation for every custom shortcut, overlay or input device.

No release, deployment, live/Windows TEST installation, local game/build, paid runner or default-branch merge is part of this work.
