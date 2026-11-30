package dev.anya.iim.client;

import com.mojang.logging.LogUtils;
import dev.anya.iim.network.IimNetwork;
import dev.anya.iim.recipe.DisplayRecipe;
import dev.anya.iim.recipe.RecipeCatalog;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeManager;
import net.neoforged.neoforge.network.PacketDistributor;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Live authority is discarded on disconnect; confirmed hash caches are reusable. */
public final class ClientCatalog {
    public static final ClientCatalog INSTANCE = new ClientCatalog();
    private static final Logger LOG = LogUtils.getLogger();
    private record Cached(List<DisplayRecipe> recipes, Map<String, List<DisplayRecipe>> outputs,
                          Map<String, List<DisplayRecipe>> inputs, String note) {}
    private final Map<String, Cached> cache = new LinkedHashMap<>();
    private final List<DisplayRecipe> accumulating = new ArrayList<>();
    private List<DisplayRecipe> live = List.of();
    private Map<String, List<DisplayRecipe>> outputs = Map.of(), inputs = Map.of();
    private Iterator<RecipeHolder<?>> fallback;
    private String contentHash = "";
    private String cacheKey = "";
    private long generation = -1;
    private long minimumGeneration = Long.MIN_VALUE;
    private int displayStacks;
    private long revision;
    private int nextPage = -1, requestDelay;
    private int expectedPage;
    private boolean authoritative;
    private boolean server;
    private String status = "Waiting for server recipes";
    private String feedback = "";
    private int linkCursor = -1;
    private boolean finishAsAuthoritative;
    private final Map<String, List<DisplayRecipe>> buildingOutputs = new HashMap<>(), buildingInputs = new HashMap<>();

    private ClientCatalog() {}

    public void connect() { minimumGeneration = Long.MIN_VALUE; clearLive(); requestDelay = 8; }
    public void disconnect() { minimumGeneration = Long.MIN_VALUE; clearLive(); nextPage = -1; requestDelay = 0; server = false; fallback = null; feedback = ""; }
    public void invalidateMetadataCache() { cache.clear(); }
    private void clearLive() {
        authoritative = false; live = List.of(); outputs = Map.of(); inputs = Map.of(); accumulating.clear();
        buildingOutputs.clear(); buildingInputs.clear(); linkCursor = -1; generation = -1; expectedPage = 0;
        nextPage = -1; requestDelay = 0; displayStacks = 0;
        status = "Waiting for the current server recipe set"; revision++;
    }
    public void recipesUpdated(RecipeManager manager) {
        clearLive();
        var connection = Minecraft.getInstance().getConnection();
        server = connection != null && connection.hasChannel(IimNetwork.CatalogRequest.TYPE);
        if (server) { fallback = null; requestDelay = 1; }
        else {
            fallback = manager.getRecipes().iterator();
            status = "Indexing server-synced recipes; IIM server support unavailable";
        }
    }
    public void page(IimNetwork.CatalogPage page) {
        if (Minecraft.getInstance().level == null) return;
        if (page.generation() < minimumGeneration) return;
        if (page.totalPages() < 0 || page.totalPages() > IimNetwork.MAX_PAGES || page.page() < 0
                || page.totalPages() > 0 && page.page() >= page.totalPages()) {
            clearLive(); nextPage = -1; status = "Server catalog exceeded safe display bounds."; return;
        }
        server = true;
        if (page.totalPages() == 0) {
            minimumGeneration = Math.max(minimumGeneration, page.generation());
            clearLive(); nextPage = -1; fallback = null;
            status = page.note().isBlank() ? "Server is rebuilding recipes" : page.note();
            return;
        }
        if (page.page() == 0) {
            clearLive(); fallback = null; generation = page.generation(); contentHash = page.contentHash();
            minimumGeneration = Math.max(minimumGeneration, generation);
            var serverData = Minecraft.getInstance().getCurrentServer();
            String identity = serverData == null ? "integrated" : serverData.ip;
            cacheKey = identity + ":" + generation + ":" + contentHash;
            Cached cached = cache.get(cacheKey);
            if (cached != null && !contentHash.isEmpty()) {
                live = cached.recipes(); outputs = cached.outputs(); inputs = cached.inputs();
                authoritative = true; status = page.note(); nextPage = -1; revision++;
                LOG.info("IIM recipe metadata cache hit: {} recipes; server hash confirmed", live.size());
                return;
            }
        }
        if (page.generation() != generation || page.page() != expectedPage) { requestDelay = 1; return; }
        if (accumulating.size() + page.recipes().size() > 32768) {
            clearLive(); nextPage = -1; status = "Server catalog exceeded 32768 display recipes; ask the server administrator."; return;
        }
        for (DisplayRecipe recipe : page.recipes()) {
            displayStacks++;
            for (var ingredient : recipe.inputs()) displayStacks += ingredient.alternatives().size();
        }
        if (displayStacks > 262144) {
            clearLive(); nextPage = -1; status = "Server catalog contains too many ingredient examples for safe display."; return;
        }
        accumulating.addAll(page.recipes()); expectedPage++;
        status = "Receiving server recipes " + expectedPage + "/" + page.totalPages();
        if (expectedPage < page.totalPages()) nextPage = expectedPage;
        else {
            nextPage = -1; status = page.note();
            startLinks(true);
        }
    }

    public void result(IimNetwork.FillResult result) {
        feedback = result.message() + (result.missing().isEmpty() ? "" : " Missing: " + String.join(", ", result.missing()));
        LOG.debug("IIM fill feedback: {}", feedback);
    }

    public void tick() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.getConnection() == null) return;
        if (requestDelay > 0 && --requestDelay == 0) {
            server = mc.getConnection().hasChannel(IimNetwork.CatalogRequest.TYPE);
            if (server) { nextPage = -1; PacketDistributor.sendToServer(new IimNetwork.CatalogRequest(0, -1)); }
        } else if (nextPage >= 0 && server) {
            int page = nextPage; nextPage = -1;
            PacketDistributor.sendToServer(new IimNetwork.CatalogRequest(page, generation));
        }
        if (fallback != null) {
            long deadline = System.nanoTime() + 1_000_000L;
            int budget = 0;
            while (fallback.hasNext() && accumulating.size() < 32768 && budget++ < 16 && System.nanoTime() < deadline)
                RecipeCatalog.describe(fallback.next(), mc.level.registryAccess()).ifPresent(accumulating::add);
            if (!fallback.hasNext() || accumulating.size() >= 32768) {
                boolean capped = fallback.hasNext(); fallback = null;
                status = (capped ? "Partial catalog: display limited to 32768 recipes. " : "") + "Server-synced recipes; IIM server support is needed for filling and extra brewing";
                startLinks(false);
            }
        }
        if (linkCursor >= 0) {
            long deadline = System.nanoTime() + 1_000_000L;
            int budget = 0;
            while (linkCursor < accumulating.size() && budget++ < 32 && System.nanoTime() < deadline) {
                DisplayRecipe recipe = accumulating.get(linkCursor++);
                if (!recipe.output().isEmpty()) buildingOutputs.computeIfAbsent(id(recipe.output()), key -> new ArrayList<>()).add(recipe);
                HashSet<String> seen = new HashSet<>();
                for (var ingredient : recipe.inputs()) for (ItemStack alternative : ingredient.alternatives()) {
                    String key = id(alternative);
                    if (!alternative.isEmpty() && seen.add(key)) buildingInputs.computeIfAbsent(key, ignored -> new ArrayList<>()).add(recipe);
                }
            }
            if (linkCursor >= accumulating.size()) {
                live = List.copyOf(accumulating); outputs = freeze(buildingOutputs); inputs = freeze(buildingInputs);
                authoritative = finishAsAuthoritative; linkCursor = -1; revision++;
                if (authoritative && !contentHash.isEmpty()) {
                    if (cache.size() >= 2 && !cache.containsKey(cacheKey)) cache.remove(cache.keySet().iterator().next());
                    cache.put(cacheKey, new Cached(live, outputs, inputs, status));
                }
                LOG.info("IIM recipe links ready: {} recipes, authoritative={}", live.size(), authoritative);
            }
        }
    }

    private void startLinks(boolean authority) {
        buildingInputs.clear(); buildingOutputs.clear(); linkCursor = 0; finishAsAuthoritative = authority;
    }
    private static Map<String, List<DisplayRecipe>> freeze(Map<String, List<DisplayRecipe>> source) {
        Map<String, List<DisplayRecipe>> result = new HashMap<>();
        source.forEach((id, recipes) -> result.put(id, List.copyOf(recipes)));
        return Map.copyOf(result);
    }
    public List<DisplayRecipe> recipes(ItemStack item, boolean uses) { return (uses ? inputs : outputs).getOrDefault(id(item), List.of()); }
    public List<DisplayRecipe> all() { return live; }
    public long revision() { return revision; }
    public boolean authoritative() { return authoritative; }
    public String status() { return status; }
    public String feedback() { return feedback; }
    public void feedback(String value) { feedback = value; }
    public void fill(int containerId, DisplayRecipe recipe) {
        var connection = Minecraft.getInstance().getConnection();
        if (!authoritative || connection == null || !connection.hasChannel(IimNetwork.FillRequest.TYPE)) {
            feedback = "Filling needs a current recipe catalog from an IIM server."; return;
        }
        if (!recipe.transferable()) { feedback = "This recipe needs manual transfer in its own workstation."; return; }
        feedback = "Checking ingredients on the server...";
        PacketDistributor.sendToServer(new IimNetwork.FillRequest(containerId, recipe.id(), generation));
    }
    public static String id(ItemStack stack) { return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(); }
}
