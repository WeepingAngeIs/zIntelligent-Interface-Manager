package dev.anya.iim.visualtest;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import dev.anya.iim.client.ClientCatalog;
import dev.anya.iim.client.ClientGuide;
import dev.anya.iim.client.ItemIndex;
import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;

/**
 * Real client lifecycle checks after the screenshot scenarios, restricted to the fresh hosted fixture.
 * Call tick even when player/level/connection are null or the resource-reload overlay is visible.
 * Reflection only observes IIM's private cache state; it never replaces data or invokes a fake reload.
 */
public final class VisualLifecycleProbe {
    private static final Gson JSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Field GENERATION = field(ClientCatalog.class, "generation");
    private static final Field HASH = field(ClientCatalog.class, "contentHash");
    private static final Field CACHE = field(ClientCatalog.class, "cache");
    private static final Field ITEM_ENTRIES = field(ItemIndex.class, "entries");
    private static final long STAGE_LIMIT_NANOS = 60_000_000_000L;
    private static final long TOTAL_LIMIT_NANOS = 180_000_000_000L;
    private enum Stage { IDLE, SERVER_RELOAD, RESOURCE_RELOAD, DISCONNECTED, RECONNECT, COMPLETE, FAILED }

    private final Minecraft mc;
    private final Path output;
    private final List<String> checks = new ArrayList<>();
    private final List<Map<String, Object>> observations = new ArrayList<>();
    private Stage stage = Stage.IDLE;
    private long started, stageStarted, oldGeneration, reloadGeneration, indexRevision, disconnectedAt;
    private int catalogSize, itemCount, cacheBeforeResourceReload;
    private String catalogHash = "", failure = "";
    private Object itemEntries, previousCatalog;
    private ServerData serverData;
    private boolean sawAuthorityCleared, sawIncompleteIndex, ticking;
    private CompletableFuture<Void> resourceReload;
    private volatile Throwable resourceReloadFailure;

    public VisualLifecycleProbe(Minecraft mc, Path output) {
        if (!Boolean.getBoolean("iim.visualTest")) throw new IllegalStateException("Explicit isolated visual test flag is required");
        this.mc = mc;
        this.output = output.toAbsolutePath();
    }

    public void start() {
        require(stage == Stage.IDLE, "Lifecycle probe was started twice");
        require(connected() && ClientCatalog.INSTANCE.authoritative() && ItemIndex.INSTANCE.complete(),
            "Lifecycle probe needs a fully synchronized real client before starting");
        serverData = mc.getCurrentServer();
        require(serverData != null && "127.0.0.1:25565".equals(serverData.ip),
            "Lifecycle probe is restricted to the temporary loopback server");
        started = System.nanoTime();
        oldGeneration = generation();
        catalogHash = hash();
        catalogSize = ClientCatalog.INSTANCE.all().size();
        previousCatalog = ClientCatalog.INSTANCE.all();
        itemCount = ItemIndex.INSTANCE.size();
        rememberIndex();
        require(oldGeneration > 0 && !catalogHash.isEmpty() && catalogSize > 0 && itemCount > 0,
            "Initial server generation/hash/catalog/item metadata must be populated");
        transition(Stage.SERVER_RELOAD);
        mc.getConnection().sendCommand("iim_visual reload");
    }

    /** Nonblocking; failures are thrown into the visual harness's existing failure handler. */
    public void tick() {
        if (stage == Stage.IDLE || stage == Stage.COMPLETE || stage == Stage.FAILED || ticking) return;
        ticking = true;
        try {
            long now = System.nanoTime();
            require(now - started <= TOTAL_LIMIT_NANOS, "Lifecycle checks exceeded the three-minute watchdog");
            require(now - stageStarted <= STAGE_LIMIT_NANOS,
                "Lifecycle stage timed out; for server reload inspect IIM_VISUAL_SERVER_RELOAD_BEGIN/COMPLETE/FAIL in server logs");
            switch (stage) {
                case SERVER_RELOAD -> serverReloadTick();
                case RESOURCE_RELOAD -> resourceReloadTick();
                case DISCONNECTED -> disconnectedTick();
                case RECONNECT -> reconnectTick();
                default -> { }
            }
        } catch (RuntimeException error) {
            String failedStage = stage.name();
            failure = failedStage + ": " + error.getMessage() + "; " + state();
            stage = Stage.FAILED;
            try { persist(); } catch (RuntimeException writeFailure) { error.addSuppressed(writeFailure); }
            System.out.println("IIM_LIFECYCLE_CHECK_FAIL: " + failure);
            throw new IllegalStateException("IIM lifecycle check failed: " + failure, error);
        } finally {
            ticking = false;
        }
    }

    private void serverReloadTick() {
        require(connected(), "The client disconnected during the server datapack reload");
        if (!ClientCatalog.INSTANCE.authoritative()) {
            sawAuthorityCleared = true;
            require(ClientCatalog.INSTANCE.all().isEmpty(), "Stale live recipes remained visible while authority was invalidated");
        }
        if (!ClientCatalog.INSTANCE.authoritative() || generation() <= oldGeneration) return;
        reloadGeneration = generation();
        require(sawAuthorityCleared, "No invalidated-authority interval was observed during the real server reload");
        require(catalogHash.equals(hash()) && catalogSize == ClientCatalog.INSTANCE.all().size(),
            "Reloading the same selected packs changed the baseline catalog hash/count");
        require(previousCatalog != ClientCatalog.INSTANCE.all(), "The new server generation reused the old live recipe list");
        requireIndexUnchanged("server datapack reload");
        passed("Server datapack reload cleared stale authority and published a fresh generation", Map.of(
            "old_generation", oldGeneration, "new_generation", reloadGeneration,
            "content_hash_unchanged", true, "recipes", catalogSize, "observed_live_clear", true,
            "item_index_reused", true, "elapsed_ms", stageElapsedMillis()));

        cacheBeforeResourceReload = cacheSize();
        require(cacheBeforeResourceReload > 0, "A confirmed recipe metadata cache is needed to verify resource-reload invalidation");
        rememberIndex();
        transition(Stage.RESOURCE_RELOAD);
        resourceReload = mc.reloadResourcePacks();
        resourceReload.whenComplete((unused, error) -> resourceReloadFailure = error);
    }

    private void resourceReloadTick() {
        if (resourceReloadFailure != null) throw new IllegalStateException("Actual client resource reload failed", resourceReloadFailure);
        require(connected(), "The client disconnected during the client resource reload");
        if (!ItemIndex.INSTANCE.complete()) sawIncompleteIndex = true;
        if (resourceReload == null || !resourceReload.isDone() || mc.getOverlay() != null
                || !ItemIndex.INSTANCE.complete() || ItemIndex.INSTANCE.revision() <= indexRevision) return;
        require(sawIncompleteIndex, "No item-metadata invalidation/rebuild interval was observed after resource reload");
        require(entries() != itemEntries && ItemIndex.INSTANCE.size() == itemCount,
            "Resource reload did not replace the item metadata snapshot with the same registered-item coverage");
        require(cacheSize() == 0, "Resource reload retained recipe metadata cache entries");
        require(ClientCatalog.INSTANCE.authoritative() && generation() == reloadGeneration && catalogHash.equals(hash()),
            "Client resource reload changed the established server catalog authority");
        passed("Client resource reload invalidated metadata caches and rebuilt the item index", Map.of(
            "item_revision_before", indexRevision, "item_revision_after", ItemIndex.INSTANCE.revision(),
            "items", itemCount, "recipe_cache_entries_before", cacheBeforeResourceReload,
            "recipe_cache_entries_after", cacheSize(), "observed_index_invalidation", true,
            "server_generation_unchanged", reloadGeneration, "elapsed_ms", stageElapsedMillis()));

        rememberIndex();
        transition(Stage.DISCONNECTED);
        // Match vanilla PauseScreen: close the network first, then tear down client world state.
        mc.level.disconnect();
        mc.disconnect(new TitleScreen());
    }

    private void disconnectedTick() {
        if (mc.level != null || mc.player != null || mc.getConnection() != null) return;
        require(!ClientCatalog.INSTANCE.authoritative() && ClientCatalog.INSTANCE.all().isEmpty() && generation() == -1,
            "Disconnect retained live recipe authority or a live recipe list");
        require(ClientGuide.INSTANCE.item() == null && ClientGuide.INSTANCE.size() == 0,
            "Disconnect retained a previous player's Item Guide response");
        requireIndexUnchanged("disconnected client");
        if (disconnectedAt == 0) {
            disconnectedAt = System.nanoTime();
            passed("Disconnect discarded catalog authority and guide state while retaining reusable item metadata", Map.of(
                "catalog_authoritative", false, "live_recipes", 0, "guide_sources", 0,
                "item_revision", indexRevision, "items", itemCount));
        }
        // Give the dedicated server time to observe the normal connection close before rejoining.
        if (System.nanoTime() - disconnectedAt < 1_000_000_000L) return;
        transition(Stage.RECONNECT);
        ConnectScreen.startConnecting(new TitleScreen(), mc, ServerAddress.parseString("127.0.0.1:25565"), serverData, false, null);
    }

    private void reconnectTick() {
        requireIndexUnchanged("reconnect");
        if (!connected() || !ClientCatalog.INSTANCE.authoritative()) return;
        require(generation() == reloadGeneration && catalogHash.equals(hash()) && ClientCatalog.INSTANCE.all().size() == catalogSize,
            "Rejoin did not confirm the same current server generation/hash/catalog");
        require(cacheSize() > 0, "Rejoin did not repopulate the confirmed recipe metadata cache");
        passed("Real reconnect obtained current server authority and reused the complete item index", Map.of(
            "server_generation", generation(), "recipes", catalogSize, "content_hash", hash(),
            "item_revision_unchanged", indexRevision, "item_snapshot_identity_reused", true,
            "items", itemCount, "recipe_cache_entries", cacheSize(), "elapsed_ms", stageElapsedMillis()));
        transition(Stage.COMPLETE);
        System.out.println("IIM_LIFECYCLE_CHECK_PASS: actual server datapack reload; actual client resource reload;"
            + " disconnect/reconnect; stale authority cleared and current authority restored; item index reused on rejoin"
            + " | isolated baseline client lifecycle checks, no screenshots of headless tests");
    }

    public boolean complete() { return stage == Stage.COMPLETE; }
    public List<String> checks() { return List.copyOf(checks); }
    public String status() { return stage.name(); }

    public Map<String, Object> evidence() {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("format", 1);
        result.put("status", stage == Stage.COMPLETE ? "passed" : stage == Stage.FAILED ? "failed" : "running");
        result.put("stage", stage.name());
        result.put("scope", "Actual baseline Minecraft client lifecycle checks on the temporary hosted loopback server");
        result.put("source_commit", System.getProperty("iim.test.commit", "unspecified"));
        result.put("actions_run", System.getProperty("iim.test.run", "unspecified"));
        result.put("candidate_jar", System.getProperty("iim.test.jarName", "unspecified"));
        result.put("candidate_jar_sha256", System.getProperty("iim.test.jarSha256", "unspecified"));
        result.put("recorded_at_utc", Instant.now().toString());
        result.put("elapsed_ms", started == 0 ? 0 : (System.nanoTime() - started) / 1_000_000L);
        result.put("checks", List.copyOf(checks));
        result.put("observations", List.copyOf(observations));
        result.put("failure", failure);
        result.put("new_screenshots", 0);
        result.put("headless_results_are_not_screenshots", true);
        result.put("full_pack_lifecycle_verified", false);
        return result;
    }

    private void rememberIndex() {
        itemEntries = entries();
        indexRevision = ItemIndex.INSTANCE.revision();
    }
    private void requireIndexUnchanged(String phase) {
        require(ItemIndex.INSTANCE.complete() && ItemIndex.INSTANCE.revision() == indexRevision
                && ItemIndex.INSTANCE.size() == itemCount && entries() == itemEntries,
            "The complete item metadata snapshot was unnecessarily rebuilt or changed during " + phase);
    }
    private boolean connected() { return mc.level != null && mc.player != null && mc.getConnection() != null; }
    private long stageElapsedMillis() { return (System.nanoTime() - stageStarted) / 1_000_000L; }
    private void transition(Stage next) {
        stage = next;
        stageStarted = System.nanoTime();
        System.out.println("IIM_LIFECYCLE_STAGE: " + next + "; " + state());
        persist();
    }
    private void passed(String check, Map<String, Object> details) {
        checks.add(check + ": passed");
        Map<String, Object> observation = new LinkedHashMap<>();
        observation.put("check", check); observation.put("status", "passed"); observation.putAll(details);
        observations.add(observation);
        System.out.println("IIM_LIFECYCLE_ASSERTION_PASS: " + check);
        persist();
    }
    private void persist() {
        try {
            Files.createDirectories(output);
            Files.writeString(output.resolve("lifecycle-evidence.json"), JSON.toJson(evidence()), StandardCharsets.UTF_8);
        } catch (IOException error) { throw new IllegalStateException("Cannot write lifecycle evidence", error); }
    }
    private String state() {
        return "connected=" + connected() + ", screen=" + (mc.screen == null ? "none" : mc.screen.getClass().getSimpleName())
            + ", authority=" + ClientCatalog.INSTANCE.authoritative() + ", generation=" + generation()
            + ", catalogStatus=" + ClientCatalog.INSTANCE.status() + ", itemComplete=" + ItemIndex.INSTANCE.complete()
            + ", itemRevision=" + ItemIndex.INSTANCE.revision() + ", items=" + ItemIndex.INSTANCE.size();
    }
    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }
    private static long generation() { return (Long) read(GENERATION, ClientCatalog.INSTANCE); }
    private static String hash() { return (String) read(HASH, ClientCatalog.INSTANCE); }
    private static int cacheSize() { return ((Map<?, ?>) read(CACHE, ClientCatalog.INSTANCE)).size(); }
    private static Object entries() { return read(ITEM_ENTRIES, ItemIndex.INSTANCE); }
    private static Field field(Class<?> owner, String name) {
        try { Field field = owner.getDeclaredField(name); field.setAccessible(true); return field; }
        catch (ReflectiveOperationException error) { throw new IllegalStateException("Missing observed cache field " + owner.getName() + "." + name, error); }
    }
    private static Object read(Field field, Object owner) {
        try { return field.get(owner); }
        catch (IllegalAccessException error) { throw new IllegalStateException("Cannot observe " + field, error); }
    }
}
