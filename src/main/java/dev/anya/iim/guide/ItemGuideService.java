package dev.anya.iim.guide;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;
import dev.anya.iim.Iim;
import dev.anya.iim.recipe.DisplayRecipe;
import dev.anya.iim.server.ServerCatalog;
import java.lang.reflect.Method;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.storage.loot.LootTable;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.NeoForgeEventHandler;
import net.neoforged.neoforge.common.loot.LootModifierManager;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Shared server snapshot, incrementally rebuilt only after actual reload/config changes.
 * The index does not roll loot, touch a container, or modify a world. Every response checks policy.
 */
public final class ItemGuideService {
    private static final Map<MinecraftServer, State> STATES = new WeakHashMap<>();
    private static final long MAX_TABLE_BYTES = 128 * 1024, MAX_TABLE_CACHE_BYTES = 8L * 1024 * 1024;
    private static long nextGeneration = System.currentTimeMillis();
    private static boolean registered;
    private ItemGuideService() {}

    public static void register() {
        if (registered) return;
        registered = true;
        NeoForge.EVENT_BUS.addListener(ItemGuideService::started);
        NeoForge.EVENT_BUS.addListener(ItemGuideService::stopped);
        NeoForge.EVENT_BUS.addListener(ItemGuideService::tick);
        NeoForge.EVENT_BUS.addListener(ItemGuideService::datapacks);
        NeoForge.EVENT_BUS.addListener(ItemGuideService::logout);
    }

    private static void started(ServerStartedEvent event) { invalidate(event.getServer()); }
    private static void stopped(ServerStoppedEvent event) { STATES.remove(event.getServer()); }
    private static void datapacks(OnDatapackSyncEvent event) {
        if (event.getPlayer() == null) invalidate(event.getPlayerList().getServer());
    }
    private static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        UUID id = event.getEntity().getUUID();
        STATES.values().forEach(state -> {
            state.pending.remove(id); state.subscribers.remove(id); state.lastRequestTick.remove(id);
        });
    }

    /** A provider changing effective rules without a datapack reload must explicitly call this. */
    public static void invalidate(MinecraftServer server) {
        State prior = STATES.get(server), state = new State(server, ++nextGeneration);
        if (prior != null) state.subscribers.putAll(prior.subscribers);
        STATES.put(server, state);
        for (var subscriber : state.subscribers.entrySet()) {
            ServerPlayer player = server.getPlayerList().getPlayer(subscriber.getKey());
            if (player != null && player.connection.hasChannel(GuideNetwork.GuidePage.TYPE))
                PacketDistributor.sendToPlayer(player, state.empty(subscriber.getValue(), "loading",
                    "Server rules changed; refreshing item sources."));
        }
    }

    public static boolean isReady(MinecraftServer server) {
        State state = STATES.get(server); return state != null && state.ready;
    }

    /** Server-only diagnostics and GameTests. Player-facing callers must use the authorized request path. */
    public static List<GuideSource> knownSources(MinecraftServer server, ResourceLocation item) {
        State state = STATES.get(server);
        if (state == null || !state.ready) return List.of();
        return state.index.getOrDefault(item, List.of()).stream().map(Evidence::source).toList();
    }

    public static void request(ServerPlayer player, GuideNetwork.GuideRequest request) {
        if (!player.connection.hasChannel(GuideNetwork.GuidePage.TYPE)) return;
        State state = STATES.get(player.server);
        if (state == null) { invalidate(player.server); state = STATES.get(player.server); }
        // One pending request per player: a client cannot queue an unbounded amount of work.
        state.pending.put(player.getUUID(), request);
    }

    private static void tick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        State state = STATES.get(server);
        if (state == null) return;
        if ((state.started && state.recipeGeneration != ServerCatalog.generation(server))
                || (server.getTickCount() % 20 == 0 && state.configFingerprint != IimGuideConfig.fingerprint())) {
            invalidate(server); state = STATES.get(server);
        }
        if (!state.ready) state.advance();
        int responses = 0;
        Iterator<Map.Entry<UUID, GuideNetwork.GuideRequest>> cursor = state.pending.entrySet().iterator();
        while (cursor.hasNext() && responses < 4) {
            var entry = cursor.next();
            int lastTick = state.lastRequestTick.getOrDefault(entry.getKey(), -100);
            if (server.getTickCount() - lastTick < 2) continue;
            cursor.remove();
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            if (player == null || !player.connection.hasChannel(GuideNetwork.GuidePage.TYPE)) continue;
            state.lastRequestTick.put(entry.getKey(), server.getTickCount());
            state.subscribers.put(entry.getKey(), entry.getValue().itemId());
            PacketDistributor.sendToPlayer(player, state.page(player, entry.getValue()));
            responses++;
        }
    }

    private record Evidence(GuideSource source, Set<ResourceLocation> dependencies, boolean restrictedNamespace) {}

    private static final class State {
        final MinecraftServer server;
        final long generation;
        final int configFingerprint, createdTick;
        final Map<UUID, GuideNetwork.GuideRequest> pending = new LinkedHashMap<>();
        final Map<UUID, ResourceLocation> subscribers = new HashMap<>();
        final Map<UUID, Integer> lastRequestTick = new HashMap<>();
        final Map<ResourceLocation, List<Evidence>> index = new HashMap<>();
        final Map<ResourceLocation, Set<GuideSource>> seenSources = new HashMap<>();
        final Map<ResourceLocation, JsonObject> tables = new LinkedHashMap<>();
        final Map<ResourceLocation, List<ResourceLocation>> tags = new HashMap<>();
        final ArrayDeque<Iterator<ItemGuideProviders.Contribution>> providers = new ArrayDeque<>();
        Iterator<DisplayRecipe> recipes = List.<DisplayRecipe>of().iterator();
        Iterator<ResourceLocation> tableIds = List.<ResourceLocation>of().iterator();
        Iterator<Map.Entry<ResourceLocation, JsonObject>> roots;
        Iterator<RuntimeLootIndex.Found> lootEntries = List.<RuntimeLootIndex.Found>of().iterator();
        ResourceLocation lootSource;
        String lootKind;
        long recipeGeneration, scanNanos, workSteps, tableCacheBytes;
        int sourceCount, tableCount, recipeCount, failures, modifierCount = -1;
        boolean started, ready, incomplete;

        State(MinecraftServer server, long generation) {
            this.server = server; this.generation = generation;
            configFingerprint = IimGuideConfig.fingerprint(); createdTick = server.getTickCount();
        }

        void start() {
            if (!IimGuideConfig.ENABLED.get()) { started = true; recipeGeneration = ServerCatalog.generation(server); ready = true; return; }
            if (!ServerCatalog.isReady(server)) return;
            started = true; recipeGeneration = ServerCatalog.generation(server);
            recipes = ServerCatalog.currentRecipes(server).iterator();
            tableIds = server.reloadableRegistries().getKeys(Registries.LOOT_TABLE).iterator();
            modifierCount = activeModifierCount();
            for (var provider : ItemGuideProviders.providers()) {
                try { providers.add(provider.open(server)); }
                catch (RuntimeException failure) { failures++; incomplete = true; }
            }
        }

        void advance() {
            if (!started) start();
            if (!started || ready) return;
            long began = System.nanoTime(), deadline = began + 2_000_000L;
            int steps = 0;
            while (!ready && steps < 32 && System.nanoTime() < deadline) {
                steps++;
                if (++workSteps > 250000) { incomplete = true; finish(); break; }
                if (sourceCount >= IimGuideConfig.MAX_SOURCES.get()) { incomplete = true; finish(); break; }
                if (recipes.hasNext()) {
                    DisplayRecipe recipe = recipes.next();
                    if (recipe.output().isEmpty() || IimGuideConfig.denied(recipe.id())) continue;
                    ResourceLocation item = BuiltInRegistries.ITEM.getKey(recipe.output().getItem());
                    add(item, new GuideSource("recipe", recipe.id().toString(), "Recipe · " + recipe.category(),
                        "Loaded server recipe; output " + recipe.output().getCount() + ". "
                            + (recipe.transferable() ? "Supports validated crafting fill. " : "Use the matching workstation. ")
                            + recipe.note(), "Loaded recipe"), Set.of(recipe.id()), false);
                    recipeCount++;
                } else if (tableIds.hasNext() && tableCount < IimGuideConfig.MAX_TABLES.get()) {
                    ResourceLocation id = tableIds.next();
                    if (!publicTableId(id)) continue;
                    tableCount++;
                    try {
                        LootTable table = server.reloadableRegistries().getLootTable(ResourceKey.create(Registries.LOOT_TABLE, id));
                        JsonElement encoded = LootTable.DIRECT_CODEC.encodeStart(
                            RegistryOps.create(JsonOps.INSTANCE, server.registries().compositeAccess()), table).result().orElse(null);
                        if (encoded != null && encoded.isJsonObject()) {
                            // Bound retained codec output without allocating a second serialized string.
                            long bytes = jsonByteUpperBound(encoded, MAX_TABLE_BYTES, 0, new int[] {4096});
                            if (bytes <= MAX_TABLE_BYTES && tableCacheBytes + bytes <= MAX_TABLE_CACHE_BYTES) {
                                tables.put(id, encoded.getAsJsonObject()); tableCacheBytes += bytes;
                            } else incomplete = true;
                        }
                        else { failures++; incomplete = true; }
                    } catch (RuntimeException failure) { failures++; incomplete = true; }
                    // A foreign serializer is not preemptible: at most one table encode per tick.
                    break;
                } else if (roots == null) {
                    if (tableIds.hasNext()) incomplete = true;
                    roots = tables.entrySet().iterator();
                } else if (lootEntries.hasNext()) {
                    var found = lootEntries.next();
                    String qualification = modifierCount == 0
                        ? "Loaded table entry; context, functions and random selection apply. "
                        : "Table entry; final availability unknown because global modifiers may remove or rewrite it. ";
                    add(found.item(), new GuideSource(lootKind, lootSource.toString(),
                        (lootKind.equals("chest") ? "Chest loot table · " : "Entity loot table · ") + lootSource,
                        qualification + found.detail(), modifierCount == 0 ? "Conditional table entry" : "Final availability unknown"),
                        found.dependencies(), true);
                } else if (roots.hasNext()) {
                    var entry = roots.next();
                    if (!publicTableId(entry.getKey())) continue;
                    String tableType = entry.getValue().has("type") ? entry.getValue().get("type").getAsString() : "";
                    String kind = entry.getKey().getPath().startsWith("chests/") && tableType.equals("minecraft:chest") ? "chest"
                        : entry.getKey().getPath().startsWith("entities/") && tableType.equals("minecraft:entity") ? "mob" : "";
                    if (kind.isEmpty()) { incomplete = true; continue; }
                    RuntimeLootIndex.Result result;
                    try { result = RuntimeLootIndex.inspect(entry.getKey(), tables, this::tagItems, ItemGuideService::publicTableId); }
                    catch (RuntimeException failure) { failures++; incomplete = true; continue; }
                    incomplete |= result.incomplete();
                    lootSource = entry.getKey(); lootKind = kind; lootEntries = result.entries().iterator();
                    // Parsing has a node/depth budget and yields between tables.
                    break;
                } else if (!providers.isEmpty()) {
                    Iterator<ItemGuideProviders.Contribution> provider = providers.peek();
                    try {
                        if (!provider.hasNext()) { providers.remove(); continue; }
                        ItemGuideProviders.Contribution entry = provider.next();
                        ResourceLocation source = ResourceLocation.tryParse(entry.source().sourceId());
                        if (source != null && IimGuideConfig.allowedNamespace(source) && !IimGuideConfig.denied(source))
                            add(entry.item(), entry.source(), entry.dependencies(), true);
                    } catch (RuntimeException failure) { failures++; incomplete = true; providers.remove(); }
                } else finish();
            }
            scanNanos += System.nanoTime() - began;
        }

        List<ResourceLocation> tagItems(ResourceLocation tag) {
            return tags.computeIfAbsent(tag, key -> BuiltInRegistries.ITEM.getTag(TagKey.create(Registries.ITEM, key))
                .map(holders -> holders.stream().limit(257).map(holder -> BuiltInRegistries.ITEM.getKey(holder.value())).toList())
                .orElse(List.of()));
        }

        void add(ResourceLocation item, GuideSource source, Set<ResourceLocation> dependencies, boolean restrictedNamespace) {
            if (sourceCount >= IimGuideConfig.MAX_SOURCES.get()) { incomplete = true; return; }
            if (!BuiltInRegistries.ITEM.containsKey(item) || BuiltInRegistries.ITEM.get(item) == Items.AIR) return;
            ResourceLocation sourceId = ResourceLocation.tryParse(source.sourceId());
            if (sourceId == null || IimGuideConfig.denied(sourceId)) return;
            for (ResourceLocation dependency : dependencies) {
                if (IimGuideConfig.denied(dependency) || (restrictedNamespace && !IimGuideConfig.allowedNamespace(dependency))) return;
            }
            List<Evidence> sources = index.computeIfAbsent(item, ignored -> new ArrayList<>());
            if (seenSources.computeIfAbsent(item, ignored -> new HashSet<>()).contains(source)) return;
            if (sources.size() >= GuideNetwork.MAX_ITEM_SOURCES) { incomplete = true; return; }
            seenSources.get(item).add(source);
            sources.add(new Evidence(source, Set.copyOf(dependencies), restrictedNamespace)); sourceCount++;
        }

        void finish() {
            if (ready) return;
            ready = true;
            tables.clear(); tags.clear(); providers.clear(); seenSources.clear();
            Iim.LOGGER.info("IIM_GUIDE_INDEX_READY: recipes={} tables={} associations={} incomplete={} failures={} activeModifiers={} scanCpuMs={} elapsedTicks={}",
                recipeCount, tableCount, sourceCount, incomplete, failures, modifierCount,
                scanNanos / 1_000_000.0, server.getTickCount() - createdTick);
            for (var subscriber : subscribers.entrySet())
                pending.put(subscriber.getKey(), new GuideNetwork.GuideRequest(subscriber.getValue(), 0, generation));
        }

        GuideNetwork.GuidePage empty(ResourceLocation item, String status, String notice) {
            return new GuideNetwork.GuidePage(item, generation, 0, 0, List.of(), status, notice);
        }

        GuideNetwork.GuidePage page(ServerPlayer player, GuideNetwork.GuideRequest request) {
            if (!IimGuideConfig.ENABLED.get() || !player.hasPermissions(IimGuideConfig.MINIMUM_PERMISSION_LEVEL.get()))
                return empty(request.itemId(), "denied", "This server does not permit this player to view item sources.");
            if (!BuiltInRegistries.ITEM.containsKey(request.itemId()) || BuiltInRegistries.ITEM.get(request.itemId()) == Items.AIR)
                return empty(request.itemId(), "unavailable", "This item is not registered on the current server.");
            if (!ready) return empty(request.itemId(), "loading", "Indexing the current server recipe and loot rules; this is shared across joins.");
            List<GuideSource> visible = new ArrayList<>();
            for (Evidence evidence : index.getOrDefault(request.itemId(), List.of())) {
                ResourceLocation sourceId = ResourceLocation.tryParse(evidence.source.sourceId());
                if (sourceId == null || IimGuideConfig.denied(sourceId)) continue;
                if (evidence.restrictedNamespace && !IimGuideConfig.allowedNamespace(sourceId)) continue;
                boolean permitted = true;
                for (ResourceLocation dependency : evidence.dependencies)
                    if (IimGuideConfig.denied(dependency) || (evidence.restrictedNamespace && !IimGuideConfig.allowedNamespace(dependency)))
                        permitted = false;
                if (permitted && ItemGuideProviders.visible(player, request.itemId(), evidence.source)) visible.add(evidence.source);
            }
            int total = Math.max(1, (visible.size() + GuideNetwork.PAGE_SIZE - 1) / GuideNetwork.PAGE_SIZE);
            int page = request.generation() == generation ? Math.min(request.page(), total - 1) : 0;
            int start = page * GuideNetwork.PAGE_SIZE, end = Math.min(visible.size(), start + GuideNetwork.PAGE_SIZE);
            String notice = visible.isEmpty()
                ? "No known visible sources. Hidden, scripted or unsupported sources may exist; this does not mean unobtainable."
                : "Current server recipe and public chest/entity table evidence. Loot entries are conditional, not guaranteed drops.";
            notice += " Custom scripts, Cobblemon battle/spawn/drop rules and other non-table acquisition need a provider.";
            if (modifierCount != 0) notice += " Global loot modifiers are present or could not be inspected; final loot availability is unknown.";
            if (incomplete || failures > 0) notice += " Some rules exceeded limits or use unsupported serializers/entry/functions; coverage is incomplete.";
            return new GuideNetwork.GuidePage(request.itemId(), generation, page, total,
                visible.subList(start, end), "ready", notice);
        }
    }

    private static boolean publicTableId(ResourceLocation id) {
        return IimGuideConfig.allowedNamespace(id) && !IimGuideConfig.denied(id)
            && (id.getPath().startsWith("chests/") || id.getPath().startsWith("entities/"));
    }

    /** Conservative UTF-8 JSON size bound (including worst-case escaping); stops once over budget. */
    private static long jsonByteUpperBound(JsonElement value, long remaining, int depth, int[] nodes) {
        if (remaining < 0 || depth > 24 || --nodes[0] < 0) return MAX_TABLE_BYTES + 1;
        if (value == null || value.isJsonNull()) return 4;
        if (value.isJsonPrimitive()) return 2L + 6L * value.getAsString().length();
        long size = 2;
        if (value.isJsonArray()) {
            for (JsonElement child : value.getAsJsonArray()) {
                size += 1 + jsonByteUpperBound(child, remaining - size, depth + 1, nodes);
                if (size > remaining) return size;
            }
        } else {
            for (var entry : value.getAsJsonObject().entrySet()) {
                size += 4L + 6L * entry.getKey().length();
                size += jsonByteUpperBound(entry.getValue(), remaining - size, depth + 1, nodes);
                if (size > remaining) return size;
            }
        }
        return size;
    }

    /** Exact NeoForge 1.21.1 method, read once per reload; failure preserves uncertainty. */
    private static int activeModifierCount() {
        try {
            Method getter = NeoForgeEventHandler.class.getDeclaredMethod("getLootModifierManager");
            if (!getter.trySetAccessible()) return -1;
            LootModifierManager manager = (LootModifierManager) getter.invoke(null);
            return manager.getAllLootMods().size();
        } catch (ReflectiveOperationException | RuntimeException failure) {
            return -1;
        }
    }
}
