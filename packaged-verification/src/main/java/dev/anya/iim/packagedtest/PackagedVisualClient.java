package dev.anya.iim.packagedtest;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.mojang.blaze3d.platform.NativeImage;
import dev.anya.iim.Iim;
import dev.anya.iim.client.ClientCatalog;
import dev.anya.iim.client.ClientGuide;
import dev.anya.iim.client.ClientPreferences;
import dev.anya.iim.client.IimClient;
import dev.anya.iim.client.ItemIndex;
import dev.anya.iim.core.LayoutPlanner;
import dev.anya.iim.core.LayoutPlanner.Rect;
import dev.anya.iim.recipe.DisplayRecipe;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HexFormat;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.BrewingStandScreen;
import net.minecraft.client.gui.screens.inventory.CraftingScreen;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.inventory.BrewingStandMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.phys.BlockHitResult;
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
 * Hosted-only, packaged-JAR verification. Every navigation/key/button/slot action
 * is sent through X11/GLFW as real OS input. Reflection only observes state or
 * calls the audited public Storage/EMI geometry and search accessors. It never
 * replaces a screen, writes production state, or creates screenshot pixels.
 */
@Mod(value = PackagedFixtures.ID, dist = Dist.CLIENT)
public final class PackagedVisualClient {
    private static final Gson JSON = new GsonBuilder().setPrettyPrinting().create();
    private static final String STORAGE_SCREEN = "dev.anya.storage.Client$Screen";
    private static final String PROTEIN_RECIPE = "cobblemon:brewing_stand/protein_in_brewing_stand";
    private static final String CURSOR_REFUSAL = "Put down the item on your cursor before filling.";
    private static final String PRIOR_PACKAGED_RUN = "https://github.com/WeepingAngeIs/zIntelligent-Interface-Manager/actions/runs/46809789741";
    private final Minecraft mc = Minecraft.getInstance();
    private final Path output = Path.of(System.getProperty("iim.packaged.output", "build/evidence/packaged")).toAbsolutePath();
    private final String selectedGroups = System.getProperty("iim.packaged.groups", "all");
    private final boolean guideOnly = selectedGroups.equals("guide-only");
    private final boolean textOnly = selectedGroups.equals("text-only");
    private final boolean searchInputOnly = selectedGroups.equals("search-input");
    private final boolean fillRecoveryOnly = selectedGroups.equals("fill-recovery");
    private final boolean worldVisibleOnly = selectedGroups.equals("world-visible");
    private final boolean guideChestOnly = selectedGroups.equals("guide-chest");
    private final boolean fillShortageOnly = selectedGroups.equals("fill-shortage");
    private final boolean fillPartialOnly = selectedGroups.equals("fill-partial");
    private final boolean focusOnly = selectedGroups.equals("focus") || textOnly || searchInputOnly || worldVisibleOnly;
    private final boolean focusBaseline = System.getProperty("iim.focus.phase", "candidate").equals("baseline");
    private final int expectedCaptures = fillPartialOnly ? 5 : fillShortageOnly ? 4 : guideChestOnly ? 5 : worldVisibleOnly ? 13 : fillRecoveryOnly ? 7 : searchInputOnly ? 4 : textOnly ? 3 : focusOnly ? (focusBaseline ? 5 : 9) : guideOnly ? 3 : 13;
    private String snapshotNotice = "", snapshotText = "";
    private long snapshotRevision, snapshotStarted;
    private final long launched = System.nanoTime();
    private final List<Step> steps = new ArrayList<>();
    private final List<Map<String, Object>> results = new ArrayList<>();
    private final List<Map<String, Object>> captures = new ArrayList<>();
    private final List<Map<String, Object>> failures = new ArrayList<>();
    private final List<Map<String, Object>> serverEvents = new ArrayList<>();
    private final List<Map<String, Object>> inputs = new ArrayList<>();
    private final Map<String, Object> runtime = new LinkedHashMap<>();
    private final Map<Screen, Integer> initializations = new IdentityHashMap<>();
    private final Map<String, Integer> successfulServerStages = new LinkedHashMap<>();
    private final Deque<List<String>> inputQueue = new ArrayDeque<>();
    private PackagedFixtures.Status serverStatus;
    private Process inputProcess;
    private long inputStarted, stepStarted, quietStarted;
    private int stepIndex, stableTicks, renderFrames, openingEvents, serverSequence, awaitedSequence, handledServerSequence;
    private int initialLogs, priorScroll;
    private boolean runtimeVerified, stepRunning, capturePending, captureDone, finished, failureCapturePending, fatalFailure;
    private String status = "running", failureCaptureName = "";
    private String awaitedStage = "";
    private StorageContext retained;
    private GuideContext retainedGuide;
    private final List<Map<String, Object>> guideClicks = new ArrayList<>();
    private final List<Map<String, Object>> searchSamples = new ArrayList<>();
    private final List<Double> searchFrameIntervals = new ArrayList<>();
    private Object searchIndexSnapshot;
    private long searchIndexRevision, searchSampleStarted, searchSerialBefore, searchLastFrame;
    private int searchIndexSize, searchQueuePeak, searchActivePeak;
    private boolean searchSampleActive, searchSampleRecorded;
    private String searchSampleLabel = "", searchSampleKind = "", searchExpectedQuery = "", searchExpectedItem = "";
    private int searchExpectedCount;
    private int recoverySlot = -1;
    private String recoveryInventoryBefore = "", recoveryHeldInventory = "";
    private ItemStack recoveryHeldStack = ItemStack.EMPTY;
    private final Map<String, Map<String, Object>> recoveryObservations = new LinkedHashMap<>();
    private final List<Map<String, Object>> recoveryClicks = new ArrayList<>();
    private final Map<String, Map<String, Object>> toggleRecoveryObservations = new LinkedHashMap<>();
    private final List<Map<String, Object>> visibilityClicks = new ArrayList<>();
    private final Map<String, Map<String, Object>> visibilityReturns = new LinkedHashMap<>();
    private Map<String, Object> visibilityResize = Map.of();
    private int visibilityAccentBefore;
    private LayoutPlanner.Side visibilitySideBefore;
    private boolean visibilitySeparateBefore;
    private int guideStoneSlot = -1, guideLootCount;
    private String guideInventoryBefore = "";
    private final Map<String, Map<String, Object>> guideChestObservations = new LinkedHashMap<>();
    private static final String SHORTAGE_MESSAGE = "Missing ordinary ingredients. Modified item components are preserved; place those items manually.";
    private String shortageInventory = "", shortageFeedback = "";
    private final List<Map<String, Object>> shortageClicks = new ArrayList<>();
    private final Map<String, Map<String, Object>> shortageObservations = new LinkedHashMap<>();
    private static final String PARTIAL_REFUSAL = "Empty the crafting grid before filling. No items were moved.";
    private String partialInventory = "", partialGrid = "", partialFeedback = "";
    private int partialIronSlot = -1;
    private final List<Map<String, Object>> partialClicks = new ArrayList<>();
    private final Map<String, Map<String, Object>> partialObservations = new LinkedHashMap<>();

    private record Step(String group, String name, Runnable begin, BooleanSupplier ready, String capture, String note, long timeoutMillis) {}
    private record StorageContext(Screen screen, int menuId, int storageSession, String query, int firstSlot,
                                  boolean drawer, int initCount, int openingCount, String inventory) {}
    private record GuideContext(Screen screen, Object menu, int menuId, int initCount, int openingCount) {}

    public PackagedVisualClient(IEventBus ignored) {
        require(Boolean.getBoolean("iim.packagedTest") && "true".equals(System.getenv("GITHUB_ACTIONS")),
                "The packaged client probe is restricted to its explicit free hosted fixture");
        require(selectedGroups.equals("all") || guideOnly || guideChestOnly || fillShortageOnly || fillPartialOnly || focusOnly || fillRecoveryOnly, "Unknown packaged scenario selection: " + selectedGroups);
        try { Files.createDirectories(output); } catch (Exception error) { throw new IllegalStateException(error); }
        PackagedFixtures.setStatusReceiver(value -> {
            serverStatus = value; serverSequence++;
            if (!value.failed()) successfulServerStages.put(value.stage(), serverSequence);
            serverEvents.add(Map.of("received_at_utc", Instant.now().toString(), "status", value));
        });
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, this::tick);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, this::frame);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, (ScreenEvent.Opening event) -> openingEvents++);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, (ScreenEvent.Init.Post event) ->
                initializations.merge(event.getScreen(), 1, Integer::sum));
        if (fillPartialOnly) fillPartialScenarios(); else if (fillShortageOnly) fillShortageScenarios(); else if (guideChestOnly) guideChestScenarios(); else if (worldVisibleOnly) worldVisibilityScenarios(); else if (fillRecoveryOnly) fillRecoveryScenarios(); else if (searchInputOnly) searchInputScenarios(); else if (textOnly) textScenarios(); else if (focusOnly) focusScenarios(); else scenarios();
        if (guideOnly) steps.removeIf(step -> !List.of("bootstrap", "item-guide", "server-summary").contains(step.group()));
        manifest();
    }

    private void fillPartialScenarios() {
        step("bootstrap", "Prepare the compact partial-grid fixture", () -> { resize(1000, 750, 3); command("prepare"); },
            () -> serverAt("prepared") && mc.screen == null && ClientCatalog.INSTANCE.authoritative() && ItemIndex.INSTANCE.complete(), null,
            "Exact unchanged JAR/pins; ordinary survival inventory, unlocked effective pickaxe recipe and a named diamond sentinel set during preparation only.", 120_000);
        step("bootstrap", "Allow startup notifications to finish", () -> quietStarted = System.nanoTime(),
            () -> System.nanoTime() - quietStarted >= 20_000_000_000L, null, "Reuse all earlier positive-fill, shortage, cursor, Guide and visibility results.");
        step("fill-partial", "Open the actual native crafting table", () -> command("craft"),
            () -> mc.screen instanceof CraftingScreen && !expanded() && carriedEmpty() && nativeGridEmpty(), null,
            "Open one actual crafting menu; fixture commands do not populate its grid.");
        step("fill-partial", "Keep the actual EMI overlay populated", () -> edit(emiSearchBounds(), ""),
            () -> emiSearchText().isEmpty() && !emiSearchFocused(), null, "Approved exact overlays remain loaded and enabled.");
        step("fill-partial", "Pick up the existing iron stack normally", () -> {
            retainGuideContext();
            for (int i = 0; i < mc.player.containerMenu.slots.size(); i++) {
                var slot = mc.player.containerMenu.getSlot(i);
                if (slot.container == mc.player.getInventory() && slot.getItem().is(Items.IRON_INGOT)) { partialIronSlot = i; break; }
            }
            require(partialIronSlot >= 0, "Original iron inventory slot missing"); clickNativeSlot(partialIronSlot);
        }, () -> carried("minecraft:iron_ingot", 16), null, "Physical left click picks up the original sixteen ordinary ingots.");
        step("fill-partial", "Place the first compatible ingredient", () -> rightClickNativeSlot(1),
            () -> slotIs(1, "minecraft:iron_ingot", 1) && carried("minecraft:iron_ingot", 15), null,
            "One native right click places one ingot in the pickaxe's top-left position; no result is taken.");
        step("fill-partial", "Place the second compatible ingredient", () -> rightClickNativeSlot(3),
            () -> slotIs(3, "minecraft:iron_ingot", 1) && carried("minecraft:iron_ingot", 14)
                && mc.player.containerMenu.getSlot(0).getItem().isEmpty(), null,
            "One native right click places an ingot in the top-right position; the partial pattern has no output.");
        step("fill-partial", "Return remaining iron to its original inventory slot", () -> clickNativeSlot(partialIronSlot),
            () -> {
                if (!carriedEmpty() || inventoryCount("minecraft:iron_ingot") != 14) return false;
                partialInventory = componentInventorySnapshot(); partialGrid = componentGridSnapshot(); return partialNativeState();
            }, null, "Fourteen ingots remain available; sticks and all actual components stay in the inventory.");
        step("fill-partial", "Observe the compatible partial grid before Fill", () -> command("observe_partial"),
            () -> { if (!replyAfterCommand() || !partialNativeState()) return false; recordPartial("native-before"); return true; },
            "partial-01-native-before", "Server verifies two correct pickaxe positions, sufficient ingredients, empty result/cursor and original item/component totals.");
        step("fill-partial", "Open IIM through ordinary Alt+R", this::altR,
            this::partialCard, null, "The same native partial grid remains alive behind the compact world-visible card.");
        step("fill-partial", "Search the intended iron-pickaxe recipe", () -> searchIim("minecraft:iron_pickaxe"),
            () -> partialCard() && match("minecraft:iron_pickaxe") >= 0, null, "Actual item-search input.");
        step("fill-partial", "Select the intended recipe item", () -> select("minecraft:iron_pickaxe"),
            () -> partialCard() && selected("minecraft:iron_pickaxe") && recipeIndex("minecraft:iron_pickaxe") >= 0, null,
            "Use the active server recipe; no alternate or fabricated result.");
        step("fill-partial", "Read the selected active pickaxe recipe", () -> chooseRecipe("minecraft:iron_pickaxe"),
            () -> {
                if (!partialCard() || !currentRecipeIs("minecraft:iron_pickaxe") || !currentRecipe().transferable() || recoveryFillBounds() == null) return false;
                require(ClientCatalog.INSTANCE.feedback().isEmpty(), "Partial-grid attempt must not reuse stale feedback");
                require(currentRecipe().output().is(Items.IRON_PICKAXE) && currentRecipe().output().getCount() == 1, "Unintended selected output");
                recordPartial("before"); return true;
            }, "partial-02-before-fill", "One active pickaxe recipe and its actual Fill control; existing grid is compatible but incomplete.");
        step("fill-partial", "Attempt Fill once on the compatible partial grid", () -> {
            require(partialClicks.isEmpty() && partialCard() && currentRecipeIs("minecraft:iron_pickaxe"), "Only one partial-grid attempt is authorized");
            Rect box = recoveryFillBounds(); require(box != null, "Rendered Fill control missing");
            partialClicks.add(Map.of("rendered_hitbox", box, "menu_id", mc.player.containerMenu.containerId,
                "recipe_id", "minecraft:iron_pickaxe", "input", "physical native mouse click")); click(box);
        }, () -> {
            if (!partialCard() || !statusReadable() || !ClientCatalog.INSTANCE.feedback().equals(PARTIAL_REFUSAL)) return false;
            if (!shortageFooter().contains("Empty the crafting grid")) return false;
            partialFeedback = ClientCatalog.INSTANCE.feedback(); recordPartial("refused"); return true;
        }, "partial-03-refusal-footer", "Exact JAR's documented occupied-grid refusal is visible; the attempted automatic completion is unsupported.");
        step("fill-partial", "Read the complete occupied-grid refusal", () -> clickHit("Read full status"),
            () -> {
                if (!partialCard() || !detailsReadable(false)) return false;
                require(ClientCatalog.INSTANCE.feedback().equals(partialFeedback), "Refusal changed before reading");
                if (!shortageDetails().replaceAll("\\s+", "").contains(PARTIAL_REFUSAL.replaceAll("\\s+", ""))) return false;
                recordPartial("details"); return true;
            }, "partial-04-complete-refusal", "Native Details shows the full empty-grid instruction and confirms no items were moved.");
        step("fill-partial", "Return from Details normally", () -> clickHit("Return to the same view"),
            () -> partialCard() && !bool(panel(), "details") && currentRecipeIs("minecraft:iron_pickaxe"), null,
            "Keep the selected pickaxe and original native menu.");
        step("fill-partial", "Reveal the preserved original partial grid", () -> visibilityClick("Collapse / return"),
            () -> { if (expanded() || !partialNativeState()) return false; recordPartial("native-return"); return true; },
            "partial-05-native-unchanged", "Both original ingots remain in the same grid slots; fourteen remain in inventory, no result/cursor or unintended ingredient.");
        step("server-summary", "Compare every inventory and grid component on the server", () -> command("verify_partial"),
            () -> replyAfterCommand() && partialNativeState(), null,
            "All 41 inventory and nine grid slots must match their pre-fill state, including the named diamond sentinel and total original components.");
        step("server-summary", "Finish only the single occupied-grid attempt", () -> command("finish"),
            () -> serverStatus != null && serverSequence > awaitedSequence && serverStatus.finished(), null,
            "A safety/refusal check only: no automatic partial-grid completion or positive-fill rerun is claimed.");
    }

    private void rightClickNativeSlot(int index) {
        require(mc.screen instanceof AbstractContainerScreen<?>, "No native screen for ingredient placement");
        var screen = (AbstractContainerScreen<?>) mc.screen;
        var slot = screen.getMenu().getSlot(index);
        movePointer(screen.getGuiLeft() + slot.x + 8, screen.getGuiTop() + slot.y + 8); enqueue("click", "3");
    }
    private String componentInventorySnapshot() {
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < mc.player.getInventory().getContainerSize(); i++) {
            ItemStack stack = mc.player.getInventory().getItem(i);
            s.append(i).append(':').append(stackId(stack)).append(':').append(stack.getCount()).append(':').append(stack.getComponentsPatch()).append(';');
        }
        return s.toString();
    }
    private String componentGridSnapshot() {
        StringBuilder s = new StringBuilder();
        for (int i = 1; i <= 9; i++) {
            ItemStack stack = mc.player.containerMenu.getSlot(i).getItem();
            s.append(i).append(':').append(stackId(stack)).append(':').append(stack.getCount()).append(':').append(stack.getComponentsPatch()).append(';');
        }
        return s.toString();
    }
    private boolean partialNativeState() {
        guideContextIntact();
        require(!partialInventory.isEmpty() && componentInventorySnapshot().equals(partialInventory)
            && componentGridSnapshot().equals(partialGrid), "Partial-grid attempt changed inventory/grid item components");
        require(carriedEmpty() && mc.player.containerMenu.getSlot(0).getItem().isEmpty(), "Unexpected cursor or crafting result");
        for (int i = 1; i <= 9; i++) require(i == 1 || i == 3 ? slotIs(i, "minecraft:iron_ingot", 1)
            : mc.player.containerMenu.getSlot(i).getItem().isEmpty(), "Unintended partial-grid ingredient in slot " + i);
        require(inventoryCount("minecraft:iron_ingot") == 14 && inventoryCount("minecraft:stick") == 32
            && inventoryCount("minecraft:iron_pickaxe") == 0, "Partial-grid inventory quantities differ");
        require(mc.player.getInventory().getItem(4).getHoverName().getString().equals(PartialFillFixture.SENTINEL), "Named component sentinel changed");
        return true;
    }
    private boolean partialCard() {
        if (!expanded() || !separate() || mc.getWindow().getGuiScale() != 3) return false;
        require(bounds().equals(new Rect(41, 10, 252, 230)), "Unchanged compact world-visible card geometry differs");
        return partialNativeState();
    }
    private void recordPartial(String stage) {
        Map<String, Object> r = new LinkedHashMap<>(uiEvidence());
        r.put("feedback", ClientCatalog.INSTANCE.feedback()); r.put("inventory_with_components", componentInventorySnapshot());
        r.put("grid_with_components", componentGridSnapshot()); r.put("inventory_unchanged", componentInventorySnapshot().equals(partialInventory));
        r.put("grid_unchanged", componentGridSnapshot().equals(partialGrid)); r.put("same_native_context", mc.screen == retainedGuide.screen() && mc.player.containerMenu == retainedGuide.menu());
        r.put("inventory_iron_ingots", inventoryCount("minecraft:iron_ingot")); r.put("grid_iron_ingots", gridCount("minecraft:iron_ingot"));
        r.put("inventory_sticks", inventoryCount("minecraft:stick")); r.put("pickaxes", inventoryCount("minecraft:iron_pickaxe"));
        r.put("output_and_cursor_empty", carriedEmpty() && mc.player.containerMenu.getSlot(0).getItem().isEmpty());
        r.put("sentinel_custom_name", mc.player.getInventory().getItem(4).getHoverName().getString());
        if (expanded()) {
            r.put("panel_bounds", bounds()); r.put("details_visible", bool(panel(), "details")); r.put("visible_footer", shortageFooter());
            if (bool(panel(), "details")) { r.put("visible_details", shortageDetails()); r.put("complete_details", read(panel(), "detailsFullText")); }
        }
        partialObservations.putIfAbsent(stage, r);
    }

    private void fillShortageScenarios() {
        step("bootstrap", "Prepare the existing compact shortage fixture", () -> { resize(1000, 750, 3); command("prepare"); },
            () -> serverAt("prepared") && mc.screen == null && ClientCatalog.INSTANCE.authoritative() && ItemIndex.INSTANCE.complete(), null,
            "Exact unchanged JAR and approved pins; ordinary survival inventory contains sixteen iron ingots and no chest. Hopper unlocked during setup.", 120_000);
        step("bootstrap", "Allow startup notifications to finish", () -> quietStarted = System.nanoTime(),
            () -> System.nanoTime() - quietStarted >= 20_000_000_000L, null, "Reuse completed fill, cursor, Guide and visibility matrices.");
        step("fill-shortage", "Open the actual native crafting table", () -> command("craft"),
            () -> mc.screen instanceof CraftingScreen && !expanded() && carriedEmpty() && nativeGridEmpty(), null,
            "One supported native menu, empty grid/result/cursor; no direct production fill call.");
        step("fill-shortage", "Keep the actual EMI overlay populated", () -> edit(emiSearchBounds(), ""),
            () -> emiSearchText().isEmpty() && !emiSearchFocused(), null, "Previously approved exact overlays remain loaded and enabled.");
        step("fill-shortage", "Open the ordinary IIM entry point", () -> { retainGuideContext(); shortageInventory = inventorySnapshot(); altR(); },
            this::shortageCard, null, "Actual Alt+R opens the compact world-visible card over the same native menu.");
        step("fill-shortage", "Search the supported hopper recipe", () -> searchIim("minecraft:hopper"),
            () -> shortageCard() && match("minecraft:hopper") >= 0, null, "Native item-search input.");
        step("fill-shortage", "Select the hopper result", () -> select("minecraft:hopper"),
            () -> shortageCard() && selected("minecraft:hopper") && recipeIndex("minecraft:hopper") >= 0, null,
            "Select a real active server recipe with some ingredients available and one ingredient absent.");
        step("fill-shortage", "Read the unlocked active hopper recipe", () -> chooseRecipe("minecraft:hopper"),
            () -> {
                if (!shortageCard() || !currentRecipeIs("minecraft:hopper") || !currentRecipe().transferable() || recoveryFillBounds() == null) return false;
                require(ClientCatalog.INSTANCE.feedback().isEmpty(), "The request must not reuse stale fill feedback");
                recordShortage("before"); return true;
            }, "shortage-01-before-fill", "The actual Fill button is available; sixteen iron are present, chest and hopper are absent.");
        step("fill-shortage", "Attempt Fill once with the chest missing", () -> {
            require(shortageClicks.isEmpty() && shortageCard() && currentRecipeIs("minecraft:hopper"), "Only one ordinary shortage attempt is authorized");
            Rect box = recoveryFillBounds(); require(box != null, "Rendered server-validated Fill control missing");
            shortageClicks.add(Map.of("rendered_hitbox", box, "menu_id", mc.player.containerMenu.containerId,
                "recipe_id", "minecraft:hopper", "input", "physical native mouse click"));
            click(box);
        }, () -> {
            if (!shortageCard() || !statusReadable()) return false;
            String feedback = ClientCatalog.INSTANCE.feedback();
            if (!feedback.startsWith(SHORTAGE_MESSAGE + " Missing: 1 × ") || !feedback.contains("Chest")) return false;
            if (!shortageFooter().contains("Missing ordinary ingredients")) return false;
            shortageFeedback = feedback; recordShortage("refused"); return true;
        }, "shortage-02-shortage-feedback", "The real server shortage appears in the footer; no available iron moves and no result is created.");
        step("fill-shortage", "Read the complete missing-ingredient notice", () -> clickHit("Read full status"),
            () -> {
                if (!shortageCard() || !detailsReadable(false)) return false;
                require(ClientCatalog.INSTANCE.feedback().equals(shortageFeedback), "Shortage response changed before being read");
                String visible = shortageDetails();
                if (!visible.replaceAll("\\s+", "").contains(shortageFeedback.replaceAll("\\s+", ""))) return false;
                recordShortage("details"); return true;
            }, "shortage-03-complete-feedback", "The actual Details button exposes the entire server response, including the missing chest, within visible compact rows.");
        step("fill-shortage", "Return from Details normally", () -> clickHit("Return to the same view"),
            () -> shortageCard() && !bool(panel(), "details") && currentRecipeIs("minecraft:hopper"), null,
            "Native Back control retains the recipe and original crafting context.");
        step("fill-shortage", "Reveal the unchanged native grid and inventory", () -> visibilityClick("Collapse / return"),
            () -> { if (expanded() || !shortageNativeState()) return false; recordShortage("native-return"); return true; },
            "shortage-04-native-unchanged", "All original items remain in their slots; native grid/result/cursor are empty and no hopper exists.");
        step("server-summary", "Verify every original slot and component on the server", () -> command("verify_shortage"),
            () -> replyAfterCommand() && shortageNativeState(), null,
            "Independent server snapshot checks every inventory slot, count and component in the same valid native menu.");
        step("server-summary", "Finish only the single shortage attempt", () -> command("finish"),
            () -> serverStatus != null && serverSequence > awaitedSequence && serverStatus.finished(), null,
            "No successful-fill control, cursor retry, Storage, Protein, source, performance or broad visibility matrix repeats.");
    }

    private boolean shortageNativeState() {
        guideContextIntact();
        require(carriedEmpty() && nativeGridEmpty() && inventorySnapshot().equals(shortageInventory), "Shortage path changed the original native inventory/grid/result/cursor");
        require(inventoryCount("minecraft:iron_ingot") == 16 && inventoryCount("minecraft:chest") == 0 && inventoryCount("minecraft:hopper") == 0,
            "Shortage path consumed available iron or created output");
        return true;
    }
    private boolean shortageCard() {
        if (!expanded() || !separate() || mc.getWindow().getGuiScale() != 3) return false;
        require(bounds().equals(new Rect(41, 10, 252, 230)), "Unchanged compact world-visible card geometry differs");
        return shortageNativeState();
    }
    private static String renderedLines(List<?> lines, int start, int count) {
        StringBuilder text = new StringBuilder();
        for (int i = start; i < Math.min(lines.size(), start + count); i++) {
            ((net.minecraft.util.FormattedCharSequence) lines.get(i)).accept((index, style, cp) -> { text.appendCodePoint(cp); return true; });
            text.append('\n');
        }
        return text.toString();
    }
    private String shortageFooter() { return renderedLines((List<?>) read(panel(), "statusVisible"), 0, 2); }
    private String shortageDetails() { return renderedLines((List<?>) read(panel(), "detailLines"), (Integer) read(panel(), "detailsScroll"), (Integer) read(panel(), "detailVisibleRows")); }
    private void recordShortage(String stage) {
        Map<String, Object> row = new LinkedHashMap<>(uiEvidence());
        row.put("feedback", ClientCatalog.INSTANCE.feedback()); row.put("inventory", inventorySnapshot());
        row.put("iron_ingots", inventoryCount("minecraft:iron_ingot")); row.put("chests", inventoryCount("minecraft:chest")); row.put("hoppers", inventoryCount("minecraft:hopper"));
        row.put("same_native_context", mc.screen == retainedGuide.screen() && mc.player.containerMenu == retainedGuide.menu());
        row.put("grid_output_cursor_empty", nativeGridEmpty() && carriedEmpty()); row.put("inventory_unchanged", inventorySnapshot().equals(shortageInventory));
        row.put("panel_bounds", bounds()); row.put("details_visible", bool(panel(), "details")); row.put("visible_footer", shortageFooter());
        if (bool(panel(), "details")) { row.put("visible_details", shortageDetails()); row.put("complete_details", read(panel(), "detailsFullText")); }
        shortageObservations.putIfAbsent(stage, row);
    }

    private void guideChestScenarios() {
        step("bootstrap", "Prepare only the existing source-acquisition fixture", () -> { resize(1000, 750, 3); command("prepare"); },
                () -> serverAt("prepared") && serverAt("guide_sources_verified") && mc.screen == null
                    && ClientCatalog.INSTANCE.authoritative() && ItemIndex.INSTANCE.complete(), null,
                "Unchanged IIM JAR, approved synthetic resources, loaded vanilla chest table and exact existing dependency pins.", 120_000);
        step("bootstrap", "Allow startup notifications to finish", () -> quietStarted = System.nanoTime(),
                () -> System.nanoTime() - quietStarted >= 20_000_000_000L, null,
                "Reuse the completed world-visibility matrix; this scope exercises only the compact same-item acquisition path.");
        step("guide-menu", "Open the actual compact crafting context", () -> command("craft"),
                () -> mc.screen instanceof CraftingScreen && !expanded() && carriedEmpty() && nativeGridEmpty(), null,
                "Existing fixture opens the actual crafting block; no synthetic recipe screen or direct guide call.");
        step("guide-menu", "Keep the native EMI overlay populated", () -> edit(emiSearchBounds(), ""),
                () -> emiSearchText().isEmpty() && !emiSearchFocused(), null, "Exact EMI/JEI stays enabled.");
        step("guide-menu", "Open IIM through production Alt+R", () -> { retainGuideContext(); guideInventoryBefore = inventorySnapshot(); altR(); },
                this::guideChestCard, null, "The already verified world-visible compact card remains in its actual native context.");
        step("guide-menu", "Search the disabled synthetic recipe output", () -> searchIim("minecraft:emerald_block"),
                () -> guideChestCard() && match("minecraft:emerald_block") >= 0, null, "Search is normal native text input.");
        step("guide-menu", "Select the target item", () -> select("minecraft:emerald_block"),
                () -> guideChestCard() && selected("minecraft:emerald_block") && recipeIndex("minecraft:emerald_block") >= 0, null,
                "Other real active recipes for this item remain valid; only the condition-disabled stone recipe must be absent.");
        step("guide-menu", "Read only the active emerald-block recipe", () -> chooseRecipe("minecraft:emerald_block"),
                () -> {
                    if (!guideChestCard() || !currentRecipeIs("minecraft:emerald_block")) return false;
                    require(ClientCatalog.INSTANCE.all().stream().noneMatch(r -> r.id().equals(GuideChestFixture.DISABLED))
                        && recipes().stream().noneMatch(r -> r.id().equals(GuideChestFixture.DISABLED)), "Client resurrected the disabled stone recipe");
                    require(currentRecipe().inputs().size() == 9 && currentRecipe().inputs().stream().allMatch(
                        input -> input.alternatives().stream().anyMatch(stack -> stack.is(Items.EMERALD))), "The displayed active recipe is not nine emeralds");
                    recordGuideChest("active-recipe"); return true;
                }, "guide-chest-01-active-only-recipes", "Visible legitimate recipe uses nine emeralds; disabled one-stone recipe is absent from the actual catalog and item list.");
        step("guide-menu", "Open How to get through its rendered button", this::clickGet,
                () -> guideChestCard() && guideReady() && selected("minecraft:emerald_block"), null,
                "Normal player-facing Get control, with native populated-overlay hit testing.");
        step("guide-menu", "Find the same item's actual alternate chest source", () -> searchIim("intersection"),
                () -> {
                    if (!guideChestCard() || !guideReady() || !iimEditor().getValue().equals("intersection")) return false;
                    var sources = ClientGuide.INSTANCE.sources("intersection");
                    if (sources.stream().noneMatch(s -> s.kind().equals("chest") && s.sourceId().equals(GuideChestFixture.ALTERNATE.toString()))) return false;
                    require(ClientGuide.INSTANCE.sources("").stream().noneMatch(s -> s.sourceId().equals(GuideChestFixture.DISABLED.toString())),
                        "The visible guide advertises the disabled recipe");
                    recordGuideChest("alternate-guide"); return true;
                }, "guide-chest-02-alternate-source", "Compact world-visible Guide names the actual loaded intersection chest table as conditional evidence for this same emerald-block item.");
        step("guide-menu", "Return through the real compact Collapse control", () -> visibilityClick("Collapse / return"),
                () -> { guideContextIntact(); return !expanded() && carriedEmpty() && inventorySnapshot().equals(guideInventoryBefore); },
                null, "Return to the same native crafting menu with untouched inventory.");
        step("guide-craft", "Pick up the one original stone", () -> {
            for (int i = 0; i < mc.player.containerMenu.slots.size(); i++) {
                var slot = mc.player.containerMenu.getSlot(i);
                if (slot.container == mc.player.getInventory() && slot.getItem().is(Items.STONE)) { guideStoneSlot = i; break; }
            }
            require(guideStoneSlot >= 0 && slotIs(guideStoneSlot, "minecraft:stone", 1), "Original one-stone fixture input is missing");
            clickNativeSlot(guideStoneSlot);
        }, () -> carried("minecraft:stone", 1) && nativeGridEmpty(), null, "Ordinary native inventory pickup; no fill request or inventory write.");
        step("guide-craft", "Attempt the disabled one-stone craft normally", () -> clickNativeSlot(1),
                () -> {
                    guideContextIntact();
                    if (!carriedEmpty() || !slotIs(1, "minecraft:stone", 1) || !slotIs(0, "minecraft:stone_button", 1)) return false;
                    for (int i = 2; i <= 9; i++) require(mc.player.containerMenu.getSlot(i).getItem().isEmpty(), "Unexpected extra crafting ingredient");
                    recordGuideChest("disabled-native-craft"); return true;
                }, "guide-chest-03-disabled-native-craft", "Actual one-stone input shows the legitimate stone-button preview, never the disabled emerald-block output. No output is taken.");
        step("guide-craft", "Verify rejected crafting state independently", () -> command("verify_guide_stone"),
                this::replyAfterCommand, null, "Server confirms the legitimate preview, absent disabled result and exact item/component conservation.");
        step("guide-craft", "Recover the unchanged stone", () -> clickNativeSlot(1),
                () -> carried("minecraft:stone", 1) && nativeGridEmpty(), null, "Native click retrieves the same ingredient.");
        step("guide-craft", "Return the stone to its original inventory slot", () -> clickNativeSlot(guideStoneSlot),
                () -> carriedEmpty() && nativeGridEmpty() && inventorySnapshot().equals(guideInventoryBefore), null,
                "Original inventory restored by player input.");
        step("guide-craft", "Close the native crafting menu", () -> key("Escape"),
                () -> mc.screen == null && carriedEmpty(), null, "Ordinary Escape closes the menu.");
        step("guide-loot", "Approach the still-unopened source chest", () -> command("guide_chest_ready"),
                () -> replyAfterCommand() && mc.screen == null && mc.hitResult instanceof BlockHitResult hit
                    && hit.getBlockPos().equals(GuideChestFixture.CHEST), null,
                "Fixture positioning only; crosshair must target the fresh chest before the real right-click. No command opens or rolls it.");
        step("guide-loot", "Open the fresh chest with the native use button", () -> enqueue("click", "3"),
                () -> {
                    if (!(mc.screen instanceof ContainerScreen) || !(mc.player.containerMenu instanceof ChestMenu) || !carriedEmpty()) return false;
                    guideLootCount = guideChestTargetCount();
                    if (guideLootCount <= 0 || inventoryCount("minecraft:emerald_block") != 0) return false;
                    recordGuideChest("actual-opened-chest"); return true;
                }, "guide-chest-04-actual-loot", "Actual native chest generation produces the Guide's target item from the loaded table; no output is injected.");
        step("guide-loot", "Verify the native chest generation on the server", () -> command("verify_guide_chest_open"),
                this::replyAfterCommand, null, "The server checks the consumed loot marker and complete generated stack/components against fixture seed provenance.");
        step("guide-loot", "Collect the generated target stacks through native shift-click", () -> {
            for (int i = 0; i < 27; i++) if (mc.player.containerMenu.getSlot(i).getItem().is(Items.EMERALD_BLOCK)) {
                enqueue("keydown", "Shift_L"); clickNativeSlot(i); enqueue("keyup", "Shift_L");
            }
        }, () -> carriedEmpty() && guideChestTargetCount() == 0 && inventoryCount("minecraft:emerald_block") == guideLootCount,
                null, "Ordinary player collection; unrelated chest contents remain in place.");
        step("guide-loot", "Verify acquisition and all item components", () -> command("verify_guide_collected"),
                () -> {
                    if (!replyAfterCommand() || guideChestTargetCount() != 0 || inventoryCount("minecraft:emerald_block") != guideLootCount) return false;
                    recordGuideChest("ordinary-acquisition"); return true;
                }, "guide-chest-05-collected", "The same ordinary player obtained the alternate-source item while the disabled recipe remained inactive; server verifies no loss or duplication.");
        step("server-summary", "Finish only the source-acquisition scope", () -> command("finish"),
                () -> serverStatus != null && serverSequence > awaitedSequence && serverStatus.finished(), null,
                "No recipe-fill, Protein, Storage or full UI/performance matrix repeated.");
    }

    private boolean guideChestCard() {
        if (!expanded() || !separate() || mc.getWindow().getGuiScale() != 3) return false;
        guideContextIntact();
        require(bounds().equals(new Rect(41, 10, 252, 230)), "The unchanged world-visible compact card moved or covered its world margins");
        return true;
    }
    private int guideChestTargetCount() {
        if (!(mc.player.containerMenu instanceof ChestMenu)) return -1;
        int count = 0;
        for (int i = 0; i < 27; i++) if (mc.player.containerMenu.getSlot(i).getItem().is(Items.EMERALD_BLOCK)) count += mc.player.containerMenu.getSlot(i).getItem().getCount();
        return count;
    }
    private void recordGuideChest(String name) {
        Map<String, Object> row = new LinkedHashMap<>(uiEvidence());
        row.put("inventory", inventorySnapshot()); row.put("target_in_inventory", inventoryCount("minecraft:emerald_block"));
        row.put("cursor_empty", carriedEmpty()); row.put("disabled_catalog_recipe_absent", ClientCatalog.INSTANCE.all().stream().noneMatch(r -> r.id().equals(GuideChestFixture.DISABLED)));
        if (expanded()) {
            row.put("panel_bounds", bounds()); row.put("active_item_recipe_ids", recipes().stream().map(r -> r.id().toString()).toList());
            row.put("same_native_context", mc.screen == retainedGuide.screen() && mc.player.containerMenu == retainedGuide.menu());
        }
        if (mc.player.containerMenu instanceof ChestMenu) row.put("target_in_chest", guideChestTargetCount());
        if (mc.screen instanceof CraftingScreen) {
            row.put("native_output", stackId(mc.player.containerMenu.getSlot(0).getItem()));
            row.put("native_output_count", mc.player.containerMenu.getSlot(0).getItem().getCount());
        }
        guideChestObservations.put(name, row);
    }

    private void worldVisibilityScenarios() {
        step("bootstrap", "Prepare the world-visible public fixture", () -> { resize(1000, 750, 3); command("prepare"); },
                () -> serverAt("prepared") && mc.screen == null && ClientCatalog.INSTANCE.authoritative() && ItemIndex.INSTANCE.complete(), null,
                "The approved real Storage/EMI fixture; no fill, brewing or source-rule baseline is repeated.", 120_000);
        step("bootstrap", "Allow the original world and notifications to settle", () -> quietStarted = System.nanoTime(),
                () -> System.nanoTime() - quietStarted >= 20_000_000_000L && mc.screen == null,
                null, "Ordinary rendering of the fresh world; no pixels or notifications are altered.");
        step("bootstrap", "Keep the camera fixed for the compact world reference", () -> key("t"),
                () -> mc.screen instanceof ChatScreen,
                "world-00-compact-reference", "Original world reference with native empty chat releasing the cursor; not a menu-interaction pass or a fabricated backdrop.");
        step("bootstrap", "Record the normal world reference with the same camera", () -> resize(1400, 900, 2),
                () -> mc.screen instanceof ChatScreen && mc.getWindow().getGuiScale() == 2,
                "world-00-normal-reference", "Original normal world framebuffer; native chat prevents resize cursor warps from rotating the camera.");
        step("bootstrap", "Close the native reference-only chat", () -> key("Escape"),
                () -> mc.screen == null, null, "Native keyboard close; no direct screen or camera setter is used for the reference.");
        step("world-normal", "Open real Storage for visibility and input checks", () -> command("storage"), this::storageReady,
                null, "Actual native Storage screen; IIM must keep its same instance, menu, queries and inventory.");
        step("world-normal", "Keep EMI's actual query observable", () -> edit(emiSearchBounds(), "diamond"),
                () -> emiSearchText().equals("diamond") && !emiSearchFocused(), null, "The exact overlay stays loaded and enabled.");
        step("world-normal", "Leave the native Storage search focused", () -> editFocused(storageBounds("chestSearchBounds"), "iron"),
                () -> storageQuery().equals("iron") && storageSettled() && storageInputFocused(), null, "Native input enters the controlled query.");
        step("world-normal", "Open IIM without the toggle character entering search", () -> { retainStorage(); altR(); },
                () -> visibilityReady() && iimEditor().isFocused() && iimEditor().getValue().isEmpty(), null,
                "The recent Alt+R fix must still own its command character before ordinary typing starts.");
        visibilityViews("normal", false);
        step("world-resize", "Resize the open card without replacing Storage", () -> resize(1000, 750, 3),
                this::visibilityResizeReady, null, "The open menu reflows to compact size while retaining the original native screen, session and inventory.");
        visibilityViews("compact", true);
        step("world-return", "Collapse through the actual compact header control", () -> visibilityClick("Collapse / return"),
                () -> !expanded() && visibilityContext(), "world-compact-native-return",
                "Original Storage and EMI are restored by a physical click at the new header hitbox.");
        step("server-summary", "Verify inventory after only visibility and input navigation", () -> command("verify_storage"),
                () -> replyAfterCommand() && serverStatus.storage(), null, "Independent server item/component conservation; no crafting output or loot is created.");
        step("server-summary", "Finish the bounded-world visibility scope", () -> command("finish"),
                () -> serverStatus != null && serverSequence > awaitedSequence && serverStatus.finished(), null,
                "Previous fill recovery, Protein, source rules and performance results retain their original JAR/run identities.");
    }

    private void visibilityViews(String size, boolean compact) {
        String group = "world-" + size;
        step(group, "Search items in the " + size + " card", () -> searchIim("minecraft:oak_planks"),
                () -> visibilityReady() && iimEditor().getValue().equals("minecraft:oak_planks") && match("minecraft:oak_planks") >= 0,
                "world-" + size + "-items", "Actual search/input view with the original world visible outside the centered card.");
        step(group, "Click the active result at " + size + " size", () -> select("minecraft:oak_planks"),
                () -> visibilityReady() && selected("minecraft:oak_planks") && recipeIndex("minecraft:oak_planks") >= 0,
                null, "Physical item hitbox at the current panel position.");
        step(group, "Choose the active recipe at " + size + " size", () -> chooseRecipe("minecraft:oak_planks"),
                () -> visibilityReady() && displayedRecoveryRecipe(), null, "The original active recipe is displayed; no fill is attempted on Storage.");
        if (!compact) {
            step(group, "Return from the selected recipe before reopening", this::altR,
                    () -> !expanded() && visibilityContext(), null, "Recent toggle ownership must preserve the native query and selected IIM recipe.");
            step(group, "Reopen the retained recipe in the bounded card", this::altR,
                    () -> {
                        if (!visibilityReady() || !displayedRecoveryRecipe()) return false;
                        recordVisibilityReturn("normal-recipe", "minecraft:oak_planks"); return true;
                    }, "world-normal-recipes", "Saved query and selected recipe survive Alt+R; actual world margins are retained.");
        } else {
            step(group, "Read the compact recipe without losing world margins", () -> {},
                    () -> visibilityReady() && displayedRecoveryRecipe(), "world-compact-recipes",
                    "Compact recipe text, ingredient/output icons and manual-transfer control remain in their local card.");
        }
        step(group, "Keep a click in the visible world margin modal at " + size + " size", () -> {
            Rect b = bounds(); double x = b.x() / 2.0, y = mc.screen.height / 2.0;
            visibilityClicks.add(Map.of("control", "outside-card", "gui_x", x, "gui_y", y,
                    "panel_bounds", b, "gui_scale", mc.getWindow().getGuiScale(), "menu_id", mc.player.containerMenu.containerId,
                    "input", "physical native mouse click"));
            click(x, y);
        }, () -> visibilityReady() && displayedRecoveryRecipe(), null,
                "A physical click outside the card cannot reach the hidden native menu or open an EMI screen.");
        step(group, "Search the known public Guide item at " + size + " size", () -> searchIim("minecraft:totem_of_undying"),
                () -> visibilityReady() && match("minecraft:totem_of_undying") >= 0, null, "Existing enabled-source evidence supplies the readable Guide example.");
        step(group, "Select the Guide item at " + size + " size", () -> select("minecraft:totem_of_undying"),
                () -> visibilityReady() && selected("minecraft:totem_of_undying"), null, "The actual item hitbox opens recipes/uses.");
        step(group, "Open How to get through its rendered control at " + size + " size", () -> visibilityClick("How to get this item"),
                () -> visibilityReady() && guideReady() && selected("minecraft:totem_of_undying"), null,
                "Real permission-filtered server sources, without changing source policy or rerunning rule-editor checks.");
        step(group, "Filter the Guide through native input at " + size + " size", () -> searchIim("evoker"),
                this::visibleEvokerGuide, compact ? null : "world-normal-guide",
                "The actual Guide filter and Evoker source remain readable while the surrounding live world stays visible.");
        if (compact) {
            step(group, "Return from the filtered compact Guide", this::altR,
                    () -> !expanded() && visibilityContext(), null, "Keep the Guide filter and selected item when returning to Storage.");
            step(group, "Reopen the filtered compact Guide without an appended r", this::altR,
                    () -> {
                        if (!visibleEvokerGuide()) return false;
                        recordVisibilityReturn("compact-guide", "evoker"); return true;
                    }, "world-compact-guide", "The retained evoker filter exercises the recent toggle fix in the Guide editor as well.");
        }
        step(group, "Change the existing toolbar color at " + size + " size", () -> {
            visibilityAccentBefore = ClientPreferences.INSTANCE.accent(); visibilityClick("Change button color");
        }, () -> visibilityReady() && ClientPreferences.INSTANCE.accent() != visibilityAccentBefore && visibilityPreferencesSaved(),
                null, "Native palette button click changes and saves only this disposable client's appearance preference.");
        step(group, "Change the safe-side preference at " + size + " size", () -> {
            visibilitySideBefore = ClientPreferences.INSTANCE.side(); visibilityClick("Prefer the other side");
        }, () -> visibilityReady() && ClientPreferences.INSTANCE.side() != visibilitySideBefore && visibilityPreferencesSaved(),
                null, "The preference changes without moving the uncertified Storage screen or covering its controls.");
        step(group, "Exercise the separate-view control at " + size + " size", () -> {
            visibilitySeparateBefore = bool(session(), "forceSeparate"); visibilityClick("Toggle a larger separate recipe view");
        }, () -> visibilityReady() && bool(session(), "forceSeparate") != visibilitySeparateBefore && visibleEvokerGuide(),
                "world-" + size + "-preferences", "Actual toolbar configuration stays in the bounded card. There is no separate IIM configuration screen.");
        step(group, "Open full Details through the " + size + " hitbox", () -> visibilityClick("Read full status"),
                () -> visibilityReady() && detailsReadable(false), compact ? null : "world-normal-details",
                "Complete status and controls use the same bounded surface, with opaque local text backing.");
        if (compact) {
            step(group, "Scroll compact Details using the physical wheel", () -> {
                priorScroll = (Integer) read(panel(), "detailsScroll"); Rect area = (Rect) read(panel(), "detailArea");
                movePointer(area.x() + area.width() / 2.0, area.y() + area.height() / 2.0); enqueue("click", "5");
            }, () -> visibilityReady() && detailsReadable(false) && (Integer) read(panel(), "detailsScroll") > priorScroll,
                    null, "Native wheel input moves the real full-text view; clipped text is not treated as complete.");
            step(group, "Reach the final compact Details line", () -> key("End"),
                    () -> visibilityReady() && detailsReadable(true), "world-compact-details",
                    "The last wrapped line remains accessible; the original world remains visible around the smaller card.");
        }
        step(group, "Return from full Details at " + size + " size", () -> key("Escape"),
                () -> visibilityReady() && !bool(panel(), "details") && visibleEvokerGuide(), null, "Escape restores the selected item and filtered Guide.");
        step(group, "Return to recipes through the " + size + " Guide Back control", () -> visibilityClick("Return to recipes and uses"),
                () -> visibilityReady() && !bool(panel(), "guide") && selected("minecraft:totem_of_undying"), null,
                "Physical Back hit testing preserves the original native menu.");
    }

    private boolean visibilityContext() {
        require(emiSearchText().equals("diamond"), "Visibility navigation changed the native EMI query");
        return focusParentIntact();
    }

    private boolean visibilityReady() {
        if (!expanded() || !separate()) return false;
        Rect b = bounds(); int w = mc.screen.width, h = mc.screen.height;
        require(b.x() >= w / 8 && w - b.right() >= w / 8 && b.y() >= 6 && h - b.bottom() >= 6
                        && b.width() <= 392 && b.height() <= 360 && b.height() >= 222,
                "The separate IIM card does not preserve readable world margins: " + b);
        require(Math.abs(b.x() - (w - b.right())) <= 1 && Math.abs(b.y() - (h - b.bottom())) <= 1,
                "The separate card is not centered after reflow");
        return visibilityContext();
    }

    private boolean visibilityResizeReady() {
        if (!expanded() || mc.getWindow().getGuiScale() != 3 || !storageSettled()) return false;
        require(mc.screen == retained.screen() && mc.player.containerMenu.containerId == retained.menuId()
                        && storageNumber("session") == retained.storageSession() && storageQuery().equals(retained.query())
                        && storageNumber("firstSlot") == retained.firstSlot() && storageBoolean("chestDrawerOpen") == retained.drawer()
                        && inventorySnapshot().equals(retained.inventory()) && carriedEmpty() && emiSearchText().equals("diamond"),
                "Resizing the open IIM card changed native Storage context");
        if (visibilityResize.isEmpty()) {
            visibilityResize = Map.of("same_original_screen_and_menu", true, "native_queries_and_inventory_preserved", true,
                    "initializations_before", retained.initCount(), "initializations_after", initializations.getOrDefault(mc.screen, 0),
                    "menu_id", mc.player.containerMenu.containerId, "gui_scale", mc.getWindow().getGuiScale());
            // Only the explicitly requested native resize may reset the layout lifecycle baseline.
            retainStorage();
        }
        return visibilityReady();
    }

    private boolean visibleEvokerGuide() {
        return visibilityReady() && guideReady() && !bool(panel(), "details") && selected("minecraft:totem_of_undying")
                && iimEditor().getValue().equals("evoker") && ClientGuide.INSTANCE.sources("evoker").stream().anyMatch(
                source -> source.kind().equals("mob") && source.sourceId().equals("minecraft:entities/evoker"));
    }

    private void visibilityClick(String prefix) {
        for (Object hit : (List<?>) read(panel(), "hits")) if (((String) read(hit, "tooltip")).startsWith(prefix)) {
            Rect box = (Rect) read(hit, "box");
            visibilityClicks.add(Map.of("control", prefix, "rendered_hitbox", box, "panel_bounds", bounds(),
                    "gui_scale", mc.getWindow().getGuiScale(), "menu_id", mc.player.containerMenu.containerId,
                    "input", "physical native mouse click"));
            click(box); return;
        }
        throw new IllegalStateException("The visible IIM control is missing: " + prefix);
    }

    private boolean visibilityPreferencesSaved() {
        if ((Integer) read(ClientPreferences.INSTANCE, "saveIn") != 0) return false;
        try {
            Map<?, ?> saved = JSON.fromJson(Files.readString((Path) read(ClientPreferences.INSTANCE, "file")), Map.class);
            return ClientPreferences.INSTANCE.side().name().equals(saved.get("preferredSide"))
                    && String.format("#%06X", ClientPreferences.INSTANCE.accent() & 0xFFFFFF).equals(saved.get("buttonColor"));
        } catch (Exception error) { throw new IllegalStateException("Cannot observe saved disposable client preferences", error); }
    }

    private void recordVisibilityReturn(String name, String query) {
        require(iimEditor().getValue().equals(query) && ((Set<?>) read(session(), "toggleKeys")).isEmpty()
                        && ((Set<?>) read(session(), "blockedKeys")).isEmpty(), "Alt+R changed the query or retained a key");
        visibilityReturns.putIfAbsent(name, Map.of("query", query, "selected_item", stackId((ItemStack) read(panel(), "selected")),
                "guide", bool(panel(), "guide"), "menu_id", mc.player.containerMenu.containerId, "owned_keys_released", true,
                "native_context_intact", visibilityContext(), "gui_scale", mc.getWindow().getGuiScale()));
    }

    private Map<String, Object> visibilityEvidence() {
        return Map.of("scope", "Actual world-visible IIM item, recipe, Guide, Details and toolbar preference views at normal/compact sizes",
                "clicks", visibilityClicks, "alt_r_returns", visibilityReturns, "open_resize", visibilityResize,
                "configuration_audit", "In-game appearance controls are existing toolbar buttons. Other settings are config files and the vanilla Controls binding; IIM registers no separate configuration screen.",
                "server_disclosure_policy_changed", false, "recipe_fill_or_brewing_executed", false,
                "new_source_rule_validation_executed", false, "native_storage_screen_modified", false);
    }

    private Map<String, Object> observeVisibleWorld(NativeImage image, String name) throws Exception {
        if (name.startsWith("world-00-")) return Map.of("role", "world-reference", "passed", true,
                "camera_kept_fixed_with_native_chat", mc.screen instanceof ChatScreen,
                "gui_scale", mc.getWindow().getGuiScale());
        if (!expanded()) return Map.of("role", "native-return", "passed", true, "iim_expanded", false);
        Rect b = bounds(); int guiWidth = mc.getWindow().getGuiScaledWidth(), guiHeight = mc.getWindow().getGuiScaledHeight();
        String reference = "world-00-" + (mc.getWindow().getGuiScale() == 2 ? "normal" : "compact") + "-reference.png";
        Path referencePath = output.resolve(reference);
        // Native chat releases the camera but also reveals its history at the
        // bottom. Use a fixed middle-left world band above that history, clear
        // of the card, HUD and EMI controls at both supported fixture sizes.
        // Compare original world pixels without altering either framebuffer.
        int sampleTop = Math.max(30, guiHeight / 3);
        Rect sample = new Rect(8, sampleTop, Math.max(1, b.x() - 16),
                Math.max(1, guiHeight * 3 / 5 - sampleTop));
        int total = 0, matched = 0; long difference = 0;
        Set<Integer> originalColors = new java.util.HashSet<>();
        try (InputStream input = Files.newInputStream(referencePath); NativeImage original = NativeImage.read(input)) {
            require(original.getWidth() == image.getWidth() && original.getHeight() == image.getHeight(), "World reference dimensions differ");
            int x0 = sample.x() * image.getWidth() / guiWidth, x1 = sample.right() * image.getWidth() / guiWidth;
            int y0 = sample.y() * image.getHeight() / guiHeight, y1 = sample.bottom() * image.getHeight() / guiHeight;
            for (int y = y0; y < y1; y += 2) for (int x = x0; x < x1; x += 2) {
                int before = original.getPixelRGBA(x, y), after = image.getPixelRGBA(x, y), largest = 0;
                originalColors.add(before);
                for (int shift = 0; shift <= 16; shift += 8) {
                    int delta = Math.abs((before >>> shift & 255) - (after >>> shift & 255));
                    difference += delta; largest = Math.max(largest, delta);
                }
                total++; if (largest <= 8) matched++;
            }
        }
        double match = total == 0 ? 0 : matched / (double) total;
        boolean geometry = b.x() >= guiWidth / 8 && guiWidth - b.right() >= guiWidth / 8
                && b.y() >= 6 && guiHeight - b.bottom() >= 6 && b.width() <= 392 && b.height() <= 360;
        boolean hitsInside = ((List<?>) read(panel(), "hits")).stream().allMatch(hit -> {
            Rect hitBox = (Rect) read(hit, "box");
            return hitBox.x() >= b.x() && hitBox.y() >= b.y() && hitBox.right() <= b.right() && hitBox.bottom() <= b.bottom();
        });
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("role", "bounded-iim"); result.put("passed", geometry && hitsInside && total > 1000 && originalColors.size() > 1 && match >= 0.85);
        result.put("reference_file", reference); result.put("reference_sha256", sha256(referencePath));
        result.put("panel_bounds", b); result.put("viewport_gui_width", guiWidth); result.put("viewport_gui_height", guiHeight);
        result.put("uncovered_by_iim_card_fraction", 1 - b.width() * (double) b.height() / (guiWidth * guiHeight));
        result.put("sample_gui_bounds", sample); result.put("sampled_original_world_pixels", total);
        result.put("sample_scope", "Fixed middle-left world band above native chat history; original framebuffer pixels unchanged");
        result.put("original_world_colors", originalColors.size()); result.put("world_pixel_match_fraction", match);
        result.put("per_channel_match_tolerance", 8); result.put("minimum_world_match_fraction", 0.85);
        result.put("mean_absolute_channel_difference", total == 0 ? 255 : difference / (total * 3.0));
        result.put("current_rendered_hits_inside_card", hitsInside); result.put("world_pixels_modified_by_probe", false);
        result.put("preferred_side", ClientPreferences.INSTANCE.side().name());
        result.put("button_color", String.format("#%06X", ClientPreferences.INSTANCE.accent() & 0xFFFFFF));
        result.put("force_separate", bool(session(), "forceSeparate"));
        return result;
    }

    private void fillRecoveryScenarios() {
        step("bootstrap", "Prepare only the cursor-refusal recovery fixture", () -> { resize(1400, 900, 2); command("prepare"); },
                () -> serverAt("prepared") && ClientCatalog.INSTANCE.authoritative() && ItemIndex.INSTANCE.complete(), null,
                "New packaged toggle-character fix with exact approved Storage/EMI dependencies; actual Storage reopen and compact native crafting recovery, not Storage crafting support.", 120_000);
        step("bootstrap", "Allow startup notifications to finish", () -> quietStarted = System.nanoTime(),
                () -> System.nanoTime() - quietStarted >= 20_000_000_000L, null, "Existing focus, search and Protein checks are reused.");
        toggleRecoveryScenarios();
        step("fill-recovery", "Open the single native crafting menu", () -> command("craft"),
                () -> mc.screen instanceof CraftingScreen && session() != null && !expanded() && carriedEmpty() && nativeGridEmpty(),
                null, "The server opens the real crafting block once; recovery must keep this same screen and menu.");
        step("fill-recovery", "Keep the actual EMI overlay populated", () -> edit(emiSearchBounds(), ""),
                () -> emiSearchText().isEmpty() && !emiSearchFocused(), null, "The loaded EMI overlay remains active beneath IIM.");
        step("fill-recovery", "Pick up the original ingredient stack normally", () -> {
            retainGuideContext(); recoveryInventoryBefore = inventorySnapshot();
            for (int i = 0; i < mc.player.containerMenu.slots.size(); i++) {
                var slot = mc.player.containerMenu.getSlot(i);
                if (slot.container == mc.player.getInventory() && stackId(slot.getItem()).equals("minecraft:oak_log")) {
                    recoverySlot = i; break;
                }
            }
            require(recoverySlot >= 0 && slotIs(recoverySlot, "minecraft:oak_log", 16), "The original sixteen-log slot is unavailable");
            clickNativeSlot(recoverySlot);
        }, () -> {
            if (!carried("minecraft:oak_log", 16) || inventoryCount("minecraft:oak_log") != 0 || !nativeGridEmpty()) return false;
            if (recoveryHeldInventory.isEmpty()) {
                recoveryHeldInventory = inventorySnapshot(); recoveryHeldStack = mc.player.containerMenu.getCarried().copy();
                recordRecovery("held");
            }
            return recoveryCursorIntact();
        }, "recovery-01-native-held-ingredient", "Actual native click puts the existing stack on the cursor; no fixture inventory write occurs.");
        step("fill-recovery", "Open IIM with the released mouse and occupied cursor", this::altR,
                () -> expanded() && separate() && recoveryCursorIntact(), null, "Use the production Alt+R entry point with the original cursor stack retained.");
        step("fill-recovery", "Find the active oak-planks recipe through search", () -> searchIim("minecraft:oak_planks"),
                () -> match("minecraft:oak_planks") >= 0 && recoveryCursorIntact(), null, "The item lookup is actual player input, not a direct fill invocation.");
        step("fill-recovery", "Select the real crafting result", () -> select("minecraft:oak_planks"),
                () -> selected("minecraft:oak_planks") && recipeIndex("minecraft:oak_planks") >= 0 && recoveryCursorIntact(), null,
                "The recipe comes from the active server catalog.");
        step("fill-recovery", "Choose the exact unlocked recipe", () -> chooseRecipe("minecraft:oak_planks"),
                () -> currentRecipeIs("minecraft:oak_planks") && recoveryCursorIntact(), null, "Exact recipe identity is checked before either fill click.");
        step("fill-recovery", "Click Fill and read the server cursor refusal", () -> clickRecoveryFill("occupied-cursor"),
                () -> {
                    if (!ClientCatalog.INSTANCE.feedback().equals(CURSOR_REFUSAL) || !recoveryCursorIntact() || !statusReadable()) return false;
                    recordRecovery("refused"); return true;
                }, "recovery-02-server-cursor-refusal",
                "The complete server response must be visible; cursor, inventory, empty grid and output remain unchanged.");
        step("fill-recovery", "Confirm refused state independently on the server", () -> command("verify_cursor_refusal"),
                () -> replyAfterCommand() && recoveryCursorIntact(), null, "The server compares all original item/component totals and the original menu ID.");
        step("fill-recovery", "Return to the original native slot", this::altR,
                () -> !expanded() && recoveryCursorIntact(), null, "Closing IIM must preserve the held stack and the native slot hitboxes.");
        step("fill-recovery", "Put down the held stack with a normal click", () -> clickNativeSlot(recoverySlot),
                () -> {
                    if (!carriedEmpty() || !nativeGridEmpty() || !inventorySnapshot().equals(recoveryInventoryBefore)) return false;
                    recordRecovery("restored"); return true;
                }, null, "The player's click restores the original inventory exactly; the fixture does not clear the cursor or grant ingredients.");
        step("fill-recovery", "Reopen the same recipe in the same menu", this::altR,
                () -> {
                    if (!displayedRecoveryRecipe() || !separate() || !carriedEmpty() || !nativeGridEmpty() || recoveryFillBounds() == null) return false;
                    guideContextIntact(); recordRecovery("reopened"); return true;
                }, null, "The exact search text, selected item, rendered Fill control and original native menu survive reopening without a stray toggle character.");
        step("fill-recovery", "Retry Fill after returning the cursor stack", () -> clickRecoveryFill("cursor-cleared-retry"),
                () -> {
                    if (!recoveredFillReady() || !ClientCatalog.INSTANCE.feedback().equals("Ingredients placed. Check the normal result before crafting.")
                            || !statusReadable()) return false;
                    recordRecovery("retry"); return true;
                }, "recovery-03-successful-retry", "The new retry follows the actual refusal: one existing log moves through normal server validation and output remains untaken.");
        step("fill-recovery", "Reveal the recovered native grid and output", this::altR,
                () -> {
                    if (expanded() || !recoveredFillReady()) return false;
                    recordRecovery("native-result"); return true;
                }, "recovery-04-native-filled-grid", "Original native menu, one log in the grid, fifteen in inventory, four output planks not taken.");
        step("server-summary", "Verify the same-menu recovery on the server", () -> command("verify_fill"),
                () -> replyAfterCommand() && serverStatus.fill(), null, "The server requires its earlier cursor-refusal check and exact input/component conservation.");
        step("server-summary", "Finish only the cursor-recovery scope", () -> command("finish"),
                () -> serverStatus != null && serverSequence > awaitedSequence && serverStatus.finished(), null,
                "Only the confirmed toggle regression and failed recovery chain repeat; ordinary fill, Protein, source, previous focus/text/search and headless suites are reused.");
    }

    private void toggleRecoveryScenarios() {
        step("toggle-recovery", "Open exact Storage for the affected recipe reopen", () -> command("storage"), this::storageReady,
                null, "Actual Storage screen and EMI widgets at normal scale; no substitute screen or Storage fill operation.");
        step("toggle-recovery", "Keep the native EMI query observable", () -> edit(emiSearchBounds(), "diamond"),
                () -> emiSearchText().equals("diamond") && !emiSearchFocused(), null, "The original overlay query must survive both reopen paths.");
        step("toggle-recovery", "Focus the real Storage search before opening", () -> editFocused(storageBounds("chestSearchBounds"), "iron"),
                () -> storageQuery().equals("iron") && storageSettled() && storageInputFocused(), null, "Real physical input, with the Storage editor left focused.");
        step("toggle-recovery", "Open without inserting the command character", () -> { retainStorage(); altR(); },
                () -> expanded() && separate() && iimEditor().isFocused() && iimEditor().getValue().isEmpty() && toggleContextIntact(), null,
                "The freshly focused IIM editor must remain empty after the complete Alt+R press/character/release sequence.");
        step("toggle-recovery", "Type the recipe query after the toggle key release", () -> searchIim("minecraft:oak_planks"),
                () -> iimEditor().getValue().equals("minecraft:oak_planks") && match("minecraft:oak_planks") >= 0 && toggleContextIntact(), null,
                "Ordinary text still reaches IIM after command-character ownership ends.");
        step("toggle-recovery", "Select the active result above Storage", () -> select("minecraft:oak_planks"),
                () -> selected("minecraft:oak_planks") && recipeIndex("minecraft:oak_planks") >= 0 && toggleContextIntact(), null,
                "Real item hitbox; the recipe view is selected before the new close/reopen case.");
        step("toggle-recovery", "Choose the retained recipe above Storage", () -> chooseRecipe("minecraft:oak_planks"),
                () -> displayedRecoveryRecipe() && toggleContextIntact(), null, "The active server recipe is observed; no fill is attempted in Storage.");
        step("toggle-recovery", "Close the selected recipe to focused Storage", this::altR,
                () -> !expanded() && storageInputFocused() && toggleContextIntact(), null, "The native Storage query and focused editor survive closing.");
        step("toggle-recovery", "Reopen the selected recipe at normal scale", this::altR,
                () -> {
                    if (!displayedRecoveryRecipe() || !toggleContextIntact()) return false;
                    recordToggleRecovery("normal-reopen"); return true;
                }, "toggle-01-normal-selected-recipe", "Exact oak-planks search and selected recipe survive reopening; no appended r and no lost selection.");
        step("toggle-recovery", "Close before the compact resize", this::altR,
                () -> !expanded() && toggleContextIntact(), null, "Retain the same native screen/menu before normal resize lifecycle work.");
        step("toggle-recovery", "Resize the retained Storage screen to compact scale", () -> resize(1000, 750, 3),
                () -> storageReady() && storageSettled() && mc.getWindow().getGuiScale() == 3
                        && mc.screen == retained.screen() && mc.player.containerMenu.containerId == retained.menuId()
                        && storageQuery().equals("iron") && emiSearchText().equals("diamond"), null,
                "Only resize may reinitialize layout; the original Storage screen, menu and queries remain.");
        step("toggle-recovery", "Focus the retained EMI query at compact scale", () -> click(emiSearchBounds()),
                () -> emiSearchFocused() && emiSearchText().equals("diamond") && storageSettled(), null,
                "The compact reopen begins with the actual EMI field focused.");
        step("toggle-recovery", "Reopen the retained recipe over focused EMI", () -> { retainStorage(); altR(); },
                () -> {
                    if (!displayedRecoveryRecipe() || !separate() || !toggleContextIntact()) return false;
                    recordToggleRecovery("compact-reopen"); return true;
                }, "toggle-02-compact-selected-recipe", "The saved query and recipe survive compact reopening without leaking the command to either editor.");
        step("toggle-recovery", "Return to the original focused EMI field", this::altR,
                () -> !expanded() && emiSearchFocused() && toggleContextIntact(), null, "Native focus and exact queries survive the compact round trip.");
        step("toggle-recovery", "Accept native text after releasing the toggle", () -> type("x"),
                () -> !expanded() && emiSearchFocused() && emiSearchText().equals("diamondx") && focusParentIntact(), null,
                "Observe the added native character before restoring the query; ignored input cannot pass this check.");
        step("toggle-recovery", "Restore the native query with the real Backspace key", () -> key("BackSpace"),
                () -> {
                    if (expanded() || !emiSearchFocused() || !toggleContextIntact()) return false;
                    recordToggleRecovery("native-return"); return true;
                }, "toggle-03-compact-native-return", "Physical Backspace restores diamond; all toggle/owned key sets are released and the actual Storage controls remain aligned.");
        step("toggle-recovery", "Verify inventory after the affected Storage round trips", () -> command("verify_storage"),
                () -> replyAfterCommand() && serverStatus.storage(), null, "Independent server conservation before moving to the single native crafting menu.");
    }

    private boolean displayedRecoveryRecipe() {
        return expanded() && !bool(panel(), "guide") && !bool(panel(), "uses") && !bool(panel(), "details")
                && selected("minecraft:oak_planks") && currentRecipeIs("minecraft:oak_planks")
                && iimEditor().getValue().equals("minecraft:oak_planks");
    }

    private boolean toggleContextIntact() {
        require(emiSearchText().equals("diamond"), "The toggle changed the original EMI query");
        return focusParentIntact();
    }

    private void recordToggleRecovery(String stage) {
        require(((Set<?>) read(session(), "toggleKeys")).isEmpty() && ((Set<?>) read(session(), "blockedKeys")).isEmpty(),
                "The completed toggle left a key owned or held");
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("stage", stage); row.put("screen_class", mc.screen.getClass().getName());
        row.put("menu_id", mc.player.containerMenu.containerId); row.put("storage_session", storageNumber("session"));
        row.put("same_original_screen", mc.screen == retained.screen()); row.put("native_context_intact", toggleContextIntact());
        row.put("gui_scale", mc.getWindow().getGuiScale()); row.put("iim_expanded", expanded());
        row.put("iim_query", iimEditor().getValue()); row.put("selected_item", stackId((ItemStack) read(panel(), "selected")));
        row.put("recipe_id", currentRecipe().id().toString()); row.put("storage_query", storageQuery()); row.put("emi_query", emiSearchText());
        row.put("storage_focused", storageInputFocused()); row.put("emi_focused", emiSearchFocused()); row.put("owned_keys_released", true);
        toggleRecoveryObservations.putIfAbsent(stage, row);
    }

    private boolean nativeGridEmpty() {
        if (mc.player == null || !(mc.player.containerMenu instanceof net.minecraft.world.inventory.CraftingMenu)) return false;
        for (int i = 0; i <= 9; i++) if (!mc.player.containerMenu.getSlot(i).getItem().isEmpty()) return false;
        return true;
    }

    private boolean recoveryCursorIntact() {
        guideContextIntact();
        require(carried("minecraft:oak_log", 16) && ItemStack.isSameItemSameComponents(recoveryHeldStack, mc.player.containerMenu.getCarried()),
                "The held original stack changed while IIM owned input");
        require(inventorySnapshot().equals(recoveryHeldInventory) && nativeGridEmpty(), "The refused-fill path mutated inventory/grid/output");
        return true;
    }

    private boolean recoveredFillReady() {
        guideContextIntact();
        return carriedEmpty() && slotIs(0, "minecraft:oak_planks", 4) && gridCount("minecraft:oak_log") == 1
                && inventoryCount("minecraft:oak_log") == 15 && inventoryCount("minecraft:oak_planks") == 64;
    }

    private void clickRecoveryFill(String phase) {
        guideContextIntact();
        require(displayedRecoveryRecipe() && currentRecipe().transferable(), "The selected active native recipe and exact query are not displayed");
        Rect box = recoveryFillBounds();
        require(box != null, "The rendered server-validated Fill control is missing");
        recoveryClicks.add(Map.of("phase", phase, "rendered_hitbox", box, "menu_id", mc.player.containerMenu.containerId,
                "recipe_id", currentRecipe().id().toString(), "cursor_count", mc.player.containerMenu.getCarried().getCount(),
                "emi_query", emiSearchText(), "input", "physical native mouse click"));
        click(box);
    }

    private Rect recoveryFillBounds() {
        for (Object hit : (List<?>) read(panel(), "hits")) if (((String) read(hit, "tooltip")).startsWith("Server-validated fill.")) {
            return (Rect) read(hit, "box");
        }
        return null;
    }

    private void recordRecovery(String stage) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("stage", stage); row.put("menu_id", mc.player.containerMenu.containerId);
        row.put("screen_class", mc.screen.getClass().getName()); row.put("same_original_screen", mc.screen == retainedGuide.screen());
        row.put("same_original_menu", mc.player.containerMenu == retainedGuide.menu());
        row.put("cursor_item", stackId(mc.player.containerMenu.getCarried())); row.put("cursor_count", mc.player.containerMenu.getCarried().getCount());
        row.put("inventory_logs", inventoryCount("minecraft:oak_log")); row.put("inventory_planks", inventoryCount("minecraft:oak_planks"));
        row.put("grid_logs", gridCount("minecraft:oak_log")); row.put("grid_and_output_empty", nativeGridEmpty());
        row.put("output_item", stackId(mc.player.containerMenu.getSlot(0).getItem())); row.put("output_count", mc.player.containerMenu.getSlot(0).getItem().getCount());
        row.put("feedback", ClientCatalog.INSTANCE.feedback()); row.put("emi_query", emiSearchText());
        row.put("gui_scale", mc.getWindow().getGuiScale()); row.put("iim_expanded", expanded());
        row.put("iim_query", iimEditor().getValue()); row.put("selected_item", stackId((ItemStack) read(panel(), "selected")));
        recoveryObservations.putIfAbsent(stage, row);
    }

    private Map<String, Object> recoveryEvidence() {
        return Map.of("scope", "Actual Storage recipe reopen at both scales, then compact native crafting cursor refusal and same-menu retry",
                "observations", recoveryObservations, "fill_clicks", recoveryClicks, "toggle_observations", toggleRecoveryObservations,
                "storage_ui_executed", true, "storage_fill_executed", false,
                "fixture_command_inventory_writes_after_prepare", false, "production_fill_method_called_directly_by_probe", false);
    }

    private void searchInputScenarios() {
        step("bootstrap", "Prepare only the rapid-search input fixture", () -> { resize(1400, 900, 2); command("prepare"); },
                () -> serverAt("prepared") && ClientCatalog.INSTANCE.authoritative() && ItemIndex.INSTANCE.complete(), null,
                "The unchanged packaged candidate and approved public dependencies are reused; no focus, Details, Protein or fill regression is repeated.", 120_000);
        step("bootstrap", "Let startup notifications finish before measuring", () -> quietStarted = System.nanoTime(),
                () -> System.nanoTime() - quietStarted >= 20_000_000_000L, null,
                "Measurements are warm UI samples on the existing 30 FPS software-rendered fixture, not full-pack performance.");
        step("search-input", "Open actual Storage for the new edit sequence", () -> command("storage"), this::storageReady,
                null, "Actual Storage/EMI widgets remain enabled and provide the retained native context.");
        step("search-input", "Seed a native Storage query", () -> edit(storageBounds("chestSearchBounds"), "iron"),
                () -> storageQuery().equals("iron") && storageSettled(), null, "Known public fixture text, entered with physical keys.");
        step("search-input", "Seed a native EMI query", () -> edit(emiSearchBounds(), "diamond"),
                () -> emiSearchText().equals("diamond") && !emiSearchFocused(), null, "Both native query values must survive the new edit sequences.");
        step("search-input", "Open the packaged IIM user entry point", () -> {
            retainStorage(); searchIndexSnapshot = read(ItemIndex.INSTANCE, "entries");
            searchIndexRevision = ItemIndex.INSTANCE.revision(); searchIndexSize = ItemIndex.INSTANCE.size(); altR();
        }, () -> expanded() && separate() && iimEditor().isFocused() && searchNativeContextIntact(), null,
                "Use the unchanged Alt+R binding. No production search method or widget setter is called by this probe.");
        step("search-input", "Warm the real search worker before sampling", () -> {
            beginSearchSample("warm-up", "warm-up", "minecraft:oak_log", "minecraft:oak_log", 1);
            rapidQueries("minecraft:oak_log");
        }, this::searchSampleReady, null, "This initial sample is recorded separately and excluded from burst percentile summaries.");
        List<String> targets = List.of("minecraft:iron_ingot", "minecraft:gold_ingot", "minecraft:apple", "minecraft:feather",
                "minecraft:lapis_lazuli", "minecraft:nether_star", "minecraft:oak_log", "minecraft:ender_pearl");
        for (int i = 0; i < targets.size(); i++) {
            String target = targets.get(i), label = "burst-" + (i + 1);
            String capture = i == targets.size() - 1 ? "search-01-normal-latest-query" : null;
            step("search-input", "Rapid replacement " + label + " ends at " + target, () -> {
                beginSearchSample(label, "burst", target, target, 1);
                rapidQueries("minecraft:oak_planks", "@cobblemon", "zz_iim_no_such_item", target);
            }, this::searchSampleReady, capture,
                    "One native xdotool key stream replaces the query four times at 1 ms key delay; the final query must own the displayed result.");
        }
        step("search-input", "Recover to a genuine no-results query", () -> {
            beginSearchSample("no-results", "no-results", "zz_iim_no_such_item_2026", "", 0);
            rapidQueries("minecraft:iron_ingot", "zz_iim_no_such_item_2026");
        }, this::searchSampleReady, "search-02-normal-no-results",
                "The latest empty result must replace earlier populated results without touching either native search.");
        step("search-input", "Return before setting the compact viewport", this::altR,
                () -> !expanded() && searchNativeContextIntact(), null, "Close IIM normally after the burst, retaining the native menu.");
        step("search-input", "Set compact geometry for clipboard input", () -> resize(1000, 750, 3),
                () -> storageReady() && storageSettled() && mc.getWindow().getGuiScale() == 3
                        && mc.getWindow().getScreenWidth() == 1000 && mc.getWindow().getScreenHeight() == 750
                        && mc.screen == retained.screen() && mc.player.containerMenu.containerId == retained.menuId()
                        && storageNumber("session") == retained.storageSession() && storageQuery().equals("iron")
                        && emiSearchText().equals("diamond"), null,
                "Resize is setup for the uncovered compact edit sequence; it must retain native screen/menu identity.");
        step("search-input", "Open the compact IIM edit field", () -> { retainStorage(); altR(); },
                () -> expanded() && iimEditor().isFocused() && searchNativeContextIntact(), null, "Refresh only the observed layout lifecycle baseline after resize.");
        step("search-input", "Enter public fixture text to copy and cut", () -> {
            beginSearchSample("clipboard-seed", "clipboard-seed", "minecraft:iron_ingot", "minecraft:iron_ingot", 1);
            rapidQueries("minecraft:iron_ingot");
        }, this::searchSampleReady, null, "Clipboard input is created by typing this public item ID; no existing clipboard value is read.");
        step("search-input", "Copy and cut through native edit shortcuts", () -> {
            beginSearchSample("copy-cut", "clipboard", "", "", searchIndexSize);
            key("ctrl+a"); key("ctrl+c"); key("ctrl+x");
        }, this::searchSampleReady, "search-03-compact-cut-empty-catalog",
                "Ctrl+A/C/X must clear IIM and restore the complete item list while preserving Storage and EMI queries.");
        step("search-input", "Paste and edit at Home and End", () -> {
            beginSearchSample("paste-home-delete-end", "clipboard", "minecraft:iron_ingot", "minecraft:iron_ingot", 1);
            key("ctrl+v"); key("Home"); key("Delete"); type("m"); key("End");
        }, this::searchSampleReady, "search-04-compact-paste-and-edit",
                "Ctrl+V uses only the text copied in the preceding step; Home/Delete/type/End restore the exact item query and result.");
        step("search-input", "Return after the compact clipboard sequence", this::altR,
                () -> !expanded() && searchNativeContextIntact(), null,
                "Search, selection, clipboard and cursor-edit shortcuts must not mutate native menu contents or search values.");
        step("server-summary", "Verify conservation after rapid edits", () -> command("verify_storage"),
                () -> replyAfterCommand() && serverStatus.storage(), null, "Actual server-side inventory conservation, with no fill or brewing operation.");
        step("server-summary", "Finish only the search-input fixture", () -> command("finish"),
                () -> serverStatus != null && serverSequence > awaitedSequence && serverStatus.finished(), null,
                "Earlier focus, Details and recipe evidence remains under its original run and candidate identity.");
    }

    private boolean searchNativeContextIntact() {
        require(emiSearchText().equals("diamond"), "Rapid IIM editing changed the native EMI query");
        require(ItemIndex.INSTANCE.complete() && ItemIndex.INSTANCE.revision() == searchIndexRevision
                        && ItemIndex.INSTANCE.size() == searchIndexSize && read(ItemIndex.INSTANCE, "entries") == searchIndexSnapshot,
                "Ordinary search input unexpectedly rebuilt or replaced the complete item metadata cache");
        return focusParentIntact();
    }

    private void beginSearchSample(String label, String kind, String query, String item, int count) {
        require(expanded() && iimEditor().isFocused(), "A measured search needs the actual focused IIM field");
        searchNativeContextIntact();
        searchSampleLabel = label; searchSampleKind = kind; searchExpectedQuery = query; searchExpectedItem = item; searchExpectedCount = count;
        searchSampleStarted = System.nanoTime(); searchSerialBefore = searchSerial();
        searchSampleActive = true; searchSampleRecorded = false; searchLastFrame = 0;
        searchQueuePeak = 0; searchActivePeak = 0; searchFrameIntervals.clear();
    }

    private long searchSerial() {
        return ((java.util.concurrent.atomic.AtomicLong) read(ItemIndex.INSTANCE, "searchSerial")).get();
    }

    private void rapidQueries(String... queries) {
        List<String> arguments = new ArrayList<>(List.of("key", "--clearmodifiers", "--delay", "1"));
        for (String query : queries) {
            arguments.add("ctrl+a"); arguments.add("BackSpace");
            for (char character : query.toCharArray()) arguments.add(switch (character) {
                case ':' -> "colon"; case '_' -> "underscore"; case '@' -> "at";
                default -> Character.toString(character);
            });
        }
        enqueue(arguments.toArray(String[]::new));
    }

    private void observeSearchFrame() {
        if (!searchInputOnly || !searchSampleActive) return;
        long now = System.nanoTime();
        if (searchLastFrame != 0 && searchFrameIntervals.size() < 4096)
            searchFrameIntervals.add((now - searchLastFrame) / 1_000_000.0);
        searchLastFrame = now;
        var worker = (java.util.concurrent.ThreadPoolExecutor) read(ItemIndex.INSTANCE, "worker");
        searchQueuePeak = Math.max(searchQueuePeak, worker.getQueue().size());
        searchActivePeak = Math.max(searchActivePeak, worker.getActiveCount());
    }

    private boolean searchSampleReady() {
        searchNativeContextIntact();
        boolean coherent = iimEditor().isFocused() && iimEditor().getValue().equals(searchExpectedQuery)
                && matches().size() == searchExpectedCount && (searchExpectedItem.isEmpty() || match(searchExpectedItem) == 0)
                && !bool(panel(), "awaitingPaint") && ((Number) read(panel(), "queryStarted")).longValue() >= searchSampleStarted;
        if (searchSampleRecorded) {
            require(coherent, "A stale result replaced the final completed search result");
            return true;
        }
        if (!coherent) return false;
        var worker = (java.util.concurrent.ThreadPoolExecutor) read(ItemIndex.INSTANCE, "worker");
        int queueCapacity = worker.getQueue().size() + worker.getQueue().remainingCapacity();
        require(queueCapacity == 1 && worker.getMaximumPoolSize() == 1 && searchQueuePeak <= 1 && searchActivePeak <= 1,
                "Search work is not bounded to one worker and one pending query");
        double compute = ((Number) read(panel(), "searchMs")).doubleValue();
        double paint = ((Number) read(panel(), "displayedLatencyMs")).doubleValue();
        require(Double.isFinite(compute) && compute >= 0 && Double.isFinite(paint) && paint >= 0,
                "Production search timing is not finite");
        long requests = searchSerial() - searchSerialBefore;
        require(requests >= (searchSampleKind.equals("burst") ? 60 : 1), "The physical input did not issue the expected search requests");
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("label", searchSampleLabel); row.put("kind", searchSampleKind); row.put("query", searchExpectedQuery);
        row.put("result_count", matches().size()); row.put("final_item", searchExpectedItem); row.put("issued_search_requests", requests);
        row.put("search_compute_ms", compute); row.put("request_to_first_render_ms", paint);
        row.put("native_batch_start_to_observed_result_ms", (System.nanoTime() - searchSampleStarted) / 1_000_000.0);
        row.put("gui_scale", mc.getWindow().getGuiScale()); row.put("item_index_size", searchIndexSize);
        row.put("item_index_revision", searchIndexRevision); row.put("item_index_snapshot_reused", true);
        row.put("pending_query_capacity", queueCapacity); row.put("observed_peak_pending_queries", searchQueuePeak);
        row.put("observed_peak_active_workers", searchActivePeak); row.put("frame_interval_ms", statistics(searchFrameIntervals));
        row.put("native_queries_and_inventory_preserved", true); row.put("status", "passed"); searchSamples.add(row);
        searchSampleActive = false; searchSampleRecorded = true;
        return true;
    }

    private static Map<String, Object> statistics(List<Double> values) {
        List<Double> sorted = values.stream().sorted().toList();
        if (sorted.isEmpty()) return Map.of("samples", 0);
        return Map.of("samples", sorted.size(), "median", sorted.get((sorted.size() - 1) / 2),
                "p95", sorted.get(Math.max(0, (int) Math.ceil(sorted.size() * 0.95) - 1)), "maximum", sorted.getLast());
    }

    private Map<String, Object> searchMetrics() {
        Map<String, Object> data = new LinkedHashMap<>();
        List<Map<String, Object>> bursts = searchSamples.stream().filter(row -> row.get("kind").equals("burst")).toList();
        data.put("scope", "Actual keyboard query replacement and edit shortcuts in the pinned Storage/EMI fixture; warm UI timings only");
        data.put("measurement_notes", "Production search compute and request-to-first-render counters are read without mutation. Native batch latency includes typing and process/tick scheduling. Frame intervals include the host software renderer and 30 FPS cap; no full-pack or hardware FPS claim.");
        data.put("max_fps", 30); data.put("item_index_size", searchIndexSize); data.put("samples", List.copyOf(searchSamples));
        data.put("burst_samples", bursts.size());
        for (String metric : List.of("search_compute_ms", "request_to_first_render_ms", "native_batch_start_to_observed_result_ms"))
            data.put(metric, statistics(bursts.stream().map(row -> ((Number) row.get(metric)).doubleValue()).toList()));
        data.put("production_commit", property("iim.test.productionCommit")); data.put("candidate_sha256", property("iim.packaged.expectedSha256"));
        data.put("harness_commit", property("iim.test.commit")); data.put("actions_run", property("iim.test.run"));
        return data;
    }

    private void textScenarios() {
        step("bootstrap", "Prepare only the text continuation fixture", () -> { resize(1000, 750, 3); command("prepare"); },
                () -> serverAt("prepared") && ClientCatalog.INSTANCE.authoritative() && ItemIndex.INSTANCE.complete(), null,
                "Existing green focus/shortcut/Protein/fill checks are reused; this run targets the refresh-sensitive Details page.", 120_000);
        step("bootstrap", "Allow initial notifications to expire", () -> quietStarted = System.nanoTime(),
                () -> System.nanoTime() - quietStarted >= 20_000_000_000L, null, "Original game frames with ordinary rendering.");
        step("text-snapshot", "Open exact Storage at compact scale", () -> command("storage"), this::storageReady,
                null, "The actual pinned Storage and EMI fixture remains enabled.");
        step("text-snapshot", "Open IIM using the production key", () -> { retainStorage(); altR(); },
                () -> expanded() && separate() && focusParentIntact(), null, "Native parent menu remains alive.");
        step("text-snapshot", "Find Iron Ingot through actual search", () -> searchIim("minecraft:iron_ingot"),
                () -> match("minecraft:iron_ingot") >= 0 && !iimEditor().isFocused(), null, "Public item search supplies the item for the long server notice.");
        step("text-snapshot", "Open the current server Item Guide", () -> key("g"),
                () -> guideReady() && selected("minecraft:iron_ingot") && statusReadable(), null,
                "The notice must be a completed server response before opening Details.");
        step("text-snapshot", "Read the full real notice at compact scale", () -> {
            require(guideReady(), "Cannot snapshot an unfinished server notice");
            snapshotNotice = ClientGuide.INSTANCE.notice(); snapshotRevision = ClientGuide.INSTANCE.revision();
            require(snapshotNotice.length() > 100, "The expected complete server notice is unavailable");
            clickHit("Read full status");
        }, () -> snapshotReadable(false), "text-01-compact-full-notice",
                "The physical Details button exposes the exact full notice captured from the ready server guide.");
        step("text-snapshot", "Keep the notice stable through background refresh", () -> snapshotStarted = System.nanoTime(),
                () -> snapshotReadable(false) && ClientGuide.INSTANCE.revision() > snapshotRevision
                        && System.nanoTime() - snapshotStarted >= 12_000_000_000L, null,
                "At least twelve seconds and an actual guide revision pass; the snapshot must remain byte-for-byte unchanged.");
        step("text-snapshot", "Reach the complete text end after refresh", () -> key("End"),
                () -> snapshotReadable(true), "text-02-compact-end-after-refresh",
                "The same real notice remains in the complete wrapped text; End reaches its final controls line.");
        step("text-snapshot", "Rewrap the same notice at normal scale", () -> { key("Home"); resize(1400, 900, 2); },
                () -> mc.getWindow().getScreenWidth() == 1400 && mc.getWindow().getScreenHeight() == 900
                        && mc.getWindow().getGuiScale() == 2 && snapshotReadable(false),
                "text-03-normal-snapshot-after-resize", "Resize changes wrapping without replacing the notice or dropping characters.");
        step("text-snapshot", "Return to the guide and native menu context", () -> key("Escape"),
                () -> expanded() && !bool(panel(), "details") && guideReady() && mc.screen == retained.screen()
                        && mc.player.containerMenu.containerId == retained.menuId() && storageNumber("session") == retained.storageSession()
                        && !bool(mc.screen, "retired") && !bool(mc.screen, "cleaned"), null,
                "The current guide and original Storage menu/session remain available after Details.");
        step("server-summary", "Check inventory conservation only", () -> command("verify_storage"),
                () -> replyAfterCommand() && serverStatus.storage(), null, "No fill or brewing operation is permitted.");
        step("server-summary", "Finish the text-only fixture", () -> command("finish"),
                () -> serverStatus != null && serverSequence > awaitedSequence && serverStatus.finished(), null,
                "Previous keyboard and recipe checks keep their original run/JAR identities.");
    }

    private boolean snapshotReadable(boolean atEnd) {
        if (!detailsReadable(atEnd)) return false;
        String current = (String) read(panel(), "detailsFullText");
        require(current.contains(snapshotNotice), "Details lost the original completed server notice during refresh");
        if (snapshotText.isEmpty()) snapshotText = current;
        require(current.equals(snapshotText), "Details text changed while the player was reading it");
        return true;
    }

    private void focusScenarios() {
        step("bootstrap", "Prepare the isolated focus fixture", () -> {
            resize(1400, 900, 2); command("prepare");
        }, () -> serverAt("prepared") && ClientCatalog.INSTANCE.authoritative() && ItemIndex.INSTANCE.complete(), null,
                "Same exact public dependency fixture; no recipe filling or Protein scenario is executed.", 120_000);
        step("bootstrap", "Allow normal startup notifications to expire", () -> quietStarted = System.nanoTime(),
                () -> System.nanoTime() - quietStarted >= 20_000_000_000L, null, "Unmodified original framebuffer captures.");

        step("focus-storage", "Open actual Storage at compact scale", () -> { resize(1000, 750, 3); command("storage"); },
                this::storageReady, null, "Actual native Storage screen at GUI scale three.");
        step("focus-storage", "Leave the native Storage search focused", () -> editFocused(storageBounds("chestSearchBounds"), "iron"),
                () -> storageQuery().equals("iron") && storageSettled() && storageInputFocused(), null,
                "No Enter or synthetic focus changes: the real native search retains keyboard focus.");
        step("focus-storage", "Open IIM from the focused Storage field", () -> { retainStorage(); altR(); },
                () -> expanded() && separate() && storageContextIntact() && iimEditor().isFocused(), null,
                "Unchanged production Alt+R; native screen/menu remain alive.");
        step("focus-storage", "Type into IIM without changing Storage search", () -> replaceFocused("minecraft:stick"),
                () -> focusParentIntact() && storageQuery().equals("iron") && iimEditor().getValue().equals("minecraft:stick")
                        && match("minecraft:stick") >= 0,
                "focus-01-storage-search-owned", "Actual compact IIM receives text while the native Storage query remains iron.");
        step("focus-storage", "Return keyboard ownership to Storage", this::altR,
                () -> !expanded() && storageContextIntact() && storageInputFocused(), null,
                "Returning preserves the original focused native field.");
        step("focus-storage", "Continue native typing without clicking again", () -> replaceFocused("gold"),
                () -> storageQuery().equals("gold") && storageSettled() && storageInputFocused(),
                "focus-02-storage-focus-restored", "Native search receives keyboard input immediately after IIM closes.");
        step("focus-storage", "Confirm unchanged Storage inventory", () -> command("verify_storage"),
                () -> replyAfterCommand() && serverStatus.storage(), null, "Item/component totals remain unchanged.");

        step("focus-emi", "Open actual Storage at normal scale", () -> { resize(1400, 900, 2); command("storage"); },
                this::storageReady, null, "Actual Storage and installed EMI remain enabled.");
        step("focus-emi", "Leave EMI search focused before opening IIM", () -> editFocused(emiSearchBounds(), "diamond"),
                () -> emiSearchFocused() && emiSearchText().equals("diamond"), null,
                "Reproduces the previously unverified pre-focused EMI case using physical input.");
        step("focus-emi", "Open IIM while EMI still has a focused search", () -> { retainStorage(); altR(); },
                () -> expanded() && separate() && focusParentIntact() && iimEditor().isFocused(), null,
                "The opener must work without clearing or disabling EMI's native field.");
        step("focus-emi", "Keep IIM typing out of the hidden EMI field", () -> replaceFocused("minecraft:iron_ingot"),
                () -> {
                    focusParentIntact();
                    require(emiSearchText().equals("diamond"), "IIM input changed the hidden EMI query: " + emiSearchText());
                    return iimEditor().getValue().equals("minecraft:iron_ingot") && match("minecraft:iron_ingot") >= 0;
                }, "focus-03-emi-search-isolated", "IIM owns key and character input; EMI's original diamond query is preserved.");
        step("focus-emi", "Return to EMI's original focused search", this::altR,
                () -> !expanded() && storageContextIntact() && emiSearchFocused() && emiSearchText().equals("diamond"), null,
                "Native EMI focus remains available after the modal view closes.");
        step("focus-emi", "Continue native EMI typing without another click", () -> type("x"),
                () -> emiSearchText().equals("diamondx") && emiSearchFocused(),
                "focus-04-emi-focus-restored", "Physical character input returns to EMI after IIM is closed.");
        step("focus-emi", "Leave native EMI search normally", () -> key("Return"), () -> !emiSearchFocused(), null,
                "The field is defocused only after the focus-restoration assertion has passed.");

        step("focus-shortcuts", "Restore the unfiltered native EMI overlay", () -> { command("storage"); }, this::storageReady, null,
                "Independent native context for hidden-overlay shortcut checks.");
        step("focus-shortcuts", "Populate EMI underneath the IIM view", () -> edit(emiSearchBounds(), ""),
                () -> emiSearchText().isEmpty() && !emiSearchFocused(), null, "Real EMI index remains enabled and unfiltered.");
        step("focus-shortcuts", "Open the production IIM viewer", () -> { retainStorage(); altR(); },
                () -> expanded() && separate() && focusParentIntact(), null, "No direct invocation of an IIM key or click handler.");
        step("focus-shortcuts", "Search and leave the IIM editor", () -> searchIim("minecraft:iron_ingot"),
                () -> match("minecraft:iron_ingot") >= 0 && !iimEditor().isFocused(), null, "Enter returns keyboard navigation to IIM.");
        step("focus-shortcuts", "Press R over an occupied hidden EMI position", () -> {
            Rect b = bounds(); movePointer(b.right() - 52, b.y() + 57); key("r");
        }, () -> focusParentIntact() && selected("minecraft:iron_ingot") && !bool(panel(), "uses"), null,
                "Same normal-scale overlay position that intercepted the earlier Get click; native EMI must not open another screen.");
        step("focus-shortcuts", "Keep uses and guide keys inside IIM", () -> key("u"),
                () -> focusParentIntact() && bool(panel(), "uses"), null, "Actual U key remains owned by IIM.");
        step("focus-shortcuts", "Show the actual server guide with G", () -> key("g"),
                () -> focusParentIntact() && guideReady() && emiSearchText().isEmpty() && (focusBaseline || statusReadable()),
                "focus-05-shortcuts-and-normal-footer", "R/U/G keep the native Storage context and populated EMI query intact.");
        if (!focusBaseline) {
            step("text-normal", "Open complete status text with F1", () -> key("F1"),
                    () -> focusParentIntact() && detailsReadable(false), "text-06-normal-full-details",
                    "The full real server notice and controls are accessible, with no silently dropped characters.");
            step("text-normal", "Escape returns from details to the guide", () -> key("Escape"),
                    () -> expanded() && !bool(panel(), "details") && guideReady(), null, "Details do not close the native menu or IIM.");
            step("text-normal", "Preserve the native fullscreen key while IIM owns input", () -> key("F11"),
                    () -> mc.getWindow().isFullscreen() && expanded() && guideReady() && statusReadable(),
                    "text-06b-fullscreen-footer", "The early keyboard hook preserves the real fullscreen binding and recalculates text bounds.");
            step("text-normal", "Return from fullscreen through the native key", () -> key("F11"),
                    () -> !mc.getWindow().isFullscreen() && mc.getWindow().getScreenWidth() == 1400
                            && mc.getWindow().getScreenHeight() == 900 && expanded() && statusReadable(), null,
                    "Original window size restored before the compact resize check.");
            step("text-compact", "Recalculate the open guide at compact scale", () -> resize(1000, 750, 3),
                    () -> expanded() && guideReady() && mc.getWindow().getGuiScale() == 3 && statusReadable(),
                    "text-07-compact-wrapped-footer", "Bounded footer wrapping plus a visible Details control; native slots are not moved by IIM.");
            step("text-compact", "Open full details through the actual button", () -> clickHit("Read full status"),
                    () -> detailsReadable(false), null, "Physical click hits the rendered Details control.");
            step("text-compact", "Reach the end of full details by keyboard", () -> key("End"),
                    () -> detailsReadable(true), "text-08-compact-details-end",
                    "The last wrapped line is reachable at compact scale; the whole text is retained without clipping.");
            step("text-compact", "Return to the start and back to the guide", () -> { key("Home"); key("Escape"); },
                    () -> expanded() && !bool(panel(), "details") && guideReady(), null, "Details navigation preserves the selected item and native context.");
        }
        step("server-summary", "Confirm focused checks conserved the actual inventory", () -> command("verify_storage"),
                () -> replyAfterCommand() && serverStatus.storage(), null, "No fill or brewing command is permitted in this scope.");
        step("server-summary", "Finish only the focus server scope", () -> command("finish"),
                () -> serverStatus != null && serverSequence > awaitedSequence && serverStatus.finished(), null,
                "Earlier green fill/brewing results are reused with their original JAR identity, not rerun or relabeled.");
    }

    private void replaceFocused(String value) { key("ctrl+a"); key("BackSpace"); type(value); }
    private void editFocused(Rect area, String value) { click(area); replaceFocused(value); }
    private EditBox iimEditor() { return (EditBox) read(panel(), bool(panel(), "guide") ? "guideSearch" : "search"); }
    private boolean storageInputFocused() { return ((EditBox) read(mc.screen, "input")).isFocused(); }
    private boolean focusParentIntact() {
        require(retained != null && mc.screen == retained.screen(), "IIM keyboard input escaped to another screen: " + state());
        return storageContextIntact();
    }
    private void clickHit(String prefix) {
        for (Object hit : (List<?>) read(panel(), "hits")) if (((String) read(hit, "tooltip")).startsWith(prefix)) {
            click((Rect) read(hit, "box")); return;
        }
        throw new IllegalStateException("The rendered control is missing: " + prefix);
    }
    private boolean statusReadable() {
        Rect area = (Rect) read(panel(), "statusTextBounds");
        List<?> lines = (List<?>) read(panel(), "statusVisible");
        if (area.height() == 0 || lines.isEmpty()) return false;
        Rect details = (Rect) read(panel(), "statusDetailsBounds");
        // A resize changes screen/plan geometry before the next rendered footer.
        // Wait for that frame; persistent out-of-bounds geometry still times out.
        if (area.right() > bounds().right() || area.bottom() > bounds().bottom()
                || details.right() > bounds().right() || details.bottom() > bounds().bottom()) return false;
        require(!lines.isEmpty() && lines.size() <= 2 && area.height() >= lines.size() * mc.font.lineHeight,
                "Footer rows exceed their reserved height");
        for (Object line : lines) require(mc.font.width((net.minecraft.util.FormattedCharSequence) line) <= area.width(),
                "A visible footer line exceeds its reserved width");
        require(!area.intersects(details) && bounds().contains(details.x(), details.y())
                && details.right() <= bounds().right() && details.bottom() <= bounds().bottom(), "Details control overlaps the footer text or viewport");
        return true;
    }
    private boolean detailsReadable(boolean atEnd) {
        if (!bool(panel(), "details")) return false;
        if ((Integer) read(panel(), "cachedDetailsWidth") < 0) return false;
        Rect area = (Rect) read(panel(), "detailArea");
        List<?> lines = (List<?>) read(panel(), "detailLines");
        if (area.height() == 0 || lines.isEmpty()) return false;
        StringBuilder reconstructed = new StringBuilder();
        for (Object value : lines) {
            var line = (net.minecraft.util.FormattedCharSequence) value;
            require(mc.font.width(line) <= area.width(), "A details line exceeds the available width");
            line.accept((index, style, codePoint) -> { reconstructed.appendCodePoint(codePoint); return true; });
        }
        String complete = (String) read(panel(), "detailsFullText");
        require(reconstructed.toString().replaceAll("\\s+", "").equals(complete.replaceAll("\\s+", "")),
                "Wrapped details discarded some of the actual text");
        int scroll = (Integer) read(panel(), "detailsScroll"), rows = (Integer) read(panel(), "detailVisibleRows");
        require(rows > 0 && rows * (mc.font.lineHeight + 1) <= area.height(), "Details rows overlap controls");
        require(scroll >= 0 && scroll <= Math.max(0, lines.size() - rows), "Details scroll is outside the complete text");
        return !atEnd || scroll == Math.max(0, lines.size() - rows);
    }

    private void scenarios() {
        step("bootstrap", "Prepare the actual temporary fixture", () -> {
            resize(1400, 900, 2); command("prepare");
        }, () -> serverAt("prepared") && inventoryCount("minecraft:oak_log") == 16
                && ClientCatalog.INSTANCE.authoritative() && ItemIndex.INSTANCE.complete(), null,
                "Actual Storage/Cobblemon blocks and registered items in a fresh loopback-only fixture world.", 120_000);
        step("bootstrap", "Allow initial notifications to expire", () -> quietStarted = System.nanoTime(),
                () -> System.nanoTime() - quietStarted >= 20_000_000_000L, null,
                "Twenty seconds of ordinary rendering; notifications and original images are not altered.");

        step("storage-normal", "Open the real Storage cube", () -> command("storage"), this::storageReady, null,
                "Normal registered block-use path opens dev.anya.storage.Client$Screen; no substitute screen.");
        step("storage-normal", "Use the real EMI search field", () -> edit(emiSearchBounds(), "diamond"),
                () -> emiSearchText().equals("diamond"), null,
                "Physical mouse/key input reaches EMI's installed search widget without disabling JEI or EMI.");
        step("storage-normal", "Use the real Storage search field", () -> edit(storageBounds("chestSearchBounds"), "iron"),
                () -> storageQuery().equals("iron") && storageSettled() && storageNumber("resultCount") == 1, null,
                "Native transformed search coordinates, debounce and server acknowledgement.");
        step("storage-normal", "Open Storage settings at normal scale", () -> click(storageBounds("chestDrawerBounds")),
                () -> storageBoolean("chestDrawerOpen") && emiSearchText().equals("diamond"),
                "01-storage-normal-with-emi", "Actual Storage controls and actual EMI overlay, GUI scale two; JEI remains installed.");
        step("storage-normal", "Open IIM with its production Alt+R binding", () -> {
            retainStorage(); altR();
        }, () -> expanded() && separate() && storageContextIntact(), null,
                "The real Alt modifier is held through GLFW; no temporary key rebinding.");
        step("storage-normal", "Search the actual Protein item", () -> searchIim("cobblemon:protein"),
                () -> match("cobblemon:protein") >= 0 && storageContextIntact(), null,
                "Read the packaged viewer's indexed registry item through its real search control.");
        step("storage-normal", "Select Protein in IIM", () -> select("cobblemon:protein"),
                () -> selected("cobblemon:protein") && recipeIndex(PROTEIN_RECIPE) >= 0, null,
                "The recipe card must come from the active server's actual Cobblemon brewing recipe.");
        step("storage-normal", "Display the exact vitamin recipe", () -> chooseRecipe(PROTEIN_RECIPE),
                () -> currentRecipeIs(PROTEIN_RECIPE) && proteinRecipeCorrect() && storageContextIntact(),
                "02-storage-iim-protein-recipe", "PP Up plus Kelpsy Berry yields Protein; manual transfer is explicit. Same Storage screen/menu/query/drawer remain alive.");
        step("storage-normal", "Return without replacing Storage", this::altR,
                () -> !expanded() && storageContextIntact(), null,
                "Screen identity, menu ID/session, query, scroll, drawer, initialization count and inventory are retained.");
        step("storage-normal", "Check returned native drawer hitbox", () -> click(storageBounds("chestDrawerBounds")),
                () -> !storageBoolean("chestDrawerOpen"), null,
                "A real click closes the existing Storage drawer after leaving IIM.");
        step("storage-normal", "Reopen the native drawer", () -> click(storageBounds("chestDrawerBounds")),
                () -> storageBoolean("chestDrawerOpen"), null, "The same native control remains interactive.");
        step("storage-normal", "Check returned EMI search hitbox", () -> edit(emiSearchBounds(), "iron"),
                () -> emiSearchText().equals("iron") && storageQuery().equals("iron")
                        && mc.screen == retained.screen(), "03-storage-return-and-emi-input",
                "EMI receives real input after IIM closes; the Storage query remains unchanged and no overlay was disabled.");
        step("storage-normal", "Verify unchanged Storage contents on the server", () -> command("verify_storage"),
                () -> replyAfterCommand() && serverStatus.storage(), null, "Actual cube and player counts/cursor are checked on the server.");

        step("storage-compact", "Open a fresh real Storage view for compact checks", () -> command("storage"),
                this::storageReady, null, "Independent compact scenario using the actual Storage cube.");
        step("storage-compact", "Set the compact viewport and actual GUI scale", () -> resize(1000, 750, 3),
                () -> mc.getWindow().getGuiScale() == 3 && storageReady() && storageSettled(), null,
                "Storage performs its own native layout; IIM does not translate its custom grid.");
        step("storage-compact", "Clear native Storage search before scrolling", () -> edit(storageBounds("chestSearchBounds"), ""),
                () -> storageQuery().isEmpty() && storageSettled() && storageNumber("resultCount") == 216, null,
                "Use the real search field so a persisted query cannot turn the scroll check into a filtered one-row view.");
        step("storage-compact", "Scroll through the native cube controls", () -> {
            priorScroll = storageNumber("firstSlot"); click(storageBounds("chestControlBounds", 46));
        }, () -> storageSettled() && storageNumber("firstSlot") > priorScroll,
                "04-storage-compact-native", "Native scroll control at compact GUI dimensions advances the actual server-backed cube viewport.");
        step("storage-compact", "Open compact IIM without losing scroll", () -> { retainStorage(); altR(); },
                () -> expanded() && separate() && storageContextIntact(), null,
                "With installed viewers the dedicated view is the expected safe fallback, not automatic docking.");
        step("storage-compact", "Search in the compact dedicated view", () -> searchIim("minecraft:iron_ingot"),
                () -> match("minecraft:iron_ingot") >= 0 && storageContextIntact(),
                "05-storage-compact-iim", "Actual packaged IIM at GUI scale three with the original Storage scroll context retained.");
        step("storage-compact", "Return to compact Storage", this::altR,
                () -> !expanded() && storageContextIntact(), null, "Exact parent/menu and scroll position survive the dedicated view.");
        step("storage-compact", "Use the returned compact scroll hitbox", () -> {
            priorScroll = storageNumber("firstSlot"); click(storageBounds("chestControlBounds", 45));
        }, () -> storageSettled() && storageNumber("firstSlot") < priorScroll, null,
                "A real click at the current compact control bounds scrolls the server viewport upward.");
        step("storage-compact", "Use the returned compact settings hitbox", () -> click(storageBounds("chestDrawerBounds")),
                () -> storageBoolean("chestDrawerOpen"), "06-storage-compact-return-controls",
                "Actual compact Storage controls remain aligned and interactive after the IIM view.");
        step("storage-compact", "Verify compact Storage inventory conservation", () -> command("verify_storage"),
                () -> replyAfterCommand() && serverStatus.storage(), null, "The real cube and player inventory remain unchanged.");

        step("native-fill", "Open a real crafting table", () -> { resize(1400, 900, 2); command("craft"); },
                () -> mc.screen instanceof CraftingScreen && session() != null && !expanded(), null,
                "Native server crafting menu, with actual EMI/JEI still loaded.");
        step("native-fill", "Open IIM above the real crafting menu", this::altR,
                () -> expanded() && separate(), null, "Production Alt+R entry with viewer coexistence policy intact.");
        step("native-fill", "Search oak planks through the UI", () -> searchIim("minecraft:oak_planks"),
                () -> match("minecraft:oak_planks") >= 0, null, "Real input events drive search.");
        step("native-fill", "Select the craftable result", () -> select("minecraft:oak_planks"),
                () -> selected("minecraft:oak_planks") && recipeIndex("minecraft:oak_planks") >= 0, null, "Actual active recipe.");
        step("native-fill", "Choose the exact native oak-planks recipe", () -> chooseRecipe("minecraft:oak_planks"),
                () -> currentRecipeIs("minecraft:oak_planks"), null, "Exact recipe identity is observed before fill.");
        step("native-fill", "Click the packaged IIM Fill recipe button", () -> {
            initialLogs = inventoryCount("minecraft:oak_log");
            Rect area = bounds(); click(area.x() + area.width() / 2.0, area.bottom() - 54);
        }, () -> stackId(mc.player.containerMenu.getSlot(0).getItem()).equals("minecraft:oak_planks")
                && mc.player.containerMenu.getSlot(0).getItem().getCount() == 4
                && inventoryCount("minecraft:oak_log") == initialLogs - 1 && gridCount("minecraft:oak_log") == 1
                && inventoryCount("minecraft:oak_planks") == 64, "07-native-fill-through-iim",
                "Real button request and native server validation move one existing log; four normal output planks remain untaken.");
        step("native-fill", "Reveal the real filled crafting grid", this::altR,
                () -> !expanded() && mc.screen instanceof CraftingScreen && slotIs(0, "minecraft:oak_planks", 4)
                        && gridCount("minecraft:oak_log") == 1 && inventoryCount("minecraft:oak_planks") == 64,
                "07b-native-filled-grid", "Actual native crafting grid and four untaken result planks after closing IIM; EMI/JEI remain loaded.");
        step("native-fill", "Verify actual fill conservation on the server", () -> command("verify_fill"),
                () -> replyAfterCommand() && serverStatus.fill(), null, "Server confirms the real crafting grid and inventory.");

        step("item-guide", "Open an independent native context for source checks", () -> { resize(1400, 900, 2); command("craft"); },
                () -> mc.screen instanceof CraftingScreen && session() != null && !expanded(), null,
                "Independent source-guide checks can still run after a Storage/fill integration failure.");
        step("item-guide", "Clear native EMI search for populated-overlay regression", () -> edit(emiSearchBounds(), ""),
                () -> mc.screen instanceof CraftingScreen && !expanded() && emiSearchText().isEmpty(), null,
                "Real input clears EMI's filter; its populated item overlay remains active underneath IIM throughout the guide checks.");
        step("item-guide", "Open the player Item Guide entry point", () -> { retainGuideContext(); altR(); },
                () -> expanded() && separate(), null, "Actual packaged viewer; no synthetic guide screen.");
        step("item-guide", "Search the enabled loot example", () -> searchIim("minecraft:totem_of_undying"),
                () -> match("minecraft:totem_of_undying") >= 0, null, "Search the actual registered item.");
        step("item-guide", "Select Totem of Undying", () -> select("minecraft:totem_of_undying"),
                () -> selected("minecraft:totem_of_undying"), null, "Guide remains accessible for an item with no crafting recipe.");
        step("item-guide", "Click How to get for the enabled item", this::clickGet,
                () -> guideReady() && ClientGuide.INSTANCE.sources("mob").stream().anyMatch(source ->
                        source.sourceId().equals("minecraft:entities/evoker")), null,
                "Wait for an actual permitted server loot-table response.");
        step("item-guide", "Show the enabled Evoker source", () -> searchIim("evoker"),
                () -> guideReady() && ClientGuide.INSTANCE.sources("evoker").stream().anyMatch(source ->
                        source.sourceId().equals("minecraft:entities/evoker")), "08-enabled-evoker-item-guide",
                "Actual effective Evoker table evidence with conditional/unknown availability labels.");
        step("item-guide", "Return to native viewer item search", this::returnToItems,
                () -> !bool(panel(), "guide") && ((ItemStack) read(panel(), "selected")).isEmpty(), null,
                "Normal recipe/item navigation in the same installed viewer.");
        step("item-guide", "Search the still-registered Pasture item", () -> searchIim("cobblemon:pasture"),
                () -> match("cobblemon:pasture") >= 0, null, "The item remains registered while its real recipe is disabled.");
        step("item-guide", "Display Pasture's effective recipe state", () -> select("cobblemon:pasture"),
                () -> selected("cobblemon:pasture") && recipes().isEmpty()
                        && ClientCatalog.INSTANCE.all().stream().noneMatch(recipe -> recipe.id().toString().equals("cobblemon:pasture")),
                "09-disabled-pasture-recipes", "The original TOP-priority restriction removes the recipe; IIM does not reconstruct it from bundled JSON.");
        step("item-guide", "Display Pasture's Item Guide state", this::clickGet,
                () -> guideReady() && ClientGuide.INSTANCE.sources("").stream().noneMatch(source ->
                        source.kind().equals("recipe") && source.sourceId().equals("cobblemon:pasture")),
                "10-disabled-pasture-item-guide", "No disabled Pasture crafting source is advertised; unknown/hidden/scripted sources are not called impossible.");

        step("vitamin", "Open the actual empty brewing stand", () -> { resize(1400, 900, 2); command("brewing"); },
                () -> mc.screen instanceof BrewingStandScreen && !expanded()
                        && mc.player.containerMenu.getSlot(0).getItem().isEmpty()
                        && inventoryCount("cobblemon:pp_up") == 1 && inventoryCount("cobblemon:kelpsy_berry") == 1, null,
                "Real registered brewing stand and the original controlled player ingredients.");
        step("vitamin", "Pick up PP Up with a normal inventory click", () -> clickPlayerItem("cobblemon:pp_up"),
                () -> carried("cobblemon:pp_up", 1), null, "Physical GLFW click, no server stand.setItem or synthetic output.");
        step("vitamin", "Place PP Up in the actual bottle slot", () -> clickNativeSlot(0),
                () -> carriedEmpty() && slotIs(0, "cobblemon:pp_up", 1), null, "Cobblemon's real slot validation accepts its bottle input.");
        step("vitamin", "Pick up the real Kelpsy Berry", () -> clickPlayerItem("cobblemon:kelpsy_berry"),
                () -> carried("cobblemon:kelpsy_berry", 1), null, "Actual inventory ingredient.");
        step("vitamin", "Place the berry in the real reagent slot", () -> clickNativeSlot(3),
                () -> carriedEmpty() && slotIs(0, "cobblemon:pp_up", 1) && slotIs(3, "cobblemon:kelpsy_berry", 1),
                "11-vitamin-brewing-before", "Native brewing screen before fuel: actual PP Up and Kelpsy Berry are visible in their accepted slots.");
        step("vitamin", "Pick up the original blaze powder", () -> clickPlayerItem("minecraft:blaze_powder"),
                () -> carried("minecraft:blaze_powder", 1), null, "The test does not create fuel during brewing.");
        step("vitamin", "Insert fuel through the actual brewing screen", () -> clickNativeSlot(4),
                () -> carriedEmpty() && mc.player.containerMenu instanceof BrewingStandMenu menu && menu.getBrewingTicks() > 0,
                null, "Observe the real nonzero brew timer after normal menu input.");
        step("vitamin", "Wait for the real Protein output", () -> {},
                () -> slotIs(0, "cobblemon:protein", 1) && mc.player.containerMenu.getSlot(3).getItem().isEmpty()
                        && carriedEmpty() && inventoryCount("cobblemon:pp_up") == 0
                        && inventoryCount("cobblemon:kelpsy_berry") == 0,
                "12-vitamin-brewing-after", "Actual ticking stand completes PP Up + Kelpsy Berry -> Protein; output is not simulated or moved into place.", 60_000);
        step("vitamin", "Verify real brewing and catalog agreement on the server", () -> command("verify_brew"),
                () -> replyAfterCommand() && serverStatus.brew(), null,
                "The server checks the actual stand, consumed ingredient/fuel and active catalog output.");
        step("server-summary", "Collect the final independent server assertions", () -> command("finish"),
                () -> serverStatus != null && serverSequence > awaitedSequence && serverStatus.finished(), null,
                "A final acknowledgement reports every successful and failed server assertion honestly.");
    }

    private void step(String group, String name, Runnable begin, BooleanSupplier ready, String capture, String note) {
        step(group, name, begin, ready, capture, note, 40_000);
    }
    private void step(String group, String name, Runnable begin, BooleanSupplier ready, String capture, String note, long timeout) {
        steps.add(new Step(group, name, begin, ready, capture, note, timeout));
    }

    private void tick(ClientTickEvent.Post ignored) {
        if (finished || failureCapturePending) return;
        try {
            if (System.nanoTime() - launched > 900_000_000_000L) throw new FatalProbeFailure("Packaged client exceeded its fifteen-minute watchdog");
            if (!runtimeVerified) { verifyRuntime(); runtimeVerified = true; manifest(); }
            if (mc.level == null || mc.player == null || mc.getConnection() == null || mc.getOverlay() != null) return;
            if (stepIndex >= steps.size()) { complete(); return; }
            Step step = steps.get(stepIndex);
            if (step.group().equals("item-guide") && retainedGuide != null) guideContextIntact();
            if (fillRecoveryOnly && step.group().equals("fill-recovery") && retainedGuide != null) guideContextIntact();
            observeServerFailure(step);
            if (!stepRunning) {
                stepRunning = true; stepStarted = System.nanoTime(); stableTicks = 0; renderFrames = 0; captureDone = false;
                System.out.println("IIM_PACKAGED_STEP: " + step.group() + " | " + step.name());
                step.begin().run();
            }
            if ((System.nanoTime() - stepStarted) / 1_000_000L > step.timeoutMillis())
                throw new IllegalStateException("Scenario timed out: " + step.name() + "; " + state());
            if (pumpInput() || capturePending) return;
            if (captureDone) { stepPassed(); return; }
            if (step.ready().getAsBoolean()) stableTicks++; else stableTicks = 0;
            if (stableTicks >= 8) {
                if (step.capture() == null) stepPassed(); else {
                    if (fillRecoveryOnly && !expanded() && !carriedEmpty() && mc.screen instanceof AbstractContainerScreen<?> nativeScreen)
                        movePointer(nativeScreen.getGuiLeft() + 155, nativeScreen.getGuiTop() + 15);
                    else movePointer(2, 2);
                    capturePending = true; renderFrames = 0;
                }
            }
        } catch (Throwable error) {
            boolean fatal = error instanceof FatalProbeFailure || !runtimeVerified
                    || stepIndex >= steps.size() || steps.get(stepIndex).group().equals("bootstrap");
            failGroup(error, fatal);
        }
    }

    private void observeServerFailure(Step step) {
        if (handledServerSequence == serverSequence || serverStatus == null) return;
        handledServerSequence = serverSequence;
        if (!serverStatus.failed() || serverStatus.finished()) return;
        if (serverStatus.stage().equals("source_verification_failed") && !step.group().equals("item-guide")) {
            failures.add(Map.of("group", "server-sources", "step", serverStatus.stage(), "reason", serverStatus.detail(),
                    "fatal", false, "recorded_at_utc", Instant.now().toString()));
            manifest();
            return;
        }
        throw new IllegalStateException("Actual server assertion failed: " + serverStatus.stage() + ": " + serverStatus.detail());
    }

    private void frame(RenderFrameEvent.Post ignored) {
        if (finished || mc.getOverlay() != null) return;
        observeSearchFrame();
        if (failureCapturePending) {
            try { capture(failureCaptureName, "failed scenario", "Original framebuffer retained after a failed assertion.", true); }
            catch (Throwable error) { System.out.println("IIM_PACKAGED_FAILURE_CAPTURE_UNAVAILABLE: " + error); }
            failureCapturePending = false;
            if (fatalFailure) finishFailure();
            return;
        }
        if (!capturePending || mc.level == null || stepIndex >= steps.size() || inputProcess != null || !inputQueue.isEmpty()) return;
        try {
            if (++renderFrames < 3) return;
            Step step = steps.get(stepIndex);
            if (!step.ready().getAsBoolean()) { renderFrames = 0; return; }
            capture(step.capture(), step.name(), step.note(), false);
            capturePending = false; captureDone = true;
        } catch (Throwable error) { failGroup(error, false); }
    }

    private void capture(String name, String scenario, String note, boolean failureImage) throws Exception {
        Path path = output.resolve(name + ".png");
        int width, height, distinct;
        boolean nonuniform = false;
        Map<String, Object> worldObservation = Map.of();
        try (NativeImage image = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
            // Preserve the original first, even if a diagnostic or later state
            // accessor fails. A simple UI is not required to use many colors.
            image.writeToFile(path);
            width = image.getWidth(); height = image.getHeight();
            var colors = new java.util.HashSet<Integer>();
            for (int y = 0; y < height; y += Math.max(1, height / 40))
                for (int x = 0; x < width; x += Math.max(1, width / 40)) colors.add(image.getPixelRGBA(x, y));
            distinct = colors.size();
            if (width > 0 && height > 0) {
                int first = image.getPixelRGBA(0, 0);
                pixels: for (int y = 0; y < height; y++) for (int x = 0; x < width; x++)
                    if (image.getPixelRGBA(x, y) != first) { nonuniform = true; break pixels; }
            }
            if (worldVisibleOnly) {
                try { worldObservation = observeVisibleWorld(image, name); }
                catch (Exception error) { worldObservation = Map.of("role", "observation-error", "passed", false, "reason", error.toString()); }
            }
        }
        boolean dimensionsValid = width >= 320 && height >= 240;
        boolean diagnosticsPassed = dimensionsValid && nonuniform && Files.size(path) > 0
                && (!worldVisibleOnly || Boolean.TRUE.equals(worldObservation.get("passed")));
        Map<String, Object> entry = new LinkedHashMap<>();
        entry.put("file", path.getFileName().toString()); entry.put("scenario", scenario); entry.put("note", note);
        entry.put("failure_evidence", failureImage || !diagnosticsPassed); entry.put("original_framebuffer_capture", true);
        entry.put("image_modified_after_capture", false); entry.put("width", width); entry.put("height", height);
        entry.put("sampled_distinct_colors", distinct); entry.put("bytes", Files.size(path)); entry.put("sha256", sha256(path));
        entry.put("sampled_color_count_is_diagnostic_only", true); entry.put("full_image_nonuniform", nonuniform);
        entry.put("framebuffer_diagnostics_passed", diagnosticsPassed); entry.put("saved_before_diagnostics", true);
        entry.put("scenario_selection", selectedGroups);
        entry.put("captured_at_utc", Instant.now().toString()); entry.put("actions_run", property("iim.test.run"));
        entry.put("harness_commit", property("iim.test.commit")); entry.put("production_commit", property("iim.test.productionCommit"));
        entry.put("candidate_jar", property("iim.test.jarName")); entry.put("candidate_sha256", property("iim.packaged.expectedSha256"));
        if (worldVisibleOnly) entry.put("world_visibility", worldObservation);
        entry.put("ui", uiEvidence()); captures.add(entry); manifest();
        System.out.println("IIM_PACKAGED_CAPTURE: " + path.getFileName() + " " + width + "x" + height + " sha256=" + entry.get("sha256"));
        if (!failureImage) require(diagnosticsPassed,
                "Original framebuffer retained, but dimensions/content or world-reference comparison failed; inspect the recorded diagnostics");
    }

    private void stepPassed() {
        Step step = steps.get(stepIndex);
        results.add(Map.of("group", step.group(), "step", step.name(), "status", "passed",
                "elapsed_ms", (System.nanoTime() - stepStarted) / 1_000_000L));
        stepIndex++; stepRunning = false; capturePending = false; captureDone = false;
        manifest();
    }

    private void failGroup(Throwable error, boolean fatal) {
        if (finished || failureCapturePending) return;
        error.printStackTrace();
        Step step = stepIndex < steps.size() ? steps.get(stepIndex) : null;
        String group = step == null ? "completion" : step.group();
        failures.add(Map.of("group", group, "step", step == null ? "completion" : step.name(), "reason", error.toString(),
                "fatal", fatal, "recorded_at_utc", Instant.now().toString(), "state", state()));
        if (inputProcess != null && inputProcess.isAlive()) inputProcess.destroyForcibly();
        inputProcess = null; inputQueue.clear();
        // Only release test-held modifiers; never reconfigure the real bindings or overlays.
        try { new ProcessBuilder("xdotool", "keyup", "Alt_L", "Control_L", "Shift_L").start(); }
        catch (Exception ignored) {}
        failureCaptureName = String.format("failure-%02d-%s", failures.size(), group);
        failureCapturePending = true; fatalFailure = fatal;
        if (step != null) {
            results.add(Map.of("group", group, "step", step.name(), "status", "failed", "reason", error.toString()));
            stepIndex++;
            while (stepIndex < steps.size() && (fatal || steps.get(stepIndex).group().equals(group))) {
                Step skipped = steps.get(stepIndex++);
                results.add(Map.of("group", skipped.group(), "step", skipped.name(), "status", "not_executed",
                        "reason", fatal ? "Fatal identity/bootstrap failure" : "Dependent step skipped after this group's failure"));
            }
        }
        stepRunning = false; capturePending = false; captureDone = false; status = "running_with_failures";
        manifest();
        System.out.println("IIM_PACKAGED_GROUP_FAIL: " + group + " | " + error);
    }

    private void complete() {
        long successfulCaptures = captures.stream().filter(entry -> !Boolean.TRUE.equals(entry.get("failure_evidence"))).count();
        boolean serverPassed = serverStatus != null && serverStatus.finished() && !serverStatus.failed()
                && (fillPartialOnly ? serverAt("partial_verified") && !serverStatus.storage() && !serverStatus.fill() && !serverStatus.brew() && !serverStatus.sources()
                : fillShortageOnly ? serverAt("shortage_verified") && !serverStatus.storage() && !serverStatus.fill() && !serverStatus.brew() && !serverStatus.sources()
                : guideChestOnly ? serverStatus.sources() && serverAt("guide_collected_verified") && !serverStatus.storage() && !serverStatus.fill() && !serverStatus.brew()
                : fillRecoveryOnly ? serverStatus.storage() && serverStatus.fill() && serverAt("cursor_refusal_verified") && !serverStatus.brew() && !serverStatus.sources()
                : focusOnly ? serverStatus.storage() && !serverStatus.fill() && !serverStatus.brew()
                : serverStatus.sources() && (guideOnly || serverStatus.storage() && serverStatus.fill() && serverStatus.brew()));
        if (successfulCaptures != expectedCaptures || !serverPassed) failures.add(Map.of("group", "completion", "step", "coverage",
                "reason", "Expected " + expectedCaptures + " successful original captures and the " + selectedGroups
                        + " server assertions; captures=" + successfulCaptures
                        + ", serverPassed=" + serverPassed, "fatal", false));
        if (!failures.isEmpty()) { finishFailure(); return; }
        status = "passed"; finished = true; manifest();
        writeStatus("IIM_PACKAGED_VISUAL_PASS: scope=" + selectedGroups + "; exact packaged IIM JAR; " + expectedCaptures
                + " new original rendered captures and scoped real input/server assertions; not full-pack verification"
                + (guideOnly ? "; earlier ten Storage/EMI/fill/brewing captures remain in " + PRIOR_PACKAGED_RUN : ""));
        mc.stop();
    }

    private void finishFailure() {
        status = captures.stream().anyMatch(entry -> !Boolean.TRUE.equals(entry.get("failure_evidence"))) ? "partial_failure" : "failed";
        finished = true; manifest();
        writeStatus("IIM_PACKAGED_VISUAL_FAIL: scope=" + selectedGroups + "; " + failures.size()
                + " recorded failures; independent completed and unexecuted scenarios are listed in packaged-manifest.json");
        mc.stop();
    }
    private void writeStatus(String message) {
        System.out.println(message);
        try { Files.writeString(output.resolve("packaged-status.txt"), message + "\n", StandardCharsets.UTF_8); }
        catch (Exception error) { error.printStackTrace(); }
    }

    private void verifyRuntime() throws Exception {
        String expectedIim = property("iim.packaged.expectedSha256").toLowerCase(java.util.Locale.ROOT);
        require(expectedIim.matches("[0-9a-f]{64}"), "An explicit 64-hex candidate IIM SHA-256 is required");
        Map<String, String> pins = Map.of(
                "iim", expectedIim,
                "anyastorage", "7c4efed5b7cc3f93db029ba235d153366848fb33a3cf6b018dd7343281562912",
                "emi", "b68691f94f0727fc517cac2ab55bd6658d1179cc8cc715fe610b60c37469bc4c",
                "jei", "f8f2d378f6291bb003e7aeb0675917227df5a428aa0842453ec3235d82ad735b",
                "cobblemon", "89306baca7b4332fc4dcc448507b45ca0133254c70f77990a63c500ed9a7b863");
        Map<String, Object> loadedFiles = new LinkedHashMap<>();
        Path iimFile = null;
        for (var pin : pins.entrySet()) {
            require(ModList.get().isLoaded(pin.getKey()), "Required actual mod missing: " + pin.getKey());
            Path path = ModList.get().getModFileById(pin.getKey()).getFile().getFilePath().toAbsolutePath().normalize();
            require(Files.isRegularFile(path), "Runtime mod is not a packaged JAR file: " + pin.getKey() + " -> " + path);
            String actual = sha256(path);
            require(actual.equals(pin.getValue()), "Runtime mod hash mismatch: " + pin.getKey() + " -> " + actual);
            String version = ModList.get().getModContainerById(pin.getKey()).orElseThrow().getModInfo().getVersion().toString();
            loadedFiles.put(pin.getKey(), Map.of("path", path.toString(), "sha256", actual, "version", version, "bytes", Files.size(path)));
            if (pin.getKey().equals("iim")) iimFile = path;
        }
        require(iimFile != null, "No runtime IIM JAR");
        String origin = Iim.class.getProtectionDomain().getCodeSource().getLocation().toExternalForm();
        List<URL> classResources = Collections.list(Iim.class.getClassLoader().getResources("dev/anya/iim/Iim.class"));
        require(classResources.size() == 1, "Duplicate/missing IIM class resources: " + classResources);
        String resource = classResources.getFirst().toExternalForm();
        require((origin.contains(iimFile.getFileName().toString()) || resource.contains(iimFile.getFileName().toString()))
                        && !origin.contains("/build/classes/") && !resource.contains("/build/classes/"),
                "IIM class origin is not the original packaged runtime file: " + origin + " | " + resource);
        KeyMapping binding = (KeyMapping) read(IimClient.class, "SHOW");
        require(binding.getKeyModifier() == KeyModifier.ALT && binding.getKey().getValue() == GLFW.GLFW_KEY_R,
                "Production Alt+R binding was changed before the probe");
        runtime.put("verified_mod_files", loadedFiles); runtime.put("iim_class_code_source", origin);
        runtime.put("iim_class_resource", resource); runtime.put("iim_class_resource_count", classResources.size());
        runtime.put("iim_original_jar_loaded", true); runtime.put("production_binding", binding.getTranslatedKeyMessage().getString());
        runtime.put("loaded_mods", ModList.get().getMods().stream().map(mod -> mod.getModId() + "@" + mod.getVersion()).sorted().toList());
        System.out.println("IIM_PACKAGED_RUNTIME_IDENTITY_PASS: " + iimFile + " sha256=" + pins.get("iim"));
    }

    private void command(String suffix) {
        require(mc.getConnection() != null, "No actual server connection for fixture command");
        awaitedSequence = serverSequence;
        awaitedStage = switch (suffix) {
            case "verify_storage" -> "storage_verified";
            case "verify_fill" -> "fill_verified";
            case "verify_cursor_refusal" -> "cursor_refusal_verified";
            case "verify_shortage" -> "shortage_verified";
            case "observe_partial" -> "partial_observed";
            case "verify_partial" -> "partial_verified";
            case "verify_brew" -> "brew_verified";
            case "verify_guide_stone" -> "guide_stone_verified";
            case "guide_chest_ready" -> "guide_chest_ready";
            case "verify_guide_chest_open" -> "guide_chest_open_verified";
            case "verify_guide_collected" -> "guide_collected_verified";
            default -> "";
        };
        mc.getConnection().sendCommand("iim_packaged " + suffix);
    }
    private boolean replyAfterCommand() { return serverStatus != null && successfulServerStages.getOrDefault(awaitedStage, 0) > awaitedSequence; }
    private boolean serverAt(String stage) { return successfulServerStages.containsKey(stage); }

    private void resize(int width, int height, int scale) {
        mc.options.guiScale().set(scale); mc.getWindow().setWindowed(width, height); mc.resizeDisplay();
        GLFW.glfwFocusWindow(mc.getWindow().getWindow());
        GLFW.glfwSetCursorPos(mc.getWindow().getWindow(), 2, 2);
    }
    private void altR() {
        // Separate OS commands/ticks keep Alt physically down during GLFW's R callback.
        enqueue("keydown", "Alt_L"); enqueue("key", "--delay", "120", "r"); enqueue("keyup", "Alt_L");
    }
    private void key(String keysym) { enqueue("key", "--clearmodifiers", "--delay", "80", keysym); }
    private void type(String value) { if (!value.isEmpty()) enqueue("type", "--clearmodifiers", "--delay", "25", "--", value); }
    private void edit(Rect area, String value) { click(area); key("ctrl+a"); key("BackSpace"); type(value); key("Return"); }
    private void searchIim(String value) {
        require(expanded(), "Cannot search a collapsed IIM view");
        Rect area = bounds(); edit(new Rect(area.x() + 7, area.y() + 27, area.width() - 14, 18), value);
    }
    private void click(Rect area) {
        require(area.width() > 0 && area.height() > 0, "Real control has no clickable bounds: " + area);
        click(area.x() + area.width() / 2.0, area.y() + area.height() / 2.0);
    }
    private void click(double guiX, double guiY) {
        movePointer(guiX, guiY); enqueue("click", "1");
    }
    private void movePointer(double guiX, double guiY) {
        require(guiX >= 0 && guiY >= 0 && guiX < mc.getWindow().getGuiScaledWidth()
                && guiY < mc.getWindow().getGuiScaledHeight(), "Actual target is outside the current GUI viewport");
        int[] x = new int[1], y = new int[1], w = new int[1], h = new int[1];
        long window = mc.getWindow().getWindow();
        GLFW.glfwGetWindowPos(window, x, y); GLFW.glfwGetWindowSize(window, w, h); GLFW.glfwFocusWindow(window);
        int px = x[0] + (int) Math.floor(guiX * w[0] / mc.getWindow().getGuiScaledWidth());
        int py = y[0] + (int) Math.floor(guiY * h[0] / mc.getWindow().getGuiScaledHeight());
        enqueue("mousemove", Integer.toString(px), Integer.toString(py));
    }
    private void enqueue(String... arguments) {
        List<String> command = new ArrayList<>(); command.add("xdotool"); Collections.addAll(command, arguments);
        inputQueue.add(List.copyOf(command));
    }
    private boolean pumpInput() throws Exception {
        if (inputProcess != null) {
            if (inputProcess.isAlive()) {
                require(System.nanoTime() - inputStarted < 10_000_000_000L, "Hosted OS input command timed out");
                return true;
            }
            require(inputProcess.exitValue() == 0, "Hosted OS input command failed; see os-input.log");
            inputProcess = null;
        }
        if (inputQueue.isEmpty()) return false;
        List<String> command = inputQueue.removeFirst();
        inputs.add(Map.of("at_utc", Instant.now().toString(), "step", steps.get(stepIndex).name(), "command", command));
        inputProcess = new ProcessBuilder(command).redirectErrorStream(true)
                .redirectOutput(ProcessBuilder.Redirect.appendTo(output.resolve("os-input.log").toFile())).start();
        inputStarted = System.nanoTime(); return true;
    }

    private boolean storageReady() {
        return mc.screen != null && mc.screen.getClass().getName().equals(STORAGE_SCREEN) && session() != null && !expanded()
                && boolCall(mc.player.containerMenu, "chestView") && storageNumber("capacity") == 216;
    }
    private boolean storageSettled() {
        if (mc.screen == null || !mc.screen.getClass().getName().equals(STORAGE_SCREEN)) return false;
        Object chest = read(mc.screen, "chest");
        return read(chest, "pendingText") == null && (Integer) read(chest, "requestedRow") < 0;
    }
    private String storageQuery() { return ((EditBox) read(mc.screen, "input")).getValue(); }
    private int storageNumber(String method) { return ((Number) call(mc.player.containerMenu, method)).intValue(); }
    private boolean storageBoolean(String method) { return boolCall(mc.screen, method); }
    private Rect storageBounds(String method, Object... arguments) {
        require(mc.screen != null && mc.screen.getClass().getName().equals(STORAGE_SCREEN), "Expected the actual Storage screen");
        call(mc.screen, "emiMainBounds"); // Public accessor performs the owning screen's normal reflow.
        Object box = call(mc.screen, method, arguments);
        return new Rect(numberCall(box, "x"), numberCall(box, "y"), numberCall(box, "width"), numberCall(box, "height"));
    }
    private void retainStorage() {
        require(storageSettled(), "Storage has an unacknowledged native query/viewport request");
        retained = new StorageContext(mc.screen, mc.player.containerMenu.containerId, storageNumber("session"), storageQuery(),
                storageNumber("firstSlot"), storageBoolean("chestDrawerOpen"), initializations.getOrDefault(mc.screen, 0),
                openingEvents, inventorySnapshot());
    }
    private boolean storageContextIntact() {
        require(retained != null && mc.screen == retained.screen(), "IIM replaced the actual Storage screen");
        require(mc.player.containerMenu.containerId == retained.menuId() && storageNumber("session") == retained.storageSession(),
                "IIM changed the original Storage menu/session");
        require(storageQuery().equals(retained.query()) && storageNumber("firstSlot") == retained.firstSlot()
                && storageBoolean("chestDrawerOpen") == retained.drawer(), "Storage query, scroll or drawer context changed inside IIM");
        require(!bool(mc.screen, "retired") && !bool(mc.screen, "cleaned") && !bool(mc.screen, "closeRequested"),
                "Storage was retired/cleaned/closed by the recipe view");
        require(initializations.getOrDefault(mc.screen, 0) == retained.initCount() && openingEvents == retained.openingCount(),
                "Opening/returning from IIM invoked another screen lifecycle");
        require(inventorySnapshot().equals(retained.inventory()) && carriedEmpty(), "Storage/IIM navigation changed the player inventory/cursor");
        return true;
    }

    private EditBox emiSearch() {
        try {
            Object search = Class.forName("dev.emi.emi.screen.EmiScreenManager").getField("search").get(null);
            require(search instanceof EditBox, "Actual EMI search widget is not available");
            return (EditBox) search;
        } catch (ReflectiveOperationException error) { throw new IllegalStateException("Exact EMI search accessor changed", error); }
    }
    private Rect emiSearchBounds() {
        EditBox box = emiSearch();
        require(box.visible && box.getWidth() > 0 && box.getHeight() > 0, "Actual EMI overlay search is not visible");
        return new Rect(box.getX(), box.getY(), box.getWidth(), box.getHeight());
    }
    private String emiSearchText() { return (String) staticCall("dev.emi.emi.api.EmiApi", "getSearchText"); }
    private boolean emiSearchFocused() { return Boolean.TRUE.equals(staticCall("dev.emi.emi.api.EmiApi", "isSearchFocused")); }

    private Object session() { return read(IimClient.class, "active"); }
    private Object panel() { Object s = session(); return s == null ? null : read(s, "panel"); }
    private boolean expanded() { return bool(session(), "expanded"); }
    private boolean separate() { return plan() != null && plan().mode() == LayoutPlanner.Mode.SEPARATE; }
    private LayoutPlanner.Plan plan() { Object s = session(); return s == null ? null : (LayoutPlanner.Plan) read(s, "plan"); }
    private Rect bounds() { return (Rect) read(panel(), "bounds"); }
    @SuppressWarnings("unchecked") private List<ItemIndex.Entry> matches() { return (List<ItemIndex.Entry>) read(panel(), "matches"); }
    private int match(String id) {
        if (panel() == null) return -1;
        List<ItemIndex.Entry> list = matches();
        for (int i = 0; i < list.size(); i++) if (list.get(i).id().equals(id)) return i;
        return -1;
    }
    private void select(String id) {
        int match = match(id); require(match >= 0, "Actual IIM search did not expose " + id);
        Rect b = bounds(); int columns = Math.min(10, Math.max(1, (b.width() - 14) / 20));
        int rows = Math.min(8, Math.max(1, (b.height() - 113) / 20));
        require(match < Math.min(80, columns * rows), "Fixture item requires an unhandled extra result page");
        int x0 = b.x() + (b.width() - columns * 20) / 2;
        click(x0 + match % columns * 20 + 9, b.y() + 71 + match / columns * 20 + 9);
    }
    private boolean selected(String id) { return panel() != null && stackId((ItemStack) read(panel(), "selected")).equals(id); }
    @SuppressWarnings("unchecked") private List<DisplayRecipe> recipes() { return (List<DisplayRecipe>) read(panel(), "recipes"); }
    private int recipeIndex(String id) {
        for (int i = 0; i < recipes().size(); i++) if (recipes().get(i).id().toString().equals(id)) return i;
        return -1;
    }
    private DisplayRecipe currentRecipe() { return recipes().get((Integer) read(panel(), "recipePage")); }
    private boolean currentRecipeIs(String id) { return !recipes().isEmpty() && currentRecipe().id().toString().equals(id); }
    private void chooseRecipe(String id) {
        int desired = recipeIndex(id); require(desired >= 0, "Active recipe missing from native viewer: " + id);
        int current = (Integer) read(panel(), "recipePage");
        for (int i = 0; i < Math.floorMod(desired - current, recipes().size()); i++) key("Right");
    }
    private boolean proteinRecipeCorrect() {
        DisplayRecipe recipe = currentRecipe();
        return recipe.category().equals("cobblemon:brewing_stand") && !recipe.transferable()
                && stackId(recipe.output()).equals("cobblemon:protein") && recipe.output().getCount() == 1
                && recipe.inputs().size() == 2
                && recipe.inputs().get(0).alternatives().stream().anyMatch(stack -> stackId(stack).equals("cobblemon:pp_up"))
                && recipe.inputs().get(1).alternatives().stream().anyMatch(stack -> stackId(stack).equals("cobblemon:kelpsy_berry"));
    }
    private void clickGet() {
        guideContextIntact();
        require(expanded() && !bool(panel(), "guide"), "Get click requires the actual IIM recipe page");
        Rect b = bounds(); double x = b.right() - 52, y = b.y() + 57;
        boolean drawnGetHit = false;
        for (Object hit : (List<?>) read(panel(), "hits")) {
            if (((Rect) read(hit, "box")).contains(x, y)
                    && ((String) read(hit, "tooltip")).startsWith("How to get this item")) {
                drawnGetHit = true; break;
            }
        }
        require(drawnGetHit, "The actual rendered Get button does not contain the intended native click");
        guideClicks.add(Map.of("item", stackId((ItemStack) read(panel(), "selected")), "gui_x", x, "gui_y", y,
                "native_screen", mc.screen.getClass().getName(), "menu_id", mc.player.containerMenu.containerId,
                "emi_query", emiSearchText(), "rendered_get_hit_confirmed", true));
        click(x, y);
    }
    private void retainGuideContext() {
        require(mc.screen instanceof CraftingScreen && emiSearchText().isEmpty(),
                "Guide regression requires the actual native crafting screen and unfiltered EMI");
        retainedGuide = new GuideContext(mc.screen, mc.player.containerMenu, mc.player.containerMenu.containerId,
                initializations.getOrDefault(mc.screen, 0), openingEvents);
    }
    private void guideContextIntact() {
        require(retainedGuide != null && mc.screen == retainedGuide.screen(),
                "IIM guide input escaped to another screen: " + (mc.screen == null ? "none" : mc.screen.getClass().getName()));
        require(mc.player != null && mc.player.containerMenu == retainedGuide.menu()
                && mc.player.containerMenu.containerId == retainedGuide.menuId(), "IIM guide input replaced its native menu");
        require(initializations.getOrDefault(mc.screen, 0) == retainedGuide.initCount()
                && openingEvents == retainedGuide.openingCount(), "IIM guide input invoked another screen lifecycle");
        require(emiSearchText().isEmpty(), "The populated EMI overlay was filtered during the guide regression");
    }
    private void returnToItems() { key("r"); key("BackSpace"); }
    private boolean guideReady() { return bool(panel(), "guide") && "ready".equals(ClientGuide.INSTANCE.status()) && !ClientGuide.INSTANCE.collecting(); }

    private void clickNativeSlot(int index) {
        require(mc.screen instanceof AbstractContainerScreen<?>, "No actual container for normal slot input");
        AbstractContainerScreen<?> screen = (AbstractContainerScreen<?>) mc.screen;
        var slot = screen.getMenu().getSlot(index);
        click(screen.getGuiLeft() + slot.x + 8, screen.getGuiTop() + slot.y + 8);
    }
    private void clickPlayerItem(String id) {
        for (int i = 0; i < mc.player.containerMenu.slots.size(); i++) {
            var slot = mc.player.containerMenu.getSlot(i);
            if (slot.container == mc.player.getInventory() && stackId(slot.getItem()).equals(id)) { clickNativeSlot(i); return; }
        }
        throw new IllegalStateException("Required original inventory ingredient is missing: " + id);
    }
    private boolean carriedEmpty() { return mc.player != null && mc.player.containerMenu.getCarried().isEmpty(); }
    private boolean carried(String id, int count) {
        ItemStack stack = mc.player.containerMenu.getCarried(); return stackId(stack).equals(id) && stack.getCount() == count;
    }
    private boolean slotIs(int slot, String id, int count) {
        ItemStack stack = mc.player.containerMenu.getSlot(slot).getItem(); return stackId(stack).equals(id) && stack.getCount() == count;
    }
    private int inventoryCount(String id) {
        return mc.player == null ? -1 : mc.player.getInventory().items.stream().filter(stack -> stackId(stack).equals(id)).mapToInt(ItemStack::getCount).sum();
    }
    private int gridCount(String id) {
        int total = 0;
        for (int i = 1; i <= 9; i++) { ItemStack stack = mc.player.containerMenu.getSlot(i).getItem(); if (stackId(stack).equals(id)) total += stack.getCount(); }
        return total;
    }
    private String inventorySnapshot() {
        if (mc.player == null) return "no player";
        StringBuilder text = new StringBuilder();
        for (ItemStack stack : mc.player.getInventory().items) text.append(stackId(stack)).append(':').append(stack.getCount()).append(';');
        return text.toString();
    }

    private Map<String, Object> uiEvidence() {
        Map<String, Object> ui = new LinkedHashMap<>();
        ui.put("screen_class", mc.screen == null ? "none" : mc.screen.getClass().getName());
        ui.put("gui_scale", mc.getWindow().getGuiScale()); ui.put("requested_gui_scale", mc.options.guiScale().get());
        ui.put("gui_width", mc.getWindow().getGuiScaledWidth()); ui.put("gui_height", mc.getWindow().getGuiScaledHeight());
        ui.put("fullscreen", mc.getWindow().isFullscreen()); ui.put("iim_expanded", expanded());
        ui.put("iim_layout", plan() == null ? "none" : plan().mode().name());
        ui.put("catalog_authoritative", ClientCatalog.INSTANCE.authoritative()); ui.put("catalog_recipes", ClientCatalog.INSTANCE.all().size());
        if (mc.player != null) {
            ui.put("menu_id", mc.player.containerMenu.containerId); ui.put("menu_class", mc.player.containerMenu.getClass().getName());
            ui.put("carried_item", stackId(mc.player.containerMenu.getCarried())); ui.put("carried_count", mc.player.containerMenu.getCarried().getCount());
        }
        if (panel() != null) {
            if (focusOnly || fillRecoveryOnly) {
                ui.put("iim_editor_focused", iimEditor().isFocused());
                ui.put("iim_editor_value", iimEditor().getValue());
                if (!focusBaseline) {
                    ui.put("details_visible", bool(panel(), "details"));
                    ui.put("footer_text_bounds", read(panel(), "statusTextBounds"));
                    ui.put("footer_details_bounds", read(panel(), "statusDetailsBounds"));
                    if (bool(panel(), "details")) {
                        ui.put("details_text", read(panel(), "detailsFullText"));
                        ui.put("details_scroll", read(panel(), "detailsScroll"));
                        ui.put("details_visible_rows", read(panel(), "detailVisibleRows"));
                        ui.put("details_total_rows", ((List<?>) read(panel(), "detailLines")).size());
                    }
                }
            }
            ui.put("selected_item", stackId((ItemStack) read(panel(), "selected"))); ui.put("guide_visible", bool(panel(), "guide"));
            if (expanded() && !bool(panel(), "guide") && !((ItemStack) read(panel(), "selected")).isEmpty() && !recipes().isEmpty()) {
                DisplayRecipe recipe = currentRecipe();
                ui.put("recipe_id", recipe.id().toString()); ui.put("recipe_type", recipe.category());
                ui.put("recipe_output", stackId(recipe.output())); ui.put("recipe_transferable", recipe.transferable());
            }
            if (bool(panel(), "guide")) {
                String query = ((EditBox) read(panel(), "guideSearch")).getValue();
                ui.put("guide_query", query); ui.put("guide_status", ClientGuide.INSTANCE.status());
                ui.put("visible_guide_sources", ClientGuide.INSTANCE.sources(query));
            }
        }
        try { ui.put("emi_search_text", emiSearchText()); ui.put("emi_search_focused", emiSearchFocused()); ui.put("emi_search_bounds", emiSearchBounds()); }
        catch (RuntimeException absent) { ui.put("emi_search_observation", absent.toString()); }
        if (mc.screen != null && mc.screen.getClass().getName().equals(STORAGE_SCREEN)) {
            ui.put("storage_query", storageQuery()); ui.put("storage_first_slot", storageNumber("firstSlot"));
            if (focusOnly || fillRecoveryOnly) ui.put("storage_search_focused", storageInputFocused());
            ui.put("storage_session", storageNumber("session")); ui.put("storage_drawer_open", storageBoolean("chestDrawerOpen"));
            ui.put("storage_main_bounds", storageBounds("emiMainBounds"));
            ui.put("storage_retired", bool(mc.screen, "retired")); ui.put("storage_cleaned", bool(mc.screen, "cleaned"));
        }
        if (mc.player != null && mc.player.containerMenu instanceof BrewingStandMenu menu) {
            List<Map<String, Object>> machine = new ArrayList<>();
            for (int i = 0; i < 5; i++) { ItemStack stack = menu.getSlot(i).getItem(); machine.add(Map.of("slot", i, "item", stackId(stack), "count", stack.getCount())); }
            ui.put("brewing_slots", machine); ui.put("brew_ticks", menu.getBrewingTicks()); ui.put("fuel", menu.getFuel());
        }
        return ui;
    }
    private String state() {
        return "screen=" + (mc.screen == null ? "none" : mc.screen.getClass().getName()) + ", expanded=" + expanded()
                + ", layout=" + (plan() == null ? "none" : plan().mode()) + ", server=" + (serverStatus == null ? "none" : serverStatus.stage());
    }
    private void manifest() {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("format", 1); data.put("status", status); data.put("scope", "targeted actual packaged-JAR integration fixture: " + selectedGroups);
        data.put("scenario_selection", selectedGroups);
        if (focusOnly) { data.put("focus_phase", focusBaseline ? "baseline" : "candidate"); data.put("protein_and_fill_executed", false); }
        if (textOnly) data.put("text_snapshot", Map.of("original_notice", snapshotNotice, "complete_text", snapshotText,
                "initial_guide_revision", snapshotRevision, "current_guide_revision", ClientGuide.INSTANCE.revision()));
        if (searchInputOnly) data.put("search_input", searchMetrics());
        if (worldVisibleOnly) data.put("world_visibility", visibilityEvidence());
        if (guideChestOnly) {
            data.put("focus_phase", focusBaseline ? "baseline" : "candidate"); data.put("protein_and_fill_executed", false);
            data.put("guide_chest", Map.of("observations", guideChestObservations, "native_toolbar_clicks", visibilityClicks,
                "disabled_recipe", GuideChestFixture.DISABLED.toString(), "target_item", GuideChestFixture.TARGET.toString(),
                "alternate_source", GuideChestFixture.ALTERNATE.toString(), "world_visibility_matrix_reused", true,
                "source_scope", "Existing synthetic false recipe plus actual vanilla intersection chest table; not live pack rules"));
        }
        if (fillPartialOnly) {
            data.put("fill_partial", Map.of("observations", partialObservations, "fill_clicks", partialClicks,
                "complete_feedback", partialFeedback, "fixture_inventory_writes_after_prepare", false,
                "production_fill_method_called_directly_by_probe", false, "world_visibility_matrix_reused", true,
                "automatic_partial_grid_completion_supported", false));
            data.put("recipe_fill_attempts", partialClicks.size()); data.put("positive_fill_executed", false); data.put("protein_executed", false);
        }
        if (fillShortageOnly) {
            data.put("fill_shortage", Map.of("observations", shortageObservations, "fill_clicks", shortageClicks,
                "complete_feedback", shortageFeedback, "fixture_inventory_writes_after_prepare", false,
                "production_fill_method_called_directly_by_probe", false, "world_visibility_matrix_reused", true));
            data.put("recipe_fill_attempts", shortageClicks.size()); data.put("positive_fill_executed", false); data.put("protein_executed", false);
        }
        if (fillRecoveryOnly) {
            data.put("focus_phase", focusBaseline ? "baseline" : "candidate");
            data.put("protein_executed", false); data.put("recipe_fill_executed", true);
            data.put("fill_recovery", recoveryEvidence());
        }
        data.put("current_run_groups", steps.stream().map(Step::group).distinct().toList());
        if (guideOnly) data.put("earlier_evidence_reused", Map.of("actions_run", PRIOR_PACKAGED_RUN,
                "harness_commit", "26d95ad1b013b9b77899e49c96c78f9f9ef4dbeb", "original_captures", 10,
                "candidate_sha256", "7215c25a776d0dc8f24f1fe0576a2297b69350ac4fcc93466cb8c3cb4a5a919d",
                "same_candidate_as_current", property("iim.packaged.expectedSha256").equals("7215c25a776d0dc8f24f1fe0576a2297b69350ac4fcc93466cb8c3cb4a5a919d"),
                "scope", "Historical failed/partial run; these earlier groups are not reexecuted here and cannot verify a different candidate JAR"));
        data.put("full_pack_verified", false); data.put("unchanged_production_jar_verified", runtimeVerified);
        data.put("production_commit", property("iim.test.productionCommit")); data.put("harness_commit", property("iim.test.commit"));
        data.put("actions_run", property("iim.test.run")); data.put("candidate_jar", property("iim.test.jarName"));
        data.put("candidate_sha256", property("iim.packaged.expectedSha256")); data.put("runtime", runtime);
        data.put("inputs", "Actual xdotool/X11/GLFW key and button events; production Alt+R binding unchanged; fixture setup commands are separately identified.");
        data.put("input_log", List.copyOf(inputs)); data.put("expected_successful_captures", expectedCaptures);
        data.put("item_guide_click_regression", List.copyOf(guideClicks));
        data.put("scenario_results", List.copyOf(results)); data.put("captures", List.copyOf(captures));
        data.put("pending_scenarios", steps.subList(Math.min(stepIndex, steps.size()), steps.size()).stream()
                .map(step -> Map.of("group", step.group(), "step", step.name())).toList());
        data.put("failures", List.copyOf(failures)); data.put("server_status_events", List.copyOf(serverEvents));
        data.put("not_verified", List.of("Complete Cobblemon Unyielding overrides/resources and viewer addons", "Private installed profile byte identity",
                "Universal screen repositioning", "Independent JEI-only overlay mode", "Full-pack startup/rejoin performance",
                focusOnly ? "Custom key mappings and overlay combinations beyond the recorded focused native-search and R/U/G paths"
                        : "Universal modal keyboard/character isolation: tested Alt+R/search paths do not establish every shortcut or pre-focused search case"));
        data.put("overlays_disabled_for_test", false); data.put("synthetic_screen_used", false);
        data.put("headless_results_are_not_screenshots", true); data.put("recorded_at_utc", Instant.now().toString());
        try {
            Files.writeString(output.resolve("packaged-manifest.json"), JSON.toJson(data), StandardCharsets.UTF_8);
            if (searchInputOnly) Files.writeString(output.resolve("search-input-metrics.json"), JSON.toJson(searchMetrics()), StandardCharsets.UTF_8);
            if (fillRecoveryOnly) Files.writeString(output.resolve("fill-recovery.json"), JSON.toJson(recoveryEvidence()), StandardCharsets.UTF_8);
            if (worldVisibleOnly) Files.writeString(output.resolve("world-visibility.json"), JSON.toJson(visibilityEvidence()), StandardCharsets.UTF_8);
        }
        catch (Exception error) { throw new IllegalStateException("Cannot write packaged evidence manifest", error); }
    }

    private static Object read(Object owner, String name) {
        if (owner == null) return null;
        Class<?> type = owner instanceof Class<?> c ? c : owner.getClass();
        for (Class<?> current = type; current != null; current = current.getSuperclass()) {
            try { Field field = current.getDeclaredField(name); field.setAccessible(true); return field.get(owner instanceof Class<?> ? null : owner); }
            catch (NoSuchFieldException ignored) {}
            catch (ReflectiveOperationException error) { throw new IllegalStateException("Cannot observe field " + name, error); }
        }
        throw new IllegalStateException("Observed field missing: " + type.getName() + "." + name);
    }
    private static Object call(Object owner, String name, Object... arguments) {
        require(owner != null, "No object for public accessor " + name);
        for (Method method : owner.getClass().getMethods()) if (method.getName().equals(name) && method.getParameterCount() == arguments.length) {
            try { return method.invoke(owner, arguments); }
            catch (ReflectiveOperationException error) { throw new IllegalStateException("Actual public accessor failed: " + name, error); }
        }
        throw new IllegalStateException("Actual public accessor missing: " + owner.getClass().getName() + "." + name);
    }
    private static Object staticCall(String owner, String name) {
        try { return Class.forName(owner).getMethod(name).invoke(null); }
        catch (ReflectiveOperationException error) { throw new IllegalStateException("Actual public static accessor failed: " + owner + "." + name, error); }
    }
    private static int numberCall(Object owner, String name) { return ((Number) call(owner, name)).intValue(); }
    private static boolean boolCall(Object owner, String name) { return Boolean.TRUE.equals(call(owner, name)); }
    private static boolean bool(Object owner, String name) { return owner != null && Boolean.TRUE.equals(read(owner, name)); }
    private static String stackId(ItemStack stack) { return stack == null || stack.isEmpty() ? "minecraft:air" : BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(); }
    private static String property(String name) { return System.getProperty(name, "unspecified"); }
    private static void require(boolean condition, String reason) { if (!condition) throw new IllegalStateException(reason); }
    private static String sha256(Path path) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (InputStream stream = Files.newInputStream(path)) {
            byte[] buffer = new byte[65536]; int count;
            while ((count = stream.read(buffer)) >= 0) if (count > 0) digest.update(buffer, 0, count);
        }
        return HexFormat.of().formatHex(digest.digest());
    }
    private static final class FatalProbeFailure extends RuntimeException { private FatalProbeFailure(String message) { super(message); } }
}

