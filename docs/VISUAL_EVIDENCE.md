# Actual client visual evidence

The `visualTest` source set runs a real Minecraft 1.21.1 client against a fresh, loopback-only dedicated server on the existing free hosted workflow. Both load the current IIM implementation and a test-only fixture mod. The fixture is excluded from the delivered IIM JAR. No local client/build is launched and no existing world or installed modpack is touched.

This is an **isolated visual demo**, not a run of the complete Cobblemon Unyielding pack. The baseline contains Minecraft, NeoForge, IIM and the visual fixture. It does not establish actual Storage Plus behavior, EMI/JEI coexistence, full-pack performance or Cobblemon rendering. The separate Cobblemon brewing GameTest remains headless evidence and is never labeled a screenshot.

## What produces the images

The client uses ordinary NeoForge screen input events to drive the production IIM UI. A test-only in-memory binding changes Show Recipes to `O` so automated input can use the same event path without relying on the operating system's modifier state. The production default remains Alt+R. Reflection reads private UI state to find the current control bounds and assert which view is open; it does not substitute a rendered UI or create image pixels.

Screenshots are taken with Minecraft's `Screenshot.takeScreenshot` from the real main framebuffer in `RenderFrameEvent.Post`, after the scenario assertions pass and at least three settled rendered frames. The returned `NativeImage` is written directly to PNG. Images are not cropped, annotated, resized, composited or redrawn. The harness checks dimensions, sampled pixel variation and a nontrivial PNG file size, and records the file's SHA-256.

The client renders normally for twenty real seconds after fixture preparation so initial recipe/advancement notifications can expire before the first capture. It does not hide the notifications or alter an image to remove them.

Screenshot 01 also supplies 52 exact pixel references from empty chest-slot edges/centers and opaque panel borders. Screenshots 08 and 09 must match these native pixels at the moved container origin, including at the changed GUI scale. Their manifest entries record the sample count, origin and any mismatches. The normal slot pickup/return separately verifies the client/server hit target. A failed pixel comparison retains the original failing PNG for inspection and marks the run failed.

This regression was added after inspection of [run 46520311527](https://github.com/WeepingAngeIs/zIntelligent-Interface-Manager/actions/runs/46520311527), commit `c2db48ea4e73`, revealed that its automated checks had missed a real background-alignment defect. The slots and clicks moved, while the native chest texture remained centered. That run's green automation is not accepted as proof of whole-panel visual correctness. The fix uses a narrow client background-blit hook for the four audited exact vanilla screen classes; subsequent evidence must demonstrate the corrected rendered result.

The runtime uses ModDev's main source-set output compiled from the recorded commit. Each image is associated with the candidate JAR name/hash and Actions run, without claiming that the production JAR file itself was the runtime classpath entry.

## Planned capture names

| PNG | Actual scenario |
| --- | --- |
| `01-collapsed-safe-opener.png` | Real server-opened vanilla chest and collapsed Show Recipes button. |
| `02-docked-full-search.png` | Full drawer and active item-name search. |
| `03-server-recipes.png` | Diamond recipes from the active server catalog. |
| `04-server-uses.png` | Uses for the same selected item. |
| `05-item-guide-chest-sources.png` | Diamond sources from actual effective vanilla chest tables. |
| `06-item-guide-mob-source.png` | Actual vanilla totem/evoker source; not an invented loot fixture. |
| `07-compact-drawer.png` | Compact docking after window resize. |
| `08-coordinated-container-shift.png` | Native chest texture pixel comparison at its moved origin; a subsequent real slot pickup/return verifies the hit target. |
| `09-gui-scale-three.png` | Changed effective GUI scale with recalculated placement and the same native texture comparison. |
| `10-small-viewport-separate-view.png` | Dedicated recipe view when both panels cannot fit safely. |
| `11-fullscreen-recalculation.png` | Actual fullscreen transition under Xvfb with recorded framebuffer size. |
| `12-unknown-screen-safe-fallback.png` | A deliberately unknown custom subclass around a real chest menu; explicitly not a Storage Plus mock. |
| `13-return-preserved-context.png` | Return to the exact unknown screen/menu with unchanged item counts and no `removed()` call. |
| `14-native-fill-and-feedback.png` | Real crafting-table fill through IIM's button: one existing log moves and the normal output remains untaken. |

These are planned scenarios until the manifest says `passed`. A timed-out or failed scenario is recorded as a failure; its image is not synthesized or inferred from headless results. Earlier successful images may remain in a failed run's evidence artifact, retaining their individual scenario metadata.

## Artifact files and status

`visual-manifest.json` records scope, loaded mods, source commit, candidate JAR/hash, Actions run, scenario assertions, actual framebuffer and GUI dimensions, effective GUI scale, fullscreen state, menu identity and per-image hashes. `visual-status.txt` and the console contain either `IIM_VISUAL_CHECK_PASS:` or `IIM_VISUAL_CHECK_FAIL:`. All original PNGs, the manifest and logs are collected by the workflow's one named evidence artifact.

The final verification report must cite the actual run and completed manifest, rather than treating this scenario list as execution evidence.

## Client lifecycle checks without additional screenshots

After the fourteen capture scenarios, the same actual baseline client performs a server datapack reload, a client resource reload, a normal disconnect and a loopback reconnect. The test-only server command reloads the currently selected packs; it does not edit those packs or any existing world. The probe observes catalog authority clearing and a new generation, resource metadata invalidation/reindexing, discarded live recipe/guide state while disconnected, and current server authority plus item-index reuse on rejoin.

These are non-screenshot assertions recorded in `lifecycle-evidence.json` and in the main manifest. Success requires `IIM_LIFECYCLE_CHECK_PASS:` as well as the visual completion marker. They do not claim full-pack lifecycle or performance verification, and no image is generated to stand in for these checks.

## Primary API references

- NeoForge 1.21.1 [`RenderFrameEvent`](https://github.com/NeoForged/NeoForge/blob/1.21.1/src/main/java/net/neoforged/neoforge/client/event/RenderFrameEvent.java) defines the post-render hook.
- NeoForge 1.21.1 [`Screenshot` patch](https://github.com/NeoForged/NeoForge/blob/1.21.1/patches/net/minecraft/client/Screenshot.java.patch) preserves native screenshot writing and events.
- Exact public method signatures were checked against Mojang's official Minecraft 1.21.1 client mappings (SHA-1 `2244b6f072256667bcd9a73df124d6c58de77992`) and client class declarations (SHA-1 `30c73b1c5da787909b2f73340419fdf13b9def88`).
