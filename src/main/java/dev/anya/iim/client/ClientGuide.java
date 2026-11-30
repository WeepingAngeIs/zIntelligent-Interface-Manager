package dev.anya.iim.client;

import dev.anya.iim.guide.GuideNetwork;
import dev.anya.iim.guide.GuideSource;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** A permission-filtered response is a hint list, never proof that an item is unobtainable. */
public final class ClientGuide {
    public static final ClientGuide INSTANCE = new ClientGuide();
    private static final int MAX_SOURCES = 4096;
    private final List<GuideSource> entries = new ArrayList<>();
    private ResourceLocation item;
    private long generation;
    private long minimumGeneration = Long.MIN_VALUE;
    private int expectedPage, nextPage = -1, delay;
    private int refreshTicks;
    private boolean visible;
    private String status = "", notice = "";
    private long revision;

    private ClientGuide() {}
    public void clear() {
        entries.clear(); item = null; generation = 0; minimumGeneration = Long.MIN_VALUE; expectedPage = 0; nextPage = -1; delay = 0;
        status = ""; notice = ""; refreshTicks = 0; revision++;
    }
    public void request(ResourceLocation itemId) {
        clear(); item = itemId;
        var connection = Minecraft.getInstance().getConnection();
        if (connection == null || !connection.hasChannel(GuideNetwork.GuideRequest.TYPE)) {
            status = "unavailable"; notice = "The Item Guide needs IIM on this server. The recipes view still shows supported server-synced recipes.";
            return;
        }
        status = "loading"; notice = "Checking the effective server rules...";
        nextPage = 0;
    }
    public void page(GuideNetwork.GuidePage page) {
        if (item == null || !item.equals(page.itemId())) return;
        if (page.generation() < minimumGeneration) return;
        minimumGeneration = Math.max(minimumGeneration, page.generation());
        if (page.totalPages() < 0 || page.totalPages() > GuideNetwork.MAX_PAGES || page.page() < 0
                || page.totalPages() > 0 && page.page() >= page.totalPages()) {
            entries.clear(); nextPage = -1; status = "unavailable"; notice = "Guide response exceeded safe display bounds."; revision++; return;
        }
        status = page.status(); notice = page.notice();
        if (!"ready".equals(status)) {
            entries.clear(); expectedPage = 0; revision++;
            if ("loading".equals(status)) { delay = 20; nextPage = 0; }
            else nextPage = -1;
            return;
        }
        if (page.page() == 0) { entries.clear(); expectedPage = 0; generation = page.generation(); }
        if (page.generation() != generation || page.page() != expectedPage) { nextPage = 0; delay = 20; return; }
        for (GuideSource source : page.sources()) if (entries.size() < MAX_SOURCES) entries.add(source);
        expectedPage++;
        if (expectedPage < page.totalPages() && entries.size() < MAX_SOURCES) nextPage = expectedPage;
        else {
            nextPage = -1;
            if (entries.size() >= MAX_SOURCES && expectedPage < page.totalPages())
                notice += " Display stopped at " + MAX_SOURCES + " sources. This is a partial list.";
        }
        revision++;
        if (nextPage >= 0) delay = 2;
    }
    public void tick() {
        if (visible && item != null && nextPage < 0 && !"loading".equals(status) && !"unavailable".equals(status)) {
            if (++refreshTicks >= 100) { ResourceLocation current = item; request(current); }
        }
        if (delay > 0) { delay--; return; }
        var connection = Minecraft.getInstance().getConnection();
        if (nextPage < 0 || item == null || connection == null || !connection.hasChannel(GuideNetwork.GuideRequest.TYPE)) return;
        int page = nextPage; nextPage = -1;
        PacketDistributor.sendToServer(new GuideNetwork.GuideRequest(item, page, page == 0 ? 0 : generation));
    }
    public List<GuideSource> sources(String query) {
        String[] words = query.strip().toLowerCase(Locale.ROOT).split("\\s+");
        return entries.stream().filter(entry -> {
            String text = (entry.kind() + " " + entry.sourceId() + " " + entry.title() + " " + entry.detail() + " " + entry.certainty()).toLowerCase(Locale.ROOT);
            for (String word : words) {
                if (word.startsWith("@")) {
                    String namespace = entry.sourceId().contains(":") ? entry.sourceId().substring(0, entry.sourceId().indexOf(':')) : "";
                    if (!namespace.toLowerCase(Locale.ROOT).contains(word.substring(1))) return false;
                } else if (!text.contains(word)) return false;
            }
            return true;
        }).toList();
    }
    public long revision() { return revision; }
    public String status() { return status; }
    public String notice() { return notice; }
    public boolean collecting() { return nextPage >= 0 || "loading".equals(status); }
    public int size() { return entries.size(); }
    public void visible(boolean value) { visible = value; }
    public ResourceLocation item() { return item; }
}
