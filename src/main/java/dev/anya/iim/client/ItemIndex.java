package dev.anya.iim.client;

import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

/** Names are captured in bounded client ticks. Background search never touches game objects. */
public final class ItemIndex {
    public static final ItemIndex INSTANCE = new ItemIndex();
    private static final Logger LOG = LogUtils.getLogger();
    public record Entry(String id, String name, String text, String category, ItemStack stack) {}
    public record Results(long revision, List<Entry> entries, long elapsedNanos) {}
    private final List<Entry> building = new ArrayList<>();
    private volatile List<Entry> entries = List.of();
    private Iterator<Item> remaining;
    private long revision;
    private long started;
    private long activeNanos;
    private long maxSliceNanos;
    private int captured;
    private boolean complete;
    private final AtomicLong searchSerial = new AtomicLong();
    private final ThreadPoolExecutor worker = new ThreadPoolExecutor(1, 1, 0, TimeUnit.MILLISECONDS,
            new ArrayBlockingQueue<>(1), task -> {
                Thread thread = new Thread(task, "IIM item search"); thread.setDaemon(true); return thread;
            }, new ThreadPoolExecutor.DiscardOldestPolicy());

    private ItemIndex() {}

    public void invalidate() {
        remaining = null;
        entries = List.of();
        building.clear();
        captured = 0;
        complete = false;
        activeNanos = 0; maxSliceNanos = 0;
        revision++;
        searchSerial.incrementAndGet();
    }

    public void tick() {
        if (complete || Minecraft.getInstance().level == null || Minecraft.getInstance().getOverlay() != null) return;
        if (remaining == null) { remaining = BuiltInRegistries.ITEM.iterator(); started = System.nanoTime(); }
        long sliceStarted = System.nanoTime();
        long deadline = sliceStarted + 1_000_000L;
        int count = 0;
        while (remaining.hasNext() && count < 32 && System.nanoTime() < deadline) {
            Item item = remaining.next(); count++;
            if (item == Items.AIR) continue;
            try {
                ItemStack stack = item.getDefaultInstance();
                String id = BuiltInRegistries.ITEM.getKey(item).toString();
                String name = stack.getHoverName().getString();
                String category = item instanceof BlockItem ? "Blocks"
                        : stack.has(DataComponents.FOOD) ? "Food"
                        : stack.has(DataComponents.MAX_DAMAGE) ? "Equipment" : "Other";
                building.add(new Entry(id, name, (name + " " + id).toLowerCase(Locale.ROOT), category, stack));
            } catch (RuntimeException failure) {
                LOG.warn("IIM skipped item metadata for {}: {}", BuiltInRegistries.ITEM.getKey(item), failure.toString());
            }
        }
        // Publish bounded checkpoints, not a copy on every tick/item.
        if (building.size() - captured >= 256 || !remaining.hasNext()) {
            captured = building.size(); entries = List.copyOf(building); revision++;
        }
        long slice = System.nanoTime() - sliceStarted;
        activeNanos += slice; maxSliceNanos = Math.max(maxSliceNanos, slice);
        if (!remaining.hasNext()) {
            complete = true;
            remaining = null;
            LOG.info("IIM item metadata ready: {} items, wall {} ms, active {} ms, maximum slice {} us (no model pre-render)",
                    entries.size(), (System.nanoTime() - started) / 1_000_000L, activeNanos / 1_000_000L, maxSliceNanos / 1_000L);
        }
    }

    public long revision() { return revision; }
    public int size() { return entries.size(); }
    public boolean complete() { return complete; }

    public void search(String raw, String category, Set<String> favorites, Consumer<Results> receive) {
        long serial = searchSerial.incrementAndGet();
        long sourceRevision = revision;
        List<Entry> source = entries;
        String query = raw.strip().toLowerCase(Locale.ROOT);
        String[] words = query.isEmpty() ? new String[0] : query.split("\\s+");
        worker.execute(() -> {
            long begin = System.nanoTime();
            ArrayList<Entry> matches = new ArrayList<>();
            for (Entry entry : source) {
                if (serial != searchSerial.get()) return;
                if ("Favorites".equals(category) && !favorites.contains(entry.id())) continue;
                if (!"All".equals(category) && !"Favorites".equals(category) && !category.equals(entry.category())) continue;
                boolean match = true;
                for (String word : words) {
                    if (word.startsWith("@")) {
                        if (!entry.id().substring(0, entry.id().indexOf(':')).contains(word.substring(1))) { match = false; break; }
                    } else if (!entry.text().contains(word)) { match = false; break; }
                }
                if (match) matches.add(entry);
            }
            Results result = new Results(sourceRevision, List.copyOf(matches), System.nanoTime() - begin);
            Minecraft.getInstance().execute(() -> { if (serial == searchSerial.get()) receive.accept(result); });
        });
    }
}
