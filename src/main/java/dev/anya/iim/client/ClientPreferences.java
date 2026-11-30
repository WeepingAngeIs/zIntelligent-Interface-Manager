package dev.anya.iim.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import dev.anya.iim.core.LayoutPlanner.Side;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.fml.loading.FMLPaths;
import org.slf4j.Logger;
import com.mojang.logging.LogUtils;

import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashSet;
import java.util.Set;

/** Local appearance and bookmarks only. Never stores server recipe authority. */
public final class ClientPreferences {
    private static final Logger LOG = LogUtils.getLogger();
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final int MAX_FAVORITES = 4096;
    private static final String[] PALETTES = {"#BFA3EF", "#A6CCED", "#E7B0CC", "#B0D9BF"};
    public static final ClientPreferences INSTANCE = new ClientPreferences();
    private final Path file = FMLPaths.CONFIGDIR.get().resolve("iim-client.json");
    private Settings settings = new Settings();
    private int saveIn;

    private static final class Settings {
        int format = 1;
        String preferredSide = "RIGHT";
        String buttonColor = "#BFA3EF";
        Set<String> favorites = new LinkedHashSet<>();
    }

    private ClientPreferences() {
        if (Files.isRegularFile(file)) {
            try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                Settings loaded = GSON.fromJson(reader, Settings.class);
                if (loaded != null && loaded.format == 1) settings = loaded;
            } catch (Exception failure) {
                LOG.warn("IIM could not read local preferences; using defaults", failure);
            }
        }
        Set<String> clean = new LinkedHashSet<>();
        if (settings.favorites != null) for (String id : settings.favorites) {
            if (id == null || id.length() > 256 || ResourceLocation.tryParse(id) == null) continue;
            clean.add(ResourceLocation.parse(id).toString());
            if (clean.size() >= MAX_FAVORITES) break;
        }
        settings.favorites = clean;
    }

    public Side side() { return "LEFT".equals(settings.preferredSide) ? Side.LEFT : Side.RIGHT; }
    public void swapSide() { settings.preferredSide = side() == Side.LEFT ? "RIGHT" : "LEFT"; changed(); }
    public int accent() {
        try {
            String value = settings.buttonColor;
            if (value == null || !value.matches("#[0-9a-fA-F]{6}")) return 0xFFBFA3EF;
            return 0xFF000000 | Integer.parseInt(value.substring(1), 16);
        } catch (RuntimeException ignored) { return 0xFFBFA3EF; }
    }
    public void nextColor() {
        int found = 0;
        for (int i = 0; i < PALETTES.length; i++) if (PALETTES[i].equals(settings.buttonColor)) found = i + 1;
        settings.buttonColor = PALETTES[found % PALETTES.length];
        changed();
    }
    public Set<String> favorites() { return Set.copyOf(settings.favorites); }
    public boolean favorite(String id) { return settings.favorites.contains(id); }
    public void toggle(String id) {
        if (!settings.favorites.remove(id) && settings.favorites.size() < MAX_FAVORITES) settings.favorites.add(id);
        changed();
    }
    private void changed() { saveIn = 20; }
    public void tick() { if (saveIn > 0 && --saveIn == 0) save(); }
    public void save() {
        saveIn = 0;
        try {
            Files.createDirectories(file.getParent());
            Path temporary = file.resolveSibling(file.getFileName() + ".tmp");
            Files.writeString(temporary, GSON.toJson(settings), StandardCharsets.UTF_8);
            try { Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE); }
            catch (java.nio.file.AtomicMoveNotSupportedException ignored) { Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING); }
        } catch (Exception failure) { LOG.warn("IIM could not save local preferences", failure); }
    }
}
