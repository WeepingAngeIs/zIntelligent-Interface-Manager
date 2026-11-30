package dev.anya.iim.visualtest;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.NativeImage;
import dev.anya.iim.client.ClientCatalog;
import dev.anya.iim.client.ClientGuide;
import dev.anya.iim.client.IimClient;
import dev.anya.iim.client.ItemIndex;
import dev.anya.iim.core.LayoutPlanner;
import dev.anya.iim.core.LayoutPlanner.Rect;
import dev.anya.iim.recipe.DisplayRecipe;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.client.gui.screens.inventory.CraftingScreen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.client.settings.KeyModifier;
import net.neoforged.neoforge.common.NeoForge;
import org.lwjgl.glfw.GLFW;

/**
 * Actual Minecraft rendering automation in the test-only source set.
 * Inputs use NeoForge's normal screen events. Reflection reads private UI state
 * only for scenario assertions/coordinates; it does not construct screenshots.
 */
@Mod(value = IimVisualFixtures.ID, dist = Dist.CLIENT)
public final class IimVisualClient {
    private static final Gson JSON = new GsonBuilder().setPrettyPrinting().create();
    private final Minecraft mc = Minecraft.getInstance();
    private final Path output = Path.of(System.getProperty("iim.visual.output", "visual-evidence")).toAbsolutePath();
    private final long started = System.nanoTime();
    private final List<Step> steps = new ArrayList<>();
    private final List<Map<String, Object>> captures = new ArrayList<>();
    private final List<String> checks = new ArrayList<>();
    private final List<NativePanelPixel> nativePanelBaseline = new ArrayList<>();
    private final VisualLifecycleProbe lifecycle = new VisualLifecycleProbe(mc, output);
    private int index, ticks, startedTick, stableTicks, renderFrames;
    private boolean initialized, runningStep, finished, pendingCapture, captureFinished, wantUnknown;
    private boolean lifecycleStarted;
    private String status = "running", failure = "";
    private UnknownFixtureScreen retainedScreen;
    private String retainedContents = "";
    private int retainedMenuId;
    private int originalHostX;
    private int initialLogs;
    private long fixtureSettlingStarted;

    private record Step(String name, Runnable begin, BooleanSupplier ready, String capture, String scopeNote) {}
    private record NativePanelPixel(String region, int x, int y, int rgba) {}

    public IimVisualClient(IEventBus ignored) {
        if (!Boolean.getBoolean("iim.visualTest")) throw new IllegalStateException("Explicit isolated visual test flag is required");
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, this::tick);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, this::frame);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, this::opening);
        scenarios();
    }

    private void scenarios() {
        step("Prepare actual isolated world", () -> {
            ((KeyMapping) field(IimClient.class, "SHOW")).setKeyModifierAndCode(KeyModifier.NONE,
                    InputConstants.Type.KEYSYM.getOrCreate(GLFW.GLFW_KEY_O));
            // The test binding is changed in memory only; no production default or options file is changed.
            resize(1400, 900, 2);
            command("prepare");
        }, () -> mc.player != null && inventoryCount(Items.OAK_LOG) == 16
                && ClientCatalog.INSTANCE.authoritative() && ItemIndex.INSTANCE.complete(), null,
                "Fresh dedicated CI world; vanilla, NeoForge and IIM only.");
        step("Let initial notifications expire naturally", () -> fixtureSettlingStarted = System.nanoTime(),
                () -> System.nanoTime() - fixtureSettlingStarted >= 20_000_000_000L, null,
                "Twenty real seconds of ordinary rendering after fixture preparation; no toast is hidden and no image is retouched.");
        step("Open real chest", () -> command("chest"), () -> mc.screen != null
                && mc.screen.getClass() == ContainerScreen.class && session() != null && opener() != null, "01-collapsed-safe-opener",
                "Actual server-opened vanilla chest with IIM collapsed and a certified opener.");
        step("Expand and search", () -> { click(opener(), 0); search("diamond"); }, () -> expanded()
                && plan().mode() == LayoutPlanner.Mode.FULL && match("minecraft:diamond") >= 0,
                "02-docked-full-search", "Actual IIM item search and full drawer alongside the chest.");
        step("Show diamond recipes", () -> select("minecraft:diamond", false), () -> selected("minecraft:diamond")
                && !bool(panel(), "uses") && !recipes().isEmpty(), "03-server-recipes", "Recipes read from the active server catalog.");
        step("Show diamond uses", () -> key(GLFW.GLFW_KEY_U, 0), () -> bool(panel(), "uses") && !recipes().isEmpty(),
                "04-server-uses", "Actual IIM uses view for the selected item.");
        step("Load diamond guide", () -> key(GLFW.GLFW_KEY_G, 0), () -> bool(panel(), "guide")
                && guideReady() && !ClientGuide.INSTANCE.sources("chest").isEmpty(), null,
                "Wait for permission-filtered runtime loot sources before capturing.");
        step("Filter chest sources", () -> search("chest"), () -> editor().getValue().equals("chest")
                && !ClientGuide.INSTANCE.sources("chest").isEmpty(), "05-item-guide-chest-sources",
                "Actual effective vanilla chest tables; conditional availability labels remain visible.");
        step("Search totem", () -> { returnToItems(); search("totem of undying"); },
                () -> match("minecraft:totem_of_undying") >= 0, null, "Search an item with an actual vanilla mob source.");
        step("Select totem", () -> select("minecraft:totem_of_undying", false),
                () -> selected("minecraft:totem_of_undying"), null, "A source guide is available even without a supported crafting recipe.");
        step("Load mob guide", () -> key(GLFW.GLFW_KEY_G, 0), () -> guideReady()
                && ClientGuide.INSTANCE.sources("mob").stream().anyMatch(source -> source.sourceId().contains("evoker")), null,
                "The server must expose the real evoker loot table before this scenario proceeds.");
        step("Filter mob sources", () -> search("mob"), () -> editor().getValue().equals("mob")
                && ClientGuide.INSTANCE.sources("mob").stream().anyMatch(source -> source.sourceId().contains("evoker")),
                "06-item-guide-mob-source", "Actual vanilla totem/evoker source, not a synthetic loot fixture.");
        step("Return to item search", () -> { returnToItems(); search("diamond"); },
                () -> !bool(panel(), "guide") && match("minecraft:diamond") >= 0, null, "Preserve the same chest menu while navigating IIM.");
        step("Compact layout", () -> resize(1040, 900, 2), () -> expanded()
                && mc.getWindow().getGuiScaledWidth() == 520 && plan().mode() == LayoutPlanner.Mode.COMPACT,
                "07-compact-drawer", "Confirmed compact side space at the recorded actual GUI size.");
        step("Coordinated native host shift", () -> { originalHostX = (500 - 176) / 2; resize(1000, 900, 2); },
                () -> expanded() && mc.getWindow().getGuiScaledWidth() == 500 && plan().docked()
                        && container().getGuiLeft() != originalHostX,
                "08-coordinated-container-shift", "Exact supported vanilla chest moved as one panel; rendered empty-slot borders and panel pixels must match the original native chest at its moved origin.");
        step("Click shifted real slot", () -> clickNativeSlot(0), () -> mc.player.containerMenu.getCarried().is(Items.DIAMOND)
                && mc.player.containerMenu.getCarried().getCount() == 24, null,
                "Real client/server inventory click at the shifted screen coordinate must pick up the intended chest stack.");
        step("Return shifted slot contents", () -> clickNativeSlot(0), () -> mc.player.containerMenu.getCarried().isEmpty()
                && mc.player.containerMenu.getSlot(0).getItem().is(Items.DIAMOND)
                && mc.player.containerMenu.getSlot(0).getItem().getCount() == 24, null,
                "Restore the exact test stack after the alignment check.");
        step("GUI scale change", () -> resize(1400, 900, 3), () -> expanded()
                && mc.getWindow().getGuiScale() == 3 && plan().docked()
                && plan().panel().right() <= mc.getWindow().getGuiScaledWidth(),
                "09-gui-scale-three", "Actual GUI scale recorded, rather than assuming the requested scale was accepted.");
        step("Small viewport fallback", () -> resize(640, 480, 2), () -> expanded()
                && mc.getWindow().getGuiScaledWidth() == 320 && plan().mode() == LayoutPlanner.Mode.SEPARATE,
                "10-small-viewport-separate-view", "A dedicated recipe view when the two panels cannot fit safely.");
        step("Fullscreen transition", () -> mc.getWindow().toggleFullScreen(), () -> mc.getWindow().isFullscreen()
                && expanded() && plan().panel().right() <= mc.getWindow().getGuiScaledWidth(),
                "11-fullscreen-recalculation", "Actual Xvfb fullscreen framebuffer and effective GUI dimensions.");
        step("Return windowed", () -> { mc.getWindow().toggleFullScreen(); resize(1400, 900, 2); },
                () -> !mc.getWindow().isFullscreen() && mc.getWindow().getGuiScaledWidth() == 700, null,
                "Return to the wide test window without closing the menu.");
        step("Open an unknown custom screen", () -> { wantUnknown = true; command("chest"); },
                () -> mc.screen instanceof UnknownFixtureScreen && session() != null && !expanded(), null,
                "A test-only custom subclass around a real server chest; this is explicitly not Storage Plus.");
        step("Unknown-screen fallback", () -> {
            retainedScreen = (UnknownFixtureScreen) mc.screen;
            retainedMenuId = mc.player.containerMenu.containerId;
            retainedContents = inventorySnapshot();
            key(GLFW.GLFW_KEY_O, 0); search("iron");
        }, () -> expanded() && plan().mode() == LayoutPlanner.Mode.SEPARATE
                && mc.screen == retainedScreen && retainedScreen.removedCalls() == 0 && match("minecraft:iron_ingot") >= 0,
                "12-unknown-screen-safe-fallback", "Dedicated IIM view keeps the exact unknown parent screen and server menu alive.");
        step("Return to exact unknown context", () -> key(GLFW.GLFW_KEY_O, 0), () -> !expanded()
                && mc.screen == retainedScreen && retainedScreen.removedCalls() == 0
                && mc.player.containerMenu.containerId == retainedMenuId && retainedContents.equals(inventorySnapshot()),
                "13-return-preserved-context", "Exact parent identity, menu ID and item counts match the pre-view snapshot; removed() was not invoked.");
        step("Open real crafting table", () -> { wantUnknown = false; command("craft"); },
                () -> mc.screen instanceof CraftingScreen && session() != null && !expanded(), null,
                "Actual server-opened vanilla crafting table, not a UI-only menu model.");
        step("Search oak planks", () -> { key(GLFW.GLFW_KEY_O, 0); search("oak planks"); },
                () -> expanded() && match("minecraft:oak_planks") >= 0, null, "Prepare a supported native fill scenario.");
        step("Select oak planks recipe", () -> select("minecraft:oak_planks", false),
                () -> selected("minecraft:oak_planks") && !recipes().isEmpty(), null, "Use the actual server oak-planks recipe.");
        step("Choose exact recipe", () -> chooseRecipe("minecraft:oak_planks"),
                () -> currentRecipe().id().toString().equals("minecraft:oak_planks"), null,
                "Exact recipe ID asserted before requesting fill.");
        step("Fill via the real IIM button", () -> {
            initialLogs = inventoryCount(Items.OAK_LOG);
            Rect area = bounds(); click(area.x() + area.width() / 2.0, area.bottom() - 54, 0);
        }, () -> mc.player.containerMenu.getSlot(0).getItem().is(Items.OAK_PLANKS)
                && inventoryCount(Items.OAK_LOG) == initialLogs - 1 && gridCount(Items.OAK_LOG) == 1
                && inventoryCount(Items.OAK_PLANKS) == 64,
                "14-native-fill-and-feedback", "Real server-validated fill moves one existing log and leaves normal output untaken.");
    }

    private void step(String name, Runnable begin, BooleanSupplier ready, String capture, String note) {
        steps.add(new Step(name, begin, ready, capture, note));
    }

    private void tick(ClientTickEvent.Post ignored) {
        if (finished) return;
        try {
            if ((System.nanoTime() - started) > 420_000_000_000L) throw new IllegalStateException("Visual client exceeded its seven-minute watchdog");
            // Lifecycle checks must keep running while resources reload and while
            // the world/connection are deliberately absent during reconnect.
            if (index >= steps.size()) {
                if (!lifecycleStarted) { lifecycleStarted = true; lifecycle.start(); }
                lifecycle.tick();
                if (lifecycle.complete()) { checks.addAll(lifecycle.checks()); succeed(); }
                return;
            }
            if (mc.level == null || mc.player == null || mc.getConnection() == null || mc.getOverlay() != null) return;
            ticks++;
            if (!initialized) { Files.createDirectories(output); initialized = true; manifest(); }
            Step step = steps.get(index);
            if (!runningStep) {
                runningStep = true; startedTick = ticks; stableTicks = 0; renderFrames = 0; captureFinished = false;
                System.out.println("IIM_VISUAL_STEP: " + (index + 1) + "/" + steps.size() + " " + step.name());
                step.begin().run();
            }
            if (ticks - startedTick > 1200) throw new IllegalStateException("Scenario timed out: " + step.name() + "; " + state());
            if (pendingCapture) return;
            if (captureFinished) { completeStep(); return; }
            if (step.ready().getAsBoolean()) stableTicks++; else stableTicks = 0;
            if (stableTicks >= 8) {
                if (step.capture() == null) completeStep();
                else { pendingCapture = true; renderFrames = 0; }
            }
        } catch (Throwable failure) { fail(failure); }
    }

    private void opening(ScreenEvent.Opening event) {
        if (!wantUnknown || mc.player == null) return;
        if (event.getNewScreen() != null && event.getNewScreen().getClass() == ContainerScreen.class) {
            ContainerScreen original = (ContainerScreen) event.getNewScreen();
            event.setNewScreen(new UnknownFixtureScreen((ChestMenu) original.getMenu(), mc.player.getInventory()));
        }
    }

    private void frame(RenderFrameEvent.Post ignored) {
        if (finished || !pendingCapture || mc.getOverlay() != null || mc.level == null) return;
        try {
            if (++renderFrames < 3) return;
            Step step = steps.get(index);
            if (!step.ready().getAsBoolean()) { renderFrames = 0; return; }
            Path path = output.resolve(step.capture() + ".png");
            int width, height, distinct;
            Map<String, Object> nativePixels = null;
            try (NativeImage frame = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
                width = frame.getWidth(); height = frame.getHeight();
                if (width < 320 || height < 240) throw new IllegalStateException("Framebuffer was unexpectedly small");
                java.util.HashSet<Integer> colors = new java.util.HashSet<>();
                for (int y = 0; y < height; y += Math.max(1, height / 40))
                    for (int x = 0; x < width; x += Math.max(1, width / 40)) colors.add(frame.getPixelRGBA(x, y));
                distinct = colors.size();
                if (distinct < 8) throw new IllegalStateException("Framebuffer does not contain a useful rendered scene");
                frame.writeToFile(path);
                if (step.capture().equals("01-collapsed-safe-opener")) captureNativePanelBaseline(frame);
                if (step.capture().equals("08-coordinated-container-shift") || step.capture().equals("09-gui-scale-three"))
                    nativePixels = compareNativePanelPixels(frame);
            }
            if (!Files.isRegularFile(path) || Files.size(path) < 4096) throw new IllegalStateException("Framebuffer PNG was not written correctly");
            Map<String, Object> capture = new LinkedHashMap<>();
            capture.put("file", path.getFileName().toString()); capture.put("scenario", step.name());
            capture.put("scope", "isolated-actual-minecraft-visual-demo"); capture.put("note", step.scopeNote());
            capture.put("original_framebuffer_capture", true); capture.put("image_modified_after_capture", false);
            capture.put("pixel_width", width); capture.put("pixel_height", height); capture.put("sampled_distinct_colors", distinct);
            capture.put("png_bytes", Files.size(path)); capture.put("sha256", sha256(path));
            capture.put("source_commit", System.getProperty("iim.test.commit", "unspecified"));
            capture.put("actions_run", System.getProperty("iim.test.run", "unspecified"));
            capture.put("candidate_jar", System.getProperty("iim.test.jarName", "unspecified"));
            capture.put("candidate_jar_sha256", System.getProperty("iim.test.jarSha256", "unspecified"));
            capture.put("captured_at_utc", Instant.now().toString()); capture.put("state", state());
            capture.put("gui_scale", mc.getWindow().getGuiScale()); capture.put("requested_gui_scale", mc.options.guiScale().get());
            capture.put("gui_width", mc.getWindow().getGuiScaledWidth()); capture.put("gui_height", mc.getWindow().getGuiScaledHeight());
            capture.put("fullscreen", mc.getWindow().isFullscreen()); capture.put("screen_class", mc.screen.getClass().getName());
            capture.put("menu_id", mc.player.containerMenu.containerId); capture.put("catalog_authoritative", ClientCatalog.INSTANCE.authoritative());
            if (step.capture().equals("01-collapsed-safe-opener")) capture.put("native_panel_pixel_baseline", Map.of(
                    "host_x", container().getGuiLeft(), "host_y", container().getGuiTop(),
                    "reference_pixels", List.copyOf(nativePanelBaseline)));
            if (bool(panel(), "guide")) capture.put("visible_guide_sources", ClientGuide.INSTANCE.sources(editor().getValue()));
            if (nativePixels != null) capture.put("native_panel_pixel_assertion", nativePixels);
            captures.add(capture); manifest();
            if (nativePixels != null && !Boolean.TRUE.equals(nativePixels.get("passed")))
                throw new IllegalStateException("Native chest background did not align with its moved slots: " + nativePixels);
            System.out.println("IIM_VISUAL_CAPTURE: " + path.getFileName() + " " + width + "x" + height + " sha256=" + capture.get("sha256"));
            pendingCapture = false; captureFinished = true;
        } catch (Throwable failure) { fail(failure); }
    }

    private void captureNativePanelBaseline(NativeImage frame) {
        if (mc.screen.getClass() != ContainerScreen.class || expanded())
            throw new IllegalStateException("Native panel pixel baseline must come from the real collapsed chest");
        nativePanelBaseline.clear();
        // The last chest row is empty in this fixture. Include both bright and
        // dark slot edges plus their opaque center, rather than sampling a large
        // flat area that might coincidentally match the world or IIM background.
        int[][] offsets = {{-1, 8}, {0, 0}, {8, 8}, {16, 8}, {8, 16}};
        for (int slotId = 18; slotId < 27; slotId++) {
            var slot = container().getMenu().getSlot(slotId);
            if (!slot.getItem().isEmpty()) throw new IllegalStateException("Pixel baseline chest row must be empty");
            for (int[] offset : offsets) addNativePixel(frame, "empty chest slot " + slotId,
                    slot.x + offset[0], slot.y + offset[1]);
        }
        int w = container().getXSize(), h = container().getYSize();
        for (int[] point : new int[][] {{3, 3}, {w - 4, 3}, {3, h / 2}, {w - 4, h / 2},
                {3, h - 4}, {w - 4, h - 4}, {w / 2, h - 4}})
            addNativePixel(frame, "opaque panel border", point[0], point[1]);
        long distinct = nativePanelBaseline.stream().map(NativePanelPixel::rgba).distinct().count();
        if (distinct < 3) throw new IllegalStateException("Native panel baseline lacks distinct slot/background shading");
        checks.add("Captured 52 native slot-edge/center and opaque-border pixel references from original screenshot 01; distinct colors=" + distinct);
    }

    private void addNativePixel(NativeImage frame, String region, int x, int y) {
        nativePanelBaseline.add(new NativePanelPixel(region, x, y,
                guiPixel(frame, container().getGuiLeft() + x, container().getGuiTop() + y)));
    }

    private Map<String, Object> compareNativePanelPixels(NativeImage frame) {
        if (nativePanelBaseline.size() != 52 || mc.screen.getClass() != ContainerScreen.class || !plan().docked())
            throw new IllegalStateException("A native chest pixel comparison needs its exact baseline and docked screen");
        List<Map<String, Object>> mismatches = new ArrayList<>();
        for (NativePanelPixel expected : nativePanelBaseline) {
            int actual = guiPixel(frame, container().getGuiLeft() + expected.x(), container().getGuiTop() + expected.y());
            if (actual != expected.rgba()) mismatches.add(Map.of("region", expected.region(),
                    "local_x", expected.x(), "local_y", expected.y(),
                    "expected_rgba", Integer.toUnsignedString(expected.rgba(), 16),
                    "actual_rgba", Integer.toUnsignedString(actual, 16)));
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("passed", mismatches.isEmpty()); result.put("reference", "01-collapsed-safe-opener.png");
        result.put("comparison", "Exact original-framebuffer pixels at GUI-pixel centers of empty chest-slot edges/centers and opaque panel border");
        result.put("sample_count", nativePanelBaseline.size()); result.put("mismatch_count", mismatches.size());
        result.put("host_x", container().getGuiLeft()); result.put("host_y", container().getGuiTop());
        result.put("natural_host_x", (mc.getWindow().getGuiScaledWidth() - container().getXSize()) / 2);
        result.put("mismatches", mismatches);
        return result;
    }

    private int guiPixel(NativeImage frame, int guiX, int guiY) {
        // Projection uses ceil-rounded GUI dimensions; scaling by framebuffer
        // dimensions also handles odd widths at GUI scale three accurately.
        int x = (int) Math.floor((guiX + 0.5) * frame.getWidth() / mc.getWindow().getGuiScaledWidth());
        int y = (int) Math.floor((guiY + 0.5) * frame.getHeight() / mc.getWindow().getGuiScaledHeight());
        if (x < 0 || y < 0 || x >= frame.getWidth() || y >= frame.getHeight())
            throw new IllegalStateException("Native panel reference escaped the actual framebuffer");
        return frame.getPixelRGBA(x, y);
    }

    private void completeStep() {
        checks.add(steps.get(index).name() + ": passed scenario assertions");
        index++; runningStep = false; pendingCapture = false; captureFinished = false;
    }
    private void succeed() throws Exception {
        if (captures.size() != 14) throw new IllegalStateException("Expected fourteen actual screenshots, got " + captures.size());
        status = "passed"; finished = true; manifest();
        Files.writeString(output.resolve("visual-status.txt"), "IIM_VISUAL_CHECK_PASS: 14 original actual Minecraft framebuffer screenshots; isolated baseline demo, not full-pack verification\n", StandardCharsets.UTF_8);
        System.out.println("IIM_VISUAL_CHECK_PASS: 14 original actual Minecraft framebuffer screenshots; isolated baseline demo, not full-pack verification");
        mc.stop();
    }
    private void fail(Throwable error) {
        if (finished) return;
        failure = error.toString(); status = "failed"; finished = true; pendingCapture = false;
        error.printStackTrace();
        try {
            Files.createDirectories(output); manifest();
            Files.writeString(output.resolve("visual-status.txt"), "IIM_VISUAL_CHECK_FAIL: " + failure + "\n", StandardCharsets.UTF_8);
        } catch (Exception writeFailure) { writeFailure.printStackTrace(); }
        System.out.println("IIM_VISUAL_CHECK_FAIL: " + failure);
        mc.stop();
    }
    private void manifest() throws Exception {
        Map<String, Object> manifest = new LinkedHashMap<>();
        manifest.put("format", 1); manifest.put("status", status); manifest.put("scope", "isolated-actual-minecraft-visual-demo");
        manifest.put("minecraft", "1.21.1"); manifest.put("full_pack_verified", false);
        manifest.put("not_verified_here", List.of("Cobblemon Unyielding full pack", "actual Storage Plus screens", "EMI/JEI coexistence", "Cobblemon vitamin rendering"));
        manifest.put("renderer", "Actual Minecraft framebuffer; Xvfb/software OpenGL on the existing free hosted Actions workflow");
        manifest.put("runtime_code_identity", "ModDev client/server load main source-set output compiled from the recorded commit; candidate JAR identity is linked, not claimed loaded as a JAR file");
        manifest.put("test_input", "NeoForge screen input events; test-only in-memory Show Recipes binding O; production default remains Alt+R");
        manifest.put("initial_notification_wait_seconds", 20);
        manifest.put("source_commit", System.getProperty("iim.test.commit", "unspecified"));
        manifest.put("actions_run", System.getProperty("iim.test.run", "unspecified"));
        manifest.put("candidate_jar", System.getProperty("iim.test.jarName", "unspecified"));
        manifest.put("candidate_jar_sha256", System.getProperty("iim.test.jarSha256", "unspecified"));
        manifest.put("loaded_mods", ModList.get().getMods().stream().map(mod -> mod.getModId() + "@" + mod.getVersion()).sorted().toList());
        manifest.put("completed_assertions", List.copyOf(checks)); manifest.put("captures", List.copyOf(captures));
        manifest.put("lifecycle", lifecycleStarted ? lifecycle.evidence() : Map.of("status", "not_started"));
        manifest.put("failure", failure); manifest.put("headless_results_are_not_screenshots", true);
        Files.writeString(output.resolve("visual-manifest.json"), JSON.toJson(manifest), StandardCharsets.UTF_8);
    }

    private void command(String suffix) { mc.getConnection().sendCommand("iim_visual " + suffix); }
    private void resize(int width, int height, int scale) {
        mc.options.guiScale().set(scale); mc.getWindow().setWindowed(width, height); mc.resizeDisplay();
        GLFW.glfwSetCursorPos(mc.getWindow().getWindow(), 2, 2);
    }
    private void key(int key, int modifiers) {
        Screen screen = mc.screen;
        if (screen == null) throw new IllegalStateException("No screen for key input");
        var press = new ScreenEvent.KeyPressed.Pre(screen, key, 0, modifiers);
        if (!NeoForge.EVENT_BUS.post(press).isCanceled()) screen.keyPressed(key, 0, modifiers);
        var release = new ScreenEvent.KeyReleased.Pre(screen, key, 0, modifiers);
        if (!NeoForge.EVENT_BUS.post(release).isCanceled()) screen.keyReleased(key, 0, modifiers);
    }
    private void click(Rect box, int button) { click(box.x() + box.width() / 2.0, box.y() + box.height() / 2.0, button); }
    private void click(double x, double y, int button) {
        Screen screen = mc.screen;
        GLFW.glfwSetCursorPos(mc.getWindow().getWindow(), x * mc.getWindow().getGuiScale(), y * mc.getWindow().getGuiScale());
        var press = new ScreenEvent.MouseButtonPressed.Pre(screen, x, y, button);
        if (!NeoForge.EVENT_BUS.post(press).isCanceled()) screen.mouseClicked(x, y, button);
        var release = new ScreenEvent.MouseButtonReleased.Pre(screen, x, y, button);
        if (!NeoForge.EVENT_BUS.post(release).isCanceled()) screen.mouseReleased(x, y, button);
    }
    private void search(String text) {
        key(GLFW.GLFW_KEY_F, GLFW.GLFW_MOD_CONTROL);
        key(GLFW.GLFW_KEY_END, 0);
        int previous = editor().getValue().length();
        for (int i = 0; i < previous; i++) key(GLFW.GLFW_KEY_BACKSPACE, 0);
        for (char c : text.toCharArray()) {
            var typed = new ScreenEvent.CharacterTyped.Pre(mc.screen, c, 0);
            if (!NeoForge.EVENT_BUS.post(typed).isCanceled()) mc.screen.charTyped(c, 0);
        }
        key(GLFW.GLFW_KEY_ENTER, 0);
    }
    private void returnToItems() {
        if (editor().isFocused()) key(GLFW.GLFW_KEY_TAB, 0);
        key(GLFW.GLFW_KEY_R, 0);
        key(GLFW.GLFW_KEY_BACKSPACE, 0);
    }
    @SuppressWarnings("unchecked") private List<ItemIndex.Entry> matches() { return (List<ItemIndex.Entry>) field(panel(), "matches"); }
    private int match(String id) {
        if (panel() == null) return -1;
        List<ItemIndex.Entry> entries = matches();
        for (int i = 0; i < entries.size(); i++) if (entries.get(i).id().equals(id)) return i;
        return -1;
    }
    private void select(String id, boolean uses) {
        int index = match(id); if (index < 0) throw new IllegalStateException("Search did not expose " + id);
        Rect area = bounds(); int columns = Math.min(10, Math.max(1, (area.width() - 14) / 20));
        int rows = Math.min(8, Math.max(1, (area.height() - 113) / 20));
        if (index >= Math.min(80, columns * rows)) throw new IllegalStateException("Fixture item unexpectedly requires another result page");
        int x0 = area.x() + (area.width() - columns * 20) / 2;
        click(x0 + (index % columns) * 20 + 9, area.y() + 71 + (index / columns) * 20 + 9, uses ? 1 : 0);
    }
    @SuppressWarnings("unchecked") private List<DisplayRecipe> recipes() { return (List<DisplayRecipe>) field(panel(), "recipes"); }
    private DisplayRecipe currentRecipe() { return recipes().get((Integer) field(panel(), "recipePage")); }
    private void chooseRecipe(String id) {
        int found = -1;
        for (int i = 0; i < recipes().size(); i++) if (recipes().get(i).id().toString().equals(id)) { found = i; break; }
        if (found < 0) throw new IllegalStateException("Missing actual recipe " + id);
        int current = (Integer) field(panel(), "recipePage");
        for (int i = 0; i < Math.floorMod(found - current, recipes().size()); i++) key(GLFW.GLFW_KEY_RIGHT, 0);
    }
    private void clickNativeSlot(int slotId) {
        var screen = container(); var slot = screen.getMenu().getSlot(slotId);
        click(screen.getGuiLeft() + slot.x + 8, screen.getGuiTop() + slot.y + 8, 0);
    }
    private Object session() { return field(IimClient.class, "active"); }
    private Object panel() { Object session = session(); return session == null ? null : field(session, "panel"); }
    private boolean expanded() { Object session = session(); return session != null && bool(session, "expanded"); }
    private Rect opener() { return (Rect) field(session(), "opener"); }
    private Rect bounds() { return (Rect) field(panel(), "bounds"); }
    private LayoutPlanner.Plan plan() { return (LayoutPlanner.Plan) field(session(), "plan"); }
    private EditBox editor() { return (EditBox) field(panel(), bool(panel(), "guide") ? "guideSearch" : "search"); }
    private boolean selected(String id) { return panel() != null && ClientCatalog.id((ItemStack) field(panel(), "selected")).equals(id); }
    private boolean guideReady() { return "ready".equals(ClientGuide.INSTANCE.status()) && !ClientGuide.INSTANCE.collecting(); }
    private AbstractContainerScreen<?> container() { return (AbstractContainerScreen<?>) mc.screen; }
    private int inventoryCount(net.minecraft.world.item.Item item) {
        return mc.player == null ? -1 : mc.player.getInventory().items.stream().filter(stack -> stack.is(item)).mapToInt(ItemStack::getCount).sum();
    }
    private int gridCount(net.minecraft.world.item.Item item) {
        int count = 0;
        for (int i = 1; i <= 9; i++) if (mc.player.containerMenu.getSlot(i).getItem().is(item)) count += mc.player.containerMenu.getSlot(i).getItem().getCount();
        return count;
    }
    private String inventorySnapshot() {
        StringBuilder text = new StringBuilder();
        for (var slot : mc.player.containerMenu.slots) {
            ItemStack stack = slot.getItem(); text.append(BuiltInRegistries.ITEM.getKey(stack.getItem())).append(':').append(stack.getCount()).append(';');
        }
        return text.toString();
    }
    private String state() {
        return "screen=" + (mc.screen == null ? "none" : mc.screen.getClass().getSimpleName())
                + ", expanded=" + expanded() + ", layout=" + (session() == null ? "none" : plan().mode())
                + ", gui=" + mc.getWindow().getGuiScaledWidth() + "x" + mc.getWindow().getGuiScaledHeight()
                + ", recipes=" + ClientCatalog.INSTANCE.all().size() + ", guide=" + ClientGuide.INSTANCE.status();
    }
    private static boolean bool(Object object, String name) { return object != null && Boolean.TRUE.equals(field(object, name)); }
    private static Object field(Object object, String name) {
        if (object == null) return null;
        try {
            Class<?> type = object instanceof Class<?> clazz ? clazz : object.getClass();
            Field field = type.getDeclaredField(name); field.setAccessible(true);
            return field.get(object instanceof Class<?> ? null : object);
        } catch (ReflectiveOperationException error) { throw new IllegalStateException("Fixture state accessor changed: " + name, error); }
    }
    private static String sha256(Path path) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(path)));
    }
}
