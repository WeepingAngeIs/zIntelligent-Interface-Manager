package dev.anya.iim.server;

import com.mojang.logging.LogUtils;
import dev.anya.iim.api.RecipeDisplayProviders;
import dev.anya.iim.network.IimNetwork;
import dev.anya.iim.recipe.BrewingCatalog;
import dev.anya.iim.recipe.DisplayRecipe;
import dev.anya.iim.recipe.RecipeCatalog;
import io.netty.buffer.Unpooled;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.slf4j.Logger;

/** One shared snapshot per server reload; no per-login registry scan or eager sprite work. */
public final class ServerCatalog {
    private static final Map<MinecraftServer, State> STATES = new WeakHashMap<>();
    private static final Logger LOG = LogUtils.getLogger();
    private static long nextGeneration = System.currentTimeMillis();
    private static boolean registered;
    public static final int MAX_CATALOG_RECIPES = 32_768;
    public static final long MAX_CATALOG_BYTES = 32L * 1024 * 1024;
    private ServerCatalog() {}

    public static void register() {
        if (registered) return;
        registered = true;
        NeoForge.EVENT_BUS.addListener(ServerCatalog::started);
        NeoForge.EVENT_BUS.addListener(ServerCatalog::stopped);
        NeoForge.EVENT_BUS.addListener(ServerCatalog::tick);
        NeoForge.EVENT_BUS.addListener(ServerCatalog::datapacks);
        NeoForge.EVENT_BUS.addListener(ServerCatalog::logout);
    }

    private static void started(ServerStartedEvent event) { invalidate(event.getServer()); }
    private static void stopped(ServerStoppedEvent event) { STATES.remove(event.getServer()); SafeRecipeFill.clear(); }
    private static void datapacks(OnDatapackSyncEvent event) {
        if (event.getPlayer() == null) invalidate(event.getPlayerList().getServer());
    }
    private static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        UUID id = event.getEntity().getUUID();
        STATES.values().forEach(s -> { s.subscribers.remove(id); s.pending.remove(id); });
        SafeRecipeFill.forget(id);
    }

    public static void invalidate(MinecraftServer server) {
        State old = STATES.get(server), state = new State(server, ++nextGeneration);
        if (old != null) state.subscribers.addAll(old.subscribers);
        STATES.put(server, state);
        for (UUID id : state.subscribers) {
            ServerPlayer player = server.getPlayerList().getPlayer(id);
            if (player != null && player.connection.hasChannel(IimNetwork.CatalogPage.TYPE))
                PacketDistributor.sendToPlayer(player, state.loading());
        }
    }

    public static boolean isReady(MinecraftServer server) { State s = STATES.get(server); return s != null && s.ready; }
    public static long generation(MinecraftServer server) { State s = STATES.get(server); return s == null ? -1 : s.generation; }
    public static String contentHash(MinecraftServer server) { State s = STATES.get(server); return s == null ? "" : s.hash; }
    public static List<DisplayRecipe> currentRecipes(MinecraftServer server) {
        State s = STATES.get(server); return s != null && s.ready ? s.snapshot : List.of();
    }

    public static void request(ServerPlayer player, IimNetwork.CatalogRequest request) {
        if (!player.connection.hasChannel(IimNetwork.CatalogPage.TYPE)) return;
        State state = STATES.get(player.server);
        if (state == null) { invalidate(player.server); state = STATES.get(player.server); }
        state.subscribers.add(player.getUUID());
        // Coalesce malicious bursts and process at most one pending request per player per tick.
        state.pending.put(player.getUUID(), request);
    }

    private static void tick(ServerTickEvent.Post event) {
        State state = STATES.get(event.getServer());
        if (state == null) return;
        if (!state.ready) state.advance();
        int pagesThisTick = 0;
        Iterator<Map.Entry<UUID, IimNetwork.CatalogRequest>> requests = state.pending.entrySet().iterator();
        while (requests.hasNext() && pagesThisTick < 4) {
            var entry = requests.next(); requests.remove();
            ServerPlayer player = event.getServer().getPlayerList().getPlayer(entry.getKey());
            if (player == null || !player.connection.hasChannel(IimNetwork.CatalogPage.TYPE)) continue;
            IimNetwork.CatalogRequest request = entry.getValue();
            int page = request.generation() == state.generation ? request.page() : 0;
            if (page < 0 || page >= state.pages.size()) page = 0;
            PacketDistributor.sendToPlayer(player, state.ready ? state.page(page) : state.loading());
            pagesThisTick++;
        }
    }

    private static final class State {
        final MinecraftServer server;
        final long generation;
        final long startNanos = System.nanoTime();
        final Set<UUID> subscribers = new HashSet<>();
        final Map<UUID, IimNetwork.CatalogRequest> pending = new LinkedHashMap<>();
        final ArrayDeque<Iterator<DisplayRecipe>> cursors = new ArrayDeque<>();
        final List<List<DisplayRecipe>> pages = new ArrayList<>();
        final List<DisplayRecipe> assemblingPage = new ArrayList<>();
        final List<DisplayRecipe> all = new ArrayList<>();
        final Set<String> seen = new HashSet<>();
        final MessageDigest digest;
        int pageBytes, errors;
        long steps, totalBytes, workNanos, maxSliceNanos;
        boolean ready, truncated;
        String hash = "";
        List<DisplayRecipe> snapshot = List.of();

        State(MinecraftServer server, long generation) {
            this.server = server; this.generation = generation;
            try { digest = MessageDigest.getInstance("SHA-256"); }
            catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
            cursors.add(server.getRecipeManager().getRecipes().stream()
                .map(holder -> RecipeCatalog.describe(holder, server.registryAccess()).orElse(null)).iterator());
            // Streams produce one bounded display at a time; actual output validation runs during advance.
            try { cursors.add(BrewingCatalog.iterator(server)); }
            catch (RuntimeException e) { errors++; }
            for (var provider : RecipeDisplayProviders.supplemental()) {
                try { cursors.add(provider.open(server)); }
                catch (RuntimeException e) { errors++; }
            }
        }

        void advance() {
            long sliceStart = System.nanoTime();
            long deadline = sliceStart + 2_000_000L;
            int work = 0;
            while (!cursors.isEmpty() && work < 32 && System.nanoTime() < deadline) {
                if (all.size() >= MAX_CATALOG_RECIPES || steps >= 250_000) {
                    truncated = true; cursors.clear(); break;
                }
                Iterator<DisplayRecipe> cursor = cursors.peek();
                try {
                    if (!cursor.hasNext()) { cursors.remove(); continue; }
                    DisplayRecipe recipe = cursor.next(); work++; steps++;
                    if (recipe != null && seen.add(recipe.id().toString())) {
                        try { append(recipe); }
                        catch (RuntimeException ex) { errors++; }
                    }
                } catch (RuntimeException ex) {
                    // Drop a failed iterator; never retry a throwing provider forever on the tick thread.
                    errors++; cursors.remove();
                }
            }
            boolean publishing = cursors.isEmpty();
            if (publishing) finish();
            long elapsed = System.nanoTime() - sliceStart;
            workNanos += elapsed; maxSliceNanos = Math.max(maxSliceNanos, elapsed);
            if (publishing) LOG.info("IIM_CATALOG_PROFILE recipes={} pages={} encodedBytes={} examined={} wallMs={} activeMs={} maxSliceMs={} truncated={} errors={}",
                snapshot.size(), pages.size(), totalBytes, steps, (System.nanoTime() - startNanos) / 1_000_000.0,
                workNanos / 1_000_000.0, maxSliceNanos / 1_000_000.0, truncated, errors);
        }

        void append(DisplayRecipe recipe) {
            byte[] encoded;
            try { encoded = encode(recipe); }
            catch (RuntimeException ex) {
                errors++;
                recipe = new DisplayRecipe(recipe.id(), recipe.category(), List.of(), ItemStack.EMPTY, 0, 0, false,
                    "Read-only: recipe display/components exceed the network bounds or cannot be encoded. Use its workstation.");
                encoded = encode(recipe);
            }
            if (totalBytes + encoded.length > MAX_CATALOG_BYTES) {
                truncated = true; cursors.clear(); return;
            }
            if (assemblingPage.size() >= IimNetwork.MAX_PAGE_RECIPES || pageBytes + encoded.length > IimNetwork.MAX_PAGE_BYTES - 4096)
                flushPage();
            assemblingPage.add(recipe); all.add(recipe); pageBytes += encoded.length; totalBytes += encoded.length;
            digest.update(encoded);
        }

        byte[] encode(DisplayRecipe recipe) {
            RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(512, IimNetwork.MAX_PAGE_BYTES - 4096), server.registryAccess());
            try {
                IimNetwork.writeRecipe(buf, recipe);
                byte[] bytes = new byte[buf.readableBytes()]; buf.getBytes(0, bytes); return bytes;
            } finally { buf.release(); }
        }

        void flushPage() {
            if (assemblingPage.isEmpty()) return;
            pages.add(List.copyOf(assemblingPage)); assemblingPage.clear(); pageBytes = 0;
        }

        void finish() {
            if (ready) return;
            flushPage(); if (pages.isEmpty()) pages.add(List.of());
            snapshot = List.copyOf(all); hash = HexFormat.of().formatHex(digest.digest()); ready = true;
            // Subscribers that received a loading response continue automatically once the snapshot is ready.
            for (UUID id : subscribers) pending.put(id, new IimNetwork.CatalogRequest(0, generation));
        }

        IimNetwork.CatalogPage loading() {
            return new IimNetwork.CatalogPage(generation, "", 0, 0, List.of(), "Loading the current server recipe catalog…");
        }

        IimNetwork.CatalogPage page(int page) {
            String note = "Server runtime recipes. Brewing and custom display adapters are read-only; filling supports ordinary vanilla crafting.";
            if (truncated) note += " Catalog limit reached; some sources are not shown.";
            if (errors > 0) note += " " + errors + " provider/encoding failures were omitted or marked unsupported.";
            return new IimNetwork.CatalogPage(generation, hash, page, pages.size(), pages.get(page), note);
        }
    }
}
