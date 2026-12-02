# Exact packaged IIM integration verification

This focused continuation reuses the production JAR already built by [run 46523570591](https://github.com/WeepingAngeIs/zIntelligent-Interface-Manager/actions/runs/46523570591):

- Production commit: `235d24915758adada01078f52fe79302629463ba`
- File: `intelligent-interface-manager-1.21.1-0.1.0-test.235d24915758.jar`
- SHA-256: `7215c25a776d0dc8f24f1fe0576a2297b69350ac4fcc93466cb8c3cb4a5a919d`
- Size: 165,442 bytes

The independent `packaged-verification` Gradle project compiles only a test probe. It does not include IIM's production source directories or source-set output. The original JAR is a compile-only dependency for the probe and is copied, unmodified, to the disposable client and server `mods` directories. Runtime checks verify NeoForge's actual owning file and its hash; code-source paths are recorded. The fixture itself is development instrumentation, separate from the packaged mod being tested.

## Focus and provenance

The target is Minecraft 1.21.1, NeoForge 21.1.249 and Java 21. `packaged-verification/dependencies.json` pins public, identified artifacts for the actual Anya Storage beta.9-camera, EMI, JEI, Accessories/owo, Cobblemon and KotlinForForge fixture. Every download is checked by SHA-256 and byte size before launch. These dependency JARs are used only for disposable testing and are excluded from delivered artifacts.

The client runs under Xvfb/software OpenGL on a standard free GitHub-hosted Ubuntu runner against a temporary dedicated loopback server. Native OS keyboard/mouse input exercises Minecraft and the real installed overlay handlers. The scenario scope is actual Storage context preservation and hitboxes at normal/compact layouts, IIM recipe filling, actual Protein brewing, and a visible enabled Item Guide source contrasted with the supplied disabled Pasture recipe reference. No vanilla mock is accepted as Storage proof. A failed dependency load or incomplete scenario must remain a failure or explicit gap.

The original Pasture restriction is a test-only copy of the previously supplied rule and is not a claim about the current live server's rule set. The fixture uses a fresh generated world and invented player identity. It contains no private recordings, existing player data, live or Windows TEST files, or soundtrack assets.

## Results and reuse

The original 10 unit tests and 14 headless Minecraft GameTests are reused, not rerun for an unchanged production JAR. Their logs remain under `reused-235d24915758/` in the consolidated evidence. They have no screenshots. The earlier baseline visual captures are still attributable to their original run and are not proof of these integrations.

The current verification run emits one `IIM-packaged-evidence-<verification commit>` artifact with new original framebuffer captures, runtime identities, exact dependency pins, logs and scenario results, plus the reused headless evidence. Its manifest distinguishes the **production commit** from the **verification commit** and records the actual Actions run. Consult those results before claiming any scenario passed; this document specifies the test, not its outcome.

Only changed verification paths trigger this focused job. Production source/build changes retain the existing core test job; manual dispatch can request `packaged`, `core` or `all`. No release, deployment, existing-profile installation or default-branch merge is performed.

## Focused continuation after the first packaged run

[Run 46809789741](https://github.com/WeepingAngeIs/zIntelligent-Interface-Manager/actions/runs/46809789741), verification commit `26d95ad1b013b9b77899e49c96c78f9f9ef4dbeb`, loaded the exact packaged IIM and pinned integration JARs. The real Storage normal/compact controls, EMI search before/after IIM, native recipe fill, and normal inventory-click Protein brewing checks passed. It saved ten original screenshots. All server assertions passed.

That run remains **partial/failed**: the Item Guide capture was rejected by a test-only sampled-color heuristic requiring at least eight colors. A flat, opaque interface can legitimately have a smaller sampled palette. The revised probe saves each original framebuffer PNG before diagnostics and uses full-image nonuniformity instead of that arbitrary threshold. The actual Item Guide assertions remain required.

The next default run uses `guide-only`: bootstrap, the enabled Evoker guide source, disabled Pasture recipe/guide, and final source acknowledgement. It expects three new screenshots and explicitly marks Storage/fill/brewing as not executed in that run. The evidence collector preserves the original ten images and their original run metadata, then validates all group results and identical runtime JAR hashes before reporting complete batch coverage. Manual `packaged_groups=all` remains available for an independently needed full rerun.
